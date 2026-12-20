package com.setupay.service;

import com.setupay.mesh.MeshSimulator;
import com.setupay.mesh.RoutePlanner;
import com.setupay.packet.PaymentPacket;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Orchestrates the full offline-payment journey:
 * create encrypted packet -> relay hop-by-hop through the mesh ->
 * bridge node uploads it -> backend decrypts and settles exactly once.
 *
 * Packet records are kept in memory for the simulation dashboard; the
 * settlement ledger itself is persisted in the database.
 */
@Service
public class PaymentFlowService {

    /** Mutable tracking record around an immutable encrypted packet. */
    public static class PacketRecord {
        private final PaymentPacket packet;
        private final String senderDeviceId;
        private String status = "CREATED";
        private final List<String> journey = new ArrayList<>();
        private List<String> route = List.of();
        private int hopCount = 0;
        private String failureReason;
        private int duplicateUploads = 0;
        private Long transactionId;

        PacketRecord(PaymentPacket packet, String senderDeviceId) {
            this.packet = packet;
            this.senderDeviceId = senderDeviceId;
            this.journey.add("Packet created and encrypted on " + senderDeviceId);
        }

        public PaymentPacket getPacket() { return packet; }
        public String getSenderDeviceId() { return senderDeviceId; }
        public String getStatus() { return status; }
        public List<String> getJourney() { return List.copyOf(journey); }
        public List<String> getRoute() { return route; }
        public int getHopCount() { return hopCount; }
        public String getFailureReason() { return failureReason; }
        public int getDuplicateUploads() { return duplicateUploads; }
        public Long getTransactionId() { return transactionId; }
    }

    private static final Map<String, String> HOME_DEVICE_BY_VPA = Map.of(
            "alice@setupay", "phone-alice",
            "bob@setupay", "phone-bob",
            "carol@setupay", "phone-carol",
            "dave@setupay", "phone-dave");

    private final AccountService accountService;
    private final PacketService packetService;
    private final SettlementService settlementService;
    private final MeshSimulator meshSimulator;

    private final Map<String, PacketRecord> packetsById = new ConcurrentHashMap<>();
    private final AtomicLong duplicatesPrevented = new AtomicLong();
    private final Map<String, Long> rejectionReasons = new ConcurrentHashMap<>();

    public PaymentFlowService(AccountService accountService, PacketService packetService,
                              SettlementService settlementService, MeshSimulator meshSimulator) {
        this.accountService = accountService;
        this.packetService = packetService;
        this.settlementService = settlementService;
        this.meshSimulator = meshSimulator;
    }

    public PacketRecord createPacket(String senderVpa, String receiverVpa, BigDecimal amount,
                                     Integer ttl, String senderDeviceId) {
        accountService.getAccount(senderVpa);   // Sender must exist.
        accountService.getAccount(receiverVpa); // Receiver must exist.
        String deviceId = (senderDeviceId != null && !senderDeviceId.isBlank())
                ? senderDeviceId
                : HOME_DEVICE_BY_VPA.getOrDefault(senderVpa, "phone-alice");
        meshSimulator.device(deviceId); // Validate the device id.
        PaymentPacket packet = packetService.createPacket(
                senderVpa, receiverVpa, amount, ttl == null ? 6 : ttl);
        PacketRecord record = new PacketRecord(packet, deviceId);
        packetsById.put(packet.packetId(), record);
        return record;
    }

    /**
     * Relays the packet along the cheapest route to the nearest bridge,
     * then the bridge uploads it for settlement.
     */
    public PacketRecord relay(String packetId) {
        PacketRecord record = getPacket(packetId);
        if ("SETTLED".equals(record.status) || "FAILED".equals(record.status)) {
            // Relaying an already-final packet again is just a duplicate upload.
            return bridgeUpload(packetId, lastBridgeOf(record));
        }

        Optional<RoutePlanner.Route> maybeRoute =
                meshSimulator.routeToNearestBridge(record.senderDeviceId);
        if (maybeRoute.isEmpty()) {
            return reject(record, "NO_ROUTE_TO_BRIDGE",
                    "No bridge node is reachable from " + record.senderDeviceId);
        }
        RoutePlanner.Route route = maybeRoute.get();
        record.route = route.path();
        record.hopCount = route.hops();

        if (route.hops() > record.packet.ttl()) {
            return reject(record, "TTL_EXCEEDED",
                    "Route needs " + route.hops() + " hops but packet TTL is " + record.packet.ttl());
        }

        record.status = "IN_TRANSIT";
        for (int i = 1; i < route.path().size(); i++) {
            record.journey.add("Hop " + i + ": " + route.path().get(i - 1)
                    + " -> " + route.path().get(i));
        }
        String bridgeId = route.path().get(route.path().size() - 1);
        return bridgeUpload(packetId, bridgeId);
    }

    /**
     * A bridge node with internet submits the packet to the backend.
     * Safe to call repeatedly: duplicates are detected by idempotency key
     * and never move money twice.
     */
    public PacketRecord bridgeUpload(String packetId, String bridgeDeviceId) {
        PacketRecord record = getPacket(packetId);
        if (bridgeDeviceId != null && !bridgeDeviceId.isBlank()) {
            if (!meshSimulator.device(bridgeDeviceId).bridge()) {
                throw new IllegalArgumentException(bridgeDeviceId + " is not a bridge device");
            }
        }

        PacketService.PacketOpening opening = packetService.openPacket(record.packet, Instant.now());
        if (opening.isRejected()) {
            return reject(record, opening.rejectionReason(),
                    "Bridge upload rejected: " + opening.rejectionReason());
        }
        PacketService.DecryptedPayment payment = opening.payment();

        SettlementService.SettlementResult result = settlementService.settle(
                record.packet.packetHash(),
                payment.senderVpa(),
                payment.receiverVpa(),
                payment.amount(),
                record.hopCount,
                String.join(",", record.route));

        record.transactionId = result.transaction().getId();
        if (result.duplicate()) {
            record.duplicateUploads++;
            duplicatesPrevented.incrementAndGet();
            record.journey.add("Duplicate upload from " + bridgeDeviceId
                    + " ignored — payment already settled exactly once");
        } else {
            record.status = result.transaction().getStatus().name();
            record.failureReason = result.transaction().getFailureReason();
            record.journey.add("Uploaded by " + bridgeDeviceId + " and "
                    + (record.failureReason == null
                            ? "settled successfully"
                            : "failed: " + record.failureReason));
        }
        return record;
    }

    public PacketRecord getPacket(String packetId) {
        PacketRecord record = packetsById.get(packetId);
        if (record == null) {
            throw new NoSuchElementException("No packet with id " + packetId);
        }
        return record;
    }

    public List<PacketRecord> listPackets() {
        return packetsById.values().stream()
                .sorted((a, b) -> b.packet.createdAt().compareTo(a.packet.createdAt()))
                .toList();
    }

    public long duplicatesPrevented() {
        return duplicatesPrevented.get();
    }

    public Map<String, Long> rejectionReasons() {
        return Map.copyOf(rejectionReasons);
    }

    private PacketRecord reject(PacketRecord record, String reason, String journeyNote) {
        if (!"REJECTED".equals(record.status)) {
            rejectionReasons.merge(reason, 1L, Long::sum);
        }
        record.status = "REJECTED";
        record.failureReason = reason;
        record.journey.add(journeyNote);
        return record;
    }

    private String lastBridgeOf(PacketRecord record) {
        return record.route.isEmpty()
                ? "bridge-north"
                : record.route.get(record.route.size() - 1);
    }
}
