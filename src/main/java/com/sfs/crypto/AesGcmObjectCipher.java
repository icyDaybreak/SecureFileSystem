package com.sfs.crypto;

import com.sfs.dto.ApiException;
import org.springframework.stereotype.Component;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * AES-256-GCM object encryption (10-spec §4.1–§4.3).
 *
 * <ul>
 *   <li>Transformation {@code AES/GCM/NoPadding}, 256-bit key, 128-bit tag.</li>
 *   <li>A fresh 96-bit nonce is generated with {@link SecureRandom} for every
 *       encryption; a nonce is never reused, derived from metadata or fixed
 *       (skill red line 4).</li>
 *   <li>AAD is the fixed ASCII string {@code SFSv1}, binding the version.</li>
 *   <li>Stored format is {@code nonce(12) || ciphertext(N) || tag(16)} with no
 *       header, Base64 or newline.</li>
 * </ul>
 *
 * <p>Any authentication or nonce failure surfaces as the frozen 409
 * {@code INTEGRITY_FAILURE} body and no plaintext bytes. Exception details are
 * not logged or chained (10-spec §4.7, §5.4).</p>
 */
@Component
public final class AesGcmObjectCipher {

    public static final int NONCE_BYTES = 12;
    public static final int TAG_BITS = 128;
    public static final int TAG_BYTES = 16;
    public static final int MIN_OBJECT_BYTES = NONCE_BYTES + TAG_BYTES;

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final byte[] AAD = "SFSv1".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final MasterKeyProvider masterKeyProvider;

    public AesGcmObjectCipher(MasterKeyProvider masterKeyProvider) {
        this.masterKeyProvider = masterKeyProvider;
    }

    /**
     * Encrypts plaintext with a brand-new nonce.
     *
     * @return the nonce and the exact {@code nonce || ciphertext || tag} bytes
     */
    public EncryptedObject encrypt(byte[] plaintext) {
        byte[] nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, masterKeyProvider.key(),
                    new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(AAD);
            // doFinal returns ciphertext || tag.
            byte[] ciphertextAndTag = cipher.doFinal(plaintext);
            byte[] stored = new byte[NONCE_BYTES + ciphertextAndTag.length];
            System.arraycopy(nonce, 0, stored, 0, NONCE_BYTES);
            System.arraycopy(ciphertextAndTag, 0, stored, NONCE_BYTES, ciphertextAndTag.length);
            Arrays.fill(ciphertextAndTag, (byte) 0);
            return new EncryptedObject(nonce, stored);
        } catch (GeneralSecurityException failure) {
            // No algorithm/parameter detail reaches the client or log.
            throw ApiException.internalError();
        }
    }

    /**
     * Authenticates and decrypts one stored object.
     *
     * @param stored        {@code nonce || ciphertext || tag}
     * @param expectedNonce the 12 bytes persisted in {@code files.nonce}
     * @return the plaintext; never partial, because GCM verifies the tag first
     */
    public byte[] decrypt(byte[] stored, byte[] expectedNonce) {
        if (stored == null || stored.length < MIN_OBJECT_BYTES) {
            throw ApiException.integrityFailure();
        }
        if (expectedNonce == null || expectedNonce.length != NONCE_BYTES) {
            throw ApiException.integrityFailure();
        }
        byte[] nonce = Arrays.copyOfRange(stored, 0, NONCE_BYTES);
        try {
            // Constant-time header/DB nonce comparison (10-spec §4.3.3).
            if (!MessageDigest.isEqual(nonce, expectedNonce)) {
                throw ApiException.integrityFailure();
            }
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, masterKeyProvider.key(),
                    new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(AAD);
            return cipher.doFinal(stored, NONCE_BYTES, stored.length - NONCE_BYTES);
        } catch (AEADBadTagException tampered) {
            throw ApiException.integrityFailure();
        } catch (GeneralSecurityException inconsistent) {
            // Wrong key, truncated object or a corrupt header: same frozen body.
            throw ApiException.integrityFailure();
        } finally {
            Arrays.fill(nonce, (byte) 0);
        }
    }
}
