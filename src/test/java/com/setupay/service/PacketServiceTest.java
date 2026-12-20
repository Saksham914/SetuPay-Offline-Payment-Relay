package com.setupay.service;

import com.setupay.packet.PaymentPacket;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class PacketServiceTest {

    @Autowired
    private AccountService accountService;

    @Autowired
    private PacketService packetService;

    private String[] twoAccounts() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String sender = "pkt-sender-" + suffix + "@setupay";
        String receiver = "pkt-receiver-" + suffix + "@setupay";
        accountService.createAccount(sender, "Packet Sender", new BigDecimal("1000.00"));
        accountService.createAccount(receiver, "Packet Receiver", new BigDecimal("0.00"));
        return new String[]{sender, receiver};
    }

    /** Flips one byte of a Base64 value, simulating relay-device tampering. */
    private String flipByte(String base64) {
        byte[] bytes = Base64.getDecoder().decode(base64);
        bytes[0] ^= 1;
        return Base64.getEncoder().encodeToString(bytes);
    }

    /**
     * Rebuilds a packet with one outer field replaced and the packet hash
     * recomputed, so the test exercises decryption failure itself rather
     * than the earlier hash-mismatch check.
     */
    private PaymentPacket withFieldReplaced(PaymentPacket packet, String encryptedPayload,
                                            String wrappedKey, String iv) {
        String hash = PacketService.packetHash(
                encryptedPayload, wrappedKey, iv, packet.expiresAt(), packet.ttl());
        return new PaymentPacket(packet.packetId(), packet.createdAt(), packet.expiresAt(),
                packet.ttl(), encryptedPayload, wrappedKey, iv, hash);
    }

    @Test
    void validEncryptedPacketDecryptsToOriginalPayment() {
        String[] vpas = twoAccounts();
        PaymentPacket packet = packetService.createPacket(
                vpas[0], vpas[1], new BigDecimal("250.00"), 6);

        // The packet travelling through the mesh exposes no plaintext.
        assertFalse(packet.encryptedPayload().contains(vpas[0]));
        assertFalse(packet.encryptedPayload().contains("250"));

        PacketService.PacketOpening opening = packetService.openPacket(packet, Instant.now());
        assertFalse(opening.isRejected(), "Valid packet must open: " + opening.rejectionReason());
        assertEquals(vpas[0], opening.payment().senderVpa());
        assertEquals(vpas[1], opening.payment().receiverVpa());
        assertEquals(0, opening.payment().amount().compareTo(new BigDecimal("250.00")));
        assertEquals(6, opening.payment().ttl());
    }

    @Test
    void tamperedCiphertextIsRejected() {
        String[] vpas = twoAccounts();
        PaymentPacket packet = packetService.createPacket(
                vpas[0], vpas[1], new BigDecimal("250.00"), 6);

        // A relay device flips a byte of the ciphertext (hash recomputed so
        // the AES-GCM auth tag is what catches it).
        PaymentPacket tampered = withFieldReplaced(packet,
                flipByte(packet.encryptedPayload()), packet.wrappedKey(), packet.iv());

        PacketService.PacketOpening opening = packetService.openPacket(tampered, Instant.now());
        assertEquals("DECRYPTION_FAILED", opening.rejectionReason());
    }

    @Test
    void tamperedWrappedKeyIsRejected() {
        String[] vpas = twoAccounts();
        PaymentPacket packet = packetService.createPacket(
                vpas[0], vpas[1], new BigDecimal("250.00"), 6);

        PaymentPacket tampered = withFieldReplaced(packet,
                packet.encryptedPayload(), flipByte(packet.wrappedKey()), packet.iv());

        PacketService.PacketOpening opening = packetService.openPacket(tampered, Instant.now());
        assertEquals("DECRYPTION_FAILED", opening.rejectionReason());
    }

    @Test
    void tamperedIvIsRejected() {
        String[] vpas = twoAccounts();
        PaymentPacket packet = packetService.createPacket(
                vpas[0], vpas[1], new BigDecimal("250.00"), 6);

        PaymentPacket tampered = withFieldReplaced(packet,
                packet.encryptedPayload(), packet.wrappedKey(), flipByte(packet.iv()));

        PacketService.PacketOpening opening = packetService.openPacket(tampered, Instant.now());
        assertEquals("DECRYPTION_FAILED", opening.rejectionReason());
    }

    @Test
    void tamperedPacketWithoutHashUpdateIsRejected() {
        String[] vpas = twoAccounts();
        PaymentPacket packet = packetService.createPacket(
                vpas[0], vpas[1], new BigDecimal("250.00"), 6);

        // Tampering without fixing the hash is caught even earlier.
        PaymentPacket tampered = new PaymentPacket(
                packet.packetId(), packet.createdAt(), packet.expiresAt(), packet.ttl(),
                flipByte(packet.encryptedPayload()), packet.wrappedKey(), packet.iv(),
                packet.packetHash());

        PacketService.PacketOpening opening = packetService.openPacket(tampered, Instant.now());
        assertEquals("PACKET_HASH_MISMATCH", opening.rejectionReason());
    }

    @Test
    void expiredPacketIsRejected() {
        String[] vpas = twoAccounts();
        Instant createdAt = Instant.now().minus(Duration.ofHours(1));
        PaymentPacket packet = packetService.createPacket(
                vpas[0], vpas[1], new BigDecimal("250.00"), 6,
                createdAt, createdAt.plus(Duration.ofMinutes(15)));

        PacketService.PacketOpening opening = packetService.openPacket(packet, Instant.now());
        assertTrue(opening.isRejected());
        assertEquals("PACKET_EXPIRED", opening.rejectionReason());
    }
}
