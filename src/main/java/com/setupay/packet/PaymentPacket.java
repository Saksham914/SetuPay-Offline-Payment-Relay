package com.setupay.packet;

import java.time.Instant;

/**
 * An encrypted, self-contained payment instruction that can travel through
 * devices that have no internet connection.
 *
 * The packet deliberately carries no plaintext sender, receiver, or amount:
 * those live inside {@code encryptedPayload}, which only the backend can
 * decrypt. Relay devices see ciphertext, the wrapped AES key, and the IV.
 * They cannot read the payment, and changing any outer field either breaks
 * the packet hash or makes decryption fail at upload time.
 */
public record PaymentPacket(
        String packetId,
        Instant createdAt,
        Instant expiresAt,
        int ttl,
        String encryptedPayload,
        String wrappedKey,
        String iv,
        String packetHash
) {
}
