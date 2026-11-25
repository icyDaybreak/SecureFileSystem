package com.sfs.crypto;

import org.springframework.stereotype.Component;

import javax.crypto.spec.SecretKeySpec;
import java.util.Arrays;
import java.util.Base64;

/**
 * Loads the 256-bit AES master key from the {@code SFS_MASTER_KEY} environment
 * variable (10-spec §4.4).
 *
 * <p>The variable must contain Base64 for exactly 32 bytes. A missing, blank,
 * malformed or wrongly sized value aborts startup with the single frozen error
 * message below. The value itself, its prefix/suffix and any decoder detail are
 * never logged, echoed or attached as a cause (10-spec §5.4, skill red line 3).
 * The provider deliberately reads {@link System#getenv(String)} only; it does
 * not consult Spring configuration properties.</p>
 */
@Component
public final class MasterKeyProvider {

    /** Environment variable name; the only place the key may come from. */
    public static final String ENV_VAR = "SFS_MASTER_KEY";

    /** Frozen TC-R25 / §4.4 message. Contains no key material. */
    public static final String ERROR_MESSAGE =
            "SFS_MASTER_KEY is missing or invalid: expected Base64-encoded 32 bytes";

    public static final int KEY_BYTES = 32;

    private final SecretKeySpec key;

    public MasterKeyProvider() {
        this.key = parse(System.getenv(ENV_VAR));
    }

    /** The AES key. Callers must not log or serialize it. */
    public SecretKeySpec key() {
        return key;
    }

    private static SecretKeySpec parse(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            throw invalid();
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(encoded.trim());
        } catch (IllegalArgumentException malformed) {
            // Never chain the decoder exception: it can quote the input.
            throw invalid();
        }
        if (decoded.length != KEY_BYTES) {
            Arrays.fill(decoded, (byte) 0);
            throw invalid();
        }
        try {
            // SecretKeySpec copies the bytes, so the local copy can be cleared.
            return new SecretKeySpec(decoded, "AES");
        } finally {
            Arrays.fill(decoded, (byte) 0);
        }
    }

    private static IllegalStateException invalid() {
        // No cause and no message derived from the value.
        return new IllegalStateException(ERROR_MESSAGE);
    }
}
