package com.setupay.service;

import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.spec.MGF1ParameterSpec;
import java.util.Base64;

/**
 * Hybrid encryption for payment packets: AES-256-GCM encrypts the payload,
 * and RSA-OAEP (SHA-256) wraps the one-time AES key.
 *
 * Why hybrid? AES is fast and can encrypt data of any size, but both sides
 * would need the same secret key. RSA solves key delivery — anyone can
 * encrypt with the server's public key — but RSA alone is slow and can only
 * encrypt small inputs. So each packet gets a fresh random AES key for the
 * data, and RSA protects just that small key.
 *
 * SIMULATION LIMITATION: the server RSA-2048 keypair is generated at
 * startup and held in memory, so packets cannot be decrypted after a
 * restart. A production system would use managed keys, ideally in an HSM.
 */
@Service
public class EncryptionService {

    /** The encrypted pieces that travel inside a packet. */
    public record EncryptedPayload(String encryptedPayload, String wrappedKey, String iv) {
    }

    private static final int AES_KEY_BITS = 256;
    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;

    private final KeyPair serverKeyPair;
    private final SecureRandom secureRandom = new SecureRandom();

    public EncryptionService() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            this.serverKeyPair = generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("RSA is not available in this JDK", e);
        }
    }

    /** Encrypts one payment payload with a fresh AES key wrapped by RSA-OAEP. */
    public EncryptedPayload encrypt(String plaintextPayload) {
        try {
            KeyGenerator keyGenerator = KeyGenerator.getInstance("AES");
            keyGenerator.init(AES_KEY_BITS, secureRandom);
            SecretKey aesKey = keyGenerator.generateKey();

            byte[] iv = new byte[GCM_IV_BYTES];
            secureRandom.nextBytes(iv);

            Cipher aesCipher = Cipher.getInstance("AES/GCM/NoPadding");
            aesCipher.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] ciphertext = aesCipher.doFinal(plaintextPayload.getBytes(StandardCharsets.UTF_8));

            Cipher rsaCipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
            rsaCipher.init(Cipher.ENCRYPT_MODE, serverKeyPair.getPublic(), oaepSpec());
            byte[] wrappedKey = rsaCipher.doFinal(aesKey.getEncoded());

            Base64.Encoder encoder = Base64.getEncoder();
            return new EncryptedPayload(
                    encoder.encodeToString(ciphertext),
                    encoder.encodeToString(wrappedKey),
                    encoder.encodeToString(iv));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not encrypt payment packet", e);
        }
    }

    /**
     * Unwraps the AES key with the server RSA private key and decrypts the
     * payload. AES-GCM is authenticated encryption: if the ciphertext or IV
     * was tampered with, the auth tag check fails and this throws.
     */
    public String decrypt(String encryptedPayload, String wrappedKey, String iv)
            throws GeneralSecurityException {
        Base64.Decoder decoder = Base64.getDecoder();

        Cipher rsaCipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        rsaCipher.init(Cipher.DECRYPT_MODE, serverKeyPair.getPrivate(), oaepSpec());
        byte[] aesKeyBytes = rsaCipher.doFinal(decoder.decode(wrappedKey));
        SecretKey aesKey = new SecretKeySpec(aesKeyBytes, "AES");

        Cipher aesCipher = Cipher.getInstance("AES/GCM/NoPadding");
        aesCipher.init(Cipher.DECRYPT_MODE, aesKey,
                new GCMParameterSpec(GCM_TAG_BITS, decoder.decode(iv)));
        byte[] plaintext = aesCipher.doFinal(decoder.decode(encryptedPayload));
        return new String(plaintext, StandardCharsets.UTF_8);
    }

    private OAEPParameterSpec oaepSpec() {
        return new OAEPParameterSpec(
                "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);
    }
}
