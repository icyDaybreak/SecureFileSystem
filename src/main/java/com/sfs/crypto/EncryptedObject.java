package com.sfs.crypto;

/**
 * One encrypted object exactly as stored on disk (10-spec §4.2).
 *
 * @param nonce the 12-byte random nonce (also persisted in {@code files.nonce})
 * @param bytes {@code nonce || ciphertext || tag}, ready for the object store
 */
public record EncryptedObject(byte[] nonce, byte[] bytes) {
}
