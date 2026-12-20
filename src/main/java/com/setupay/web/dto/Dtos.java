package com.setupay.web.dto;

import com.setupay.domain.Account;
import com.setupay.domain.PaymentTransaction;
import com.setupay.service.PaymentFlowService;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Request and response shapes for the REST API. */
public final class Dtos {

    private Dtos() {
    }

    public record CreateAccountRequest(
            @NotBlank String vpa,
            @NotBlank String holderName,
            @NotNull @DecimalMin(value = "0.00") BigDecimal openingBalance
    ) {
    }

    public record AccountView(String vpa, String holderName, BigDecimal balance) {
        public static AccountView from(Account account) {
            return new AccountView(account.getVpa(), account.getHolderName(), account.getBalance());
        }
    }

    public record CreatePacketRequest(
            @NotBlank String senderVpa,
            @NotBlank String receiverVpa,
            @NotNull @DecimalMin(value = "0.01", message = "Amount must be greater than zero")
            BigDecimal amount,
            Integer ttl,
            String senderDeviceId
    ) {
    }

    public record BridgeUploadRequest(String bridgeDeviceId) {
    }

    /**
     * What a relay device would see: ciphertext only. No plaintext sender,
     * receiver, or amount — those exist only inside the encrypted payload
     * until the backend decrypts it at settlement time.
     */
    public record PacketView(
            String packetId,
            String senderDeviceId,
            String status,
            int ttl,
            int hopCount,
            List<String> route,
            List<String> journey,
            String failureReason,
            int duplicateUploads,
            Long transactionId,
            String encryptedPayload,
            String wrappedKey,
            String iv,
            String packetHash,
            Instant createdAt,
            Instant expiresAt
    ) {
        public static PacketView from(PaymentFlowService.PacketRecord record) {
            return new PacketView(
                    record.getPacket().packetId(),
                    record.getSenderDeviceId(),
                    record.getStatus(),
                    record.getPacket().ttl(),
                    record.getHopCount(),
                    record.getRoute(),
                    record.getJourney(),
                    record.getFailureReason(),
                    record.getDuplicateUploads(),
                    record.getTransactionId(),
                    record.getPacket().encryptedPayload(),
                    record.getPacket().wrappedKey(),
                    record.getPacket().iv(),
                    record.getPacket().packetHash(),
                    record.getPacket().createdAt(),
                    record.getPacket().expiresAt());
        }
    }

    public record TransactionView(
            Long id,
            String senderVpa,
            String receiverVpa,
            BigDecimal amount,
            String status,
            String failureReason,
            int hopCount,
            String route,
            Instant createdAt
    ) {
        public static TransactionView from(PaymentTransaction tx) {
            return new TransactionView(tx.getId(), tx.getSenderVpa(), tx.getReceiverVpa(),
                    tx.getAmount(), tx.getStatus().name(), tx.getFailureReason(),
                    tx.getHopCount(), tx.getRoute(), tx.getCreatedAt());
        }
    }
}
