/**
 * On-disk object storage: storage keys, safe file names and content-type
 * detection (10-spec §4.2, §6.7.2, §6.7.3). No dependency on Web.
 *
 * <p>P4-② writes the final object as plaintext under a random key; P4-④ changes
 * the payload to nonce/ciphertext/tag. The key and path rules do not change.</p>
 */
package com.sfs.storage;
