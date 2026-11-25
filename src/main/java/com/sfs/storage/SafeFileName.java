package com.sfs.storage;

import com.sfs.dto.ApiException;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;

/**
 * Original-name validation for uploads (10-spec §6.7.3, R-16).
 *
 * <p>The result is metadata only; the on-disk name is always the random
 * storage key. Path semantics are <strong>rejected</strong>, never sanitized:
 * replacing separators and continuing would make a malicious name look
 * acceptable while the original stayed ambiguous.</p>
 */
@Component
public final class SafeFileName {

    private static final int MAX_LENGTH = 255;
    private static final Set<String> WINDOWS_RESERVED = Set.of(
            "CON", "PRN", "AUX", "NUL",
            "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9");

    /** Returns the NFC-normalized name, or throws 400 {@code 文件名不合法}. */
    public String validate(String originalName) {
        if (originalName == null) {
            throw badName();
        }
        String name = Normalizer.normalize(originalName, Normalizer.Form.NFC);
        if (name.isEmpty() || name.length() > MAX_LENGTH) {
            throw badName();
        }
        // "." and ".." are path segments, and absolute paths start with a separator.
        if (name.equals(".") || name.equals("..")
                || name.startsWith("/") || name.startsWith("\\")
                || name.contains("..")) {
            throw badName();
        }

        for (int index = 0; index < name.length(); index++) {
            char value = name.charAt(index);
            // C0/C1 controls, NUL, CR, LF, DEL and both path separators.
            if (Character.isISOControl(value) || value == '/' || value == '\\') {
                throw badName();
            }
            // A colon is a Windows drive prefix or an alternate data stream.
            if (value == ':') {
                throw badName();
            }
        }

        if (name.charAt(0) == ' '
                || name.charAt(name.length() - 1) == ' '
                || name.charAt(name.length() - 1) == '.') {
            throw badName();
        }

        String base = name;
        int firstDot = base.indexOf('.');
        if (firstDot >= 0) {
            base = base.substring(0, firstDot);
        }
        if (WINDOWS_RESERVED.contains(base.trim().toUpperCase(Locale.ROOT))) {
            throw badName();
        }
        return name;
    }

    private static ApiException badName() {
        return ApiException.badRequest("文件名不合法");
    }
}
