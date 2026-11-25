package com.sfs.crypto;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Plaintext SHA-256 helpers (10-spec §4.1, §4.6).
 *
 * <p>Digests are 64 lowercase hexadecimal characters. Comparison uses
 * {@link MessageDigest#isEqual(byte[], byte[])} so a mismatch cannot be timed
 * byte by byte (10-spec §4.8).</p>
 */
public final class Sha256 {

    private static final HexFormat HEX = HexFormat.of();
    private static final char[] HEX_DIGITS = "0123456789abcdef".toCharArray();

    private Sha256() {
    }

    /** Lowercase hex SHA-256 of the plaintext. */
    public static String hex(byte[] plaintext) {
        return HEX.formatHex(digest(plaintext));
    }

    /** Constant-time comparison of plaintext against a stored lowercase hex digest. */
    public static boolean matches(byte[] plaintext, String expectedHex) {
        if (expectedHex == null || expectedHex.length() != 64) {
            return false;
        }
        byte[] expected = new byte[32];
        for (int index = 0; index < expected.length; index++) {
            int high = hexValue(expectedHex.charAt(index * 2));
            int low = hexValue(expectedHex.charAt(index * 2 + 1));
            if (high < 0 || low < 0) {
                return false;
            }
            expected[index] = (byte) ((high << 4) | low);
        }
        return MessageDigest.isEqual(digest(plaintext), expected);
    }

    private static byte[] digest(byte[] plaintext) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(plaintext);
        } catch (NoSuchAlgorithmException impossible) {
            // SHA-256 is mandatory in every Java platform.
            throw new IllegalStateException("SHA-256 is unavailable");
        }
    }

    private static int hexValue(char character) {
        for (int index = 0; index < HEX_DIGITS.length; index++) {
            if (HEX_DIGITS[index] == character) {
                return index;
            }
        }
        return -1;
    }
}
