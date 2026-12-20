package com.setupay.web;

import com.setupay.repository.TransactionRepository;
import com.setupay.service.PaymentFlowService;
import com.setupay.web.dto.Dtos;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api")
public class PaymentController {

    private final PaymentFlowService paymentFlowService;
    private final TransactionRepository transactionRepository;

    public PaymentController(PaymentFlowService paymentFlowService,
                             TransactionRepository transactionRepository) {
        this.paymentFlowService = paymentFlowService;
        this.transactionRepository = transactionRepository;
    }

    /** Creates a hybrid-encrypted offline payment packet (not yet relayed or settled). */
    @PostMapping("/payments/packets")
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.PacketView createPacket(@Valid @RequestBody Dtos.CreatePacketRequest request) {
        return Dtos.PacketView.from(paymentFlowService.createPacket(
                request.senderVpa(), request.receiverVpa(), request.amount(),
                request.ttl(), request.senderDeviceId()));
    }

    /** Relays the packet through the mesh to the nearest bridge and settles it. */
    @PostMapping("/payments/packets/{packetId}/relay")
    public Dtos.PacketView relay(@PathVariable String packetId) {
        return Dtos.PacketView.from(paymentFlowService.relay(packetId));
    }

    /** Simulates a bridge node uploading the packet (safe to repeat). */
    @PostMapping("/payments/packets/{packetId}/bridge-upload")
    public Dtos.PacketView bridgeUpload(@PathVariable String packetId,
                                        @RequestBody(required = false) Dtos.BridgeUploadRequest request) {
        String bridgeDeviceId = request == null ? null : request.bridgeDeviceId();
        return Dtos.PacketView.from(paymentFlowService.bridgeUpload(packetId, bridgeDeviceId));
    }

    @GetMapping("/payments/packets")
    public List<Dtos.PacketView> listPackets() {
        return paymentFlowService.listPackets().stream().map(Dtos.PacketView::from).toList();
    }

    @GetMapping("/payments/packets/{packetId}")
    public Dtos.PacketView getPacket(@PathVariable String packetId) {
        return Dtos.PacketView.from(paymentFlowService.getPacket(packetId));
    }

    @GetMapping("/transactions")
    public List<Dtos.TransactionView> listTransactions() {
        return transactionRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(Dtos.TransactionView::from)
                .toList();
    }
}
