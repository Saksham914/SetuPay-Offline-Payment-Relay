package com.setupay.service;

import com.setupay.packet.PaymentPacket;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Creates hybrid-encrypted payment packets and opens packets that arrive
 * at a bridge node.
 *
 * Creation: the canonical payment payload is encrypted with a fresh
 * AES-256-GCM key, and that key is wrapped with the server RSA public key
 * (RSA-OAEP, SHA-256). The packet that travels through the mesh contains
 * only ciphertext — no plaintext sender, receiver, or amount.
 *
 * Opening checks, in order: outer expiry, packet hash, decryption
 * (tampered ciphertext/IV/wrapped key fails here), then validation of
 * the decrypted payload.
 */
@Service
public class PacketService {

    /** Payment details recovered by decrypting a packet at the backend. */
    public record DecryptedPayment(
            String senderVpa,
            String receiverVpa,
            BigDecimal amount,
            String nonce,
            Instant createdAt,
            Instant expiresAt,
            int ttl
    ) {
    }

    /** Result of opening a packet: exactly one of payment / rejectionReason. */
    public record PacketOpening(DecryptedPayment payment, String rejectionReason) {
        public boolean isRejected() {
            return rejectionReason != null;
        }

        static PacketOpening ok(DecryptedPayment payment) {
            return new PacketOpening(payment, null);
        }

        static PacketOpening rejected(String reason) {
            return new PacketOpening(null, reason);
        }
    }

    private final EncryptionService encryptionService;
    private final Duration packetValidity;

    public PacketService(EncryptionService encryptionService,
                         @Value("${setupay.packet-validity-minutes:15}") long validityMinutes) {
        this.encryptionService = encryptionService;
        this.packetValidity = Duration.ofMinutes(validityMinutes);
    }

    public PaymentPacket createPacket(String senderVpa, String receiverVpa, BigDecimal amount, int ttl) {
        Instant now = Instant.now();
        return createPacket(senderVpa, receiverVpa, amount, ttl, now, now.plus(packetValidity));
    }

    /** Visible for tests so expiry behaviour can be exercised without waiting. */
    PaymentPacket createPacket(String senderVpa, String receiverVpa, BigDecimal amount, int ttl,
                               Instant createdAt, Instant expiresAt) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero");
        }
        if (senderVpa.equals(receiverVpa)) {
            throw new IllegalArgumentException("Sender and receiver cannot be the same account");
        }
        if (ttl <= 0) {
            throw new IllegalArgumentException("TTL must be at least 1 hop");
        }

        // The payload stores epoch milliseconds, so truncate to keep the
        // outer expiry and the decrypted expiry exactly equal.
        createdAt = createdAt.truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        expiresAt = expiresAt.truncatedTo(java.time.temporal.ChronoUnit.MILLIS);

        String nonce = UUID.randomUUID().toString();
        String payload = canonicalPayload(
                senderVpa, receiverVpa, amount, nonce, createdAt, expiresAt, ttl);
        EncryptionService.EncryptedPayload encrypted = encryptionService.encrypt(payload);
        String packetHash = packetHash(
                encrypted.encryptedPayload(), encrypted.wrappedKey(), encrypted.iv(),
                expiresAt, ttl);
        return new PaymentPacket(
                UUID.randomUUID().toString(), createdAt, expiresAt, ttl,
                encrypted.encryptedPayload(), encrypted.wrappedKey(), encrypted.iv(),
                packetHash);
    }

    /**
     * Opens a packet uploaded by a bridge node. Returns the decrypted,
     * validated payment, or a rejection reason if it must not be settled.
     */
    public PacketOpening openPacket(PaymentPacket packet, Instant now) {
        if (now.isAfter(packet.expiresAt())) {
            return PacketOpening.rejected("PACKET_EXPIRED");
        }
        String expectedHash = packetHash(
                packet.encryptedPayload(), packet.wrappedKey(), packet.iv(),
                packet.expiresAt(), packet.ttl());
        if (!expectedHash.equals(packet.packetHash())) {
            return PacketOpening.rejected("PACKET_HASH_MISMATCH");
        }

        String plaintext;
        try {
            plaintext = encryptionService.decrypt(
                    packet.encryptedPayload(), packet.wrappedKey(), packet.iv());
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            // Tampered ciphertext/IV/wrapped key, or malformed Base64:
            // AES-GCM's auth tag (or RSA-OAEP unwrap) rejects it.
            return PacketOpening.rejected("DECRYPTION_FAILED");
        }

        DecryptedPayment payment;
        try {
            payment = parsePayload(plaintext);
        } catch (RuntimeException e) {
            return PacketOpening.rejected("INVALID_PAYLOAD");
        }
        if (payment.amount() == null || payment.amount().signum() <= 0
                || payment.senderVpa().equals(payment.receiverVpa())
                || payment.ttl() != packet.ttl()
                || !payment.expiresAt().equals(packet.expiresAt())) {
            return PacketOpening.rejected("INVALID_PAYLOAD");
        }
        if (now.isAfter(payment.expiresAt())) {
            return PacketOpening.rejected("PACKET_EXPIRED");
        }
        return PacketOpening.ok(payment);
    }

    /**
     * The exact string that gets encrypted. Field order and formatting are
     * fixed; amount is normalised to 2 decimal places so "500" and
     * "500.00" cannot produce different payloads for the same payment.
     */
    static String canonicalPayload(String senderVpa, String receiverVpa, BigDecimal amount,
                                   String nonce, Instant createdAt, Instant expiresAt, int ttl) {
        return String.join("|",
                senderVpa,
                receiverVpa,
                amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                nonce,
                Long.toString(createdAt.toEpochMilli()),
                Long.toString(expiresAt.toEpochMilli()),
                Integer.toString(ttl));
    }

    private DecryptedPayment parsePayload(String plaintext) {
        String[] parts = plaintext.split("\\|", -1);
        if (parts.length != 7) {
            throw new IllegalArgumentException("Malformed payment payload");
        }
        return new DecryptedPayment(
                parts[0],
                parts[1],
                new BigDecimal(parts[2]),
                parts[3],
                Instant.ofEpochMilli(Long.parseLong(parts[4])),
                Instant.ofEpochMilli(Long.parseLong(parts[5])),
                Integer.parseInt(parts[6]));
    }

    /**
     * SHA-256 over the outer (visible) packet fields. This hash is the
     * packet's fingerprint and doubles as the settlement idempotency key,
     * so the same packet can never settle twice.
     */
    static String packetHash(String encryptedPayload, String wrappedKey, String iv,
                             Instant expiresAt, int ttl) {
        return sha256Hex(String.join("|",
                encryptedPayload, wrappedKey, iv,
                Long.toString(expiresAt.toEpochMilli()),
                Integer.toString(ttl)));
    }

    static String sha256Hex(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available in this JDK", e);
        }
    }
}
