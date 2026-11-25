package com.sfs.crypto;

/**
 * Internal marker for "the object header nonce differs from {@code files.nonce}".
 *
 * <p>The client-facing response is still the frozen 409 {@code INTEGRITY_FAILURE}
 * body (10-spec §4.7). This marker exists so {@code FileService} can audit the
 * precise {@code NONCE_MISMATCH} reason instead of the generic {@code TAMPERED},
 * without exposing the distinction on the wire.</p>
 */
public final class NonceMismatchException extends RuntimeException {

    public NonceMismatchException() {
        super(null, null, false, false);
    }
}
