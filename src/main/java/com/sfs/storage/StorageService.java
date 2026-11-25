package com.sfs.storage;

import com.sfs.crypto.AesGcmObjectCipher;
import com.sfs.crypto.EncryptedObject;
import com.sfs.dto.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * On-disk object storage (10-spec §4.2, §6.7.4).
 *
 * <p>Layout: {@code <root>/objects/<key[0:2]>/<key[2:4]>/<key>} and
 * {@code <root>/tmp/}. The storage key is the only name ever written to disk;
 * the client-supplied original name is metadata only. Every path is normalized
 * and asserted to stay inside the storage root before any I/O.</p>
 *
 * <p>P4-④: the write path encrypts before the first byte reaches disk and the
 * read path authenticates/decrypts before returning plaintext. The on-disk
 * payload is exactly {@code nonce(12) || ciphertext || tag(16)}; the temporary
 * file never contains plaintext.</p>
 */
@Component
public class StorageService {

    private static final Logger log = LoggerFactory.getLogger(StorageService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String KEY_PATTERN = "^[0-9a-f]{64}$";

    private final Path root;
    private final Path objects;
    private final Path temp;
    private final AesGcmObjectCipher cipher;

    public StorageService(@Value("${sfs.storage.root:./storage}") String storageRoot,
                          AesGcmObjectCipher cipher) {
        this.cipher = cipher;
        Path candidate = Path.of(storageRoot).toAbsolutePath().normalize();
        rejectWebRoot(candidate);
        try {
            Files.createDirectories(candidate);
            this.root = candidate.toRealPath();
            this.objects = Files.createDirectories(root.resolve("objects"));
            this.temp = Files.createDirectories(root.resolve("tmp"));
        } catch (IOException exception) {
            // Never echo the absolute path (10-spec §5.4).
            throw new IllegalStateException("storage root is not usable", exception);
        }
    }

    /** 32 bytes from {@link SecureRandom} rendered as 64 lowercase hex characters. */
    public String newStorageKey() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    /** Absolutely resolved, normalized path of one object; throws if outside the root. */
    public Path objectPath(String storageKey) {
        if (storageKey == null || !storageKey.matches(KEY_PATTERN)) {
            throw new IllegalArgumentException("invalid storage key");
        }
        Path path = objects.resolve(storageKey.substring(0, 2))
                .resolve(storageKey.substring(2, 4))
                .resolve(storageKey)
                .normalize();
        if (!path.startsWith(objects)) {
            throw new IllegalArgumentException("storage key escapes the storage root");
        }
        return path;
    }

    /**
     * Encrypts plaintext and writes {@code nonce || ciphertext || tag} through
     * {@code tmp/} before atomically moving it into {@code objects/}.
     *
     * @return the fresh 12-byte nonce to persist in {@code files.nonce}
     */
    public byte[] write(String storageKey, byte[] plaintext) {
        EncryptedObject encrypted = cipher.encrypt(plaintext);
        writeEncrypted(storageKey, encrypted.bytes());
        return encrypted.nonce();
    }

    /**
     * Reads one object and authenticates/decrypts it. The nonce in the file
     * header must equal the persisted {@code files.nonce}; a missing object is
     * a server-side inconsistency (500), while any tamper is the frozen 409.
     */
    public byte[] read(String storageKey, byte[] expectedNonce) {
        return cipher.decrypt(readEncrypted(storageKey), expectedNonce);
    }

    private void writeEncrypted(String storageKey, byte[] content) {
        Path target = objectPath(storageKey);
        Path temporary = null;
        try {
            Files.createDirectories(target.getParent());
            // The test harness may reset the storage root between tests; the
            // cached tmp/ path can therefore be gone even though the bean lives.
            Files.createDirectories(temp);
            temporary = Files.createTempFile(temp, "upload-", ".part");
            Files.write(temporary, content, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            temporary = null;
        } catch (IOException exception) {
            // No storage key, path or exception message in the log.
            log.error("object write failed");
            throw ApiException.internalError();
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                    // Best effort; a leftover temp file is never served to clients.
                }
            }
        }
    }

    private byte[] readEncrypted(String storageKey) {
        Path path = objectPath(storageKey);
        try {
            return Files.readAllBytes(path);
        } catch (IOException exception) {
            log.error("object read failed");
            throw ApiException.internalError();
        }
    }

    /** Removes the object if present. Missing objects are not an error for delete. */
    public void delete(String storageKey) {
        Path path = objectPath(storageKey);
        try {
            Files.deleteIfExists(path);
        } catch (IOException exception) {
            log.warn("object delete failed");
        }
    }

    public boolean exists(String storageKey) {
        return Files.isRegularFile(objectPath(storageKey));
    }

    /**
     * Refuses a storage root below the web roots (10-spec §6.7.4). This is a
     * startup guard, not a runtime client-facing error.
     */
    private static void rejectWebRoot(Path candidate) {
        Path workingDirectory = Path.of("").toAbsolutePath().normalize();
        for (String webRoot : new String[]{
                "src/main/resources/static",
                "src/main/resources/public",
                "src/main/webapp"}) {
            if (candidate.startsWith(workingDirectory.resolve(webRoot))) {
                throw new IllegalStateException("storage root must not be inside the web root");
            }
        }
    }
}
