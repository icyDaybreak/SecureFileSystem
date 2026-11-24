/**
 * Encryption primitives: AES-256-GCM, nonce generation and the in-memory master
 * key provider (10-spec §4). Must not depend on Web or on storage layout.
 *
 * <p>Never log or expose key material, plaintext or nonces.</p>
 */
package com.sfs.crypto;
