package com.sfs.storage;

import com.sfs.dto.ApiException;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Content-first type detection for the 8-name upload whitelist (10-spec
 * §6.7.2, R-10). The client {@code Content-Type} is never trusted and the
 * extension must agree with the bytes.
 */
@Component
public final class ContentTypeDetector {

    private static final byte[] PDF = {'%', 'P', 'D', 'F', '-'};
    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] ZIP = {'P', 'K', 0x03, 0x04};

    private static final int MAX_ZIP_ENTRIES = 1000;
    private static final long MAX_ZIP_UNCOMPRESSED_BYTES = 50L * 1024 * 1024;

    /** Extension plus the MIME type derived from it (never from the request). */
    public record DetectedType(String extension, String mimeType) {
    }

    public DetectedType detect(String originalName, byte[] content) {
        String extension = extensionOf(originalName);
        if (extension == null) {
            throw unsupported();
        }
        return switch (extension) {
            case "pdf" -> require(content, PDF, "pdf", "application/pdf");
            case "png" -> require(content, PNG, "png", "image/png");
            case "jpg", "jpeg" -> require(content, JPEG, extension, "image/jpeg");
            case "docx" -> docx(content);
            case "zip" -> zip(content);
            case "txt" -> text(content, "txt", "text/plain");
            case "csv" -> text(content, "csv", "text/csv");
            default -> throw unsupported();
        };
    }

    private static DetectedType require(byte[] content, byte[] magic, String extension, String mimeType) {
        if (content.length < magic.length || !Arrays.equals(Arrays.copyOf(content, magic.length), magic)) {
            throw unsupported();
        }
        return new DetectedType(extension, mimeType);
    }

    private static DetectedType docx(byte[] content) {
        ZipSummary summary = inspectZip(content);
        if (!summary.docx()) {
            throw unsupported();
        }
        return new DetectedType("docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
    }

    private static DetectedType zip(byte[] content) {
        ZipSummary summary = inspectZip(content);
        // A .zip that is actually a docx is a content/extension mismatch.
        if (summary.docx()) {
            throw unsupported();
        }
        return new DetectedType("zip", "application/zip");
    }

    private static DetectedType text(byte[] content, String extension, String mimeType) {
        if (startsWithAny(content, PDF, PNG, JPEG, ZIP)) {
            throw unsupported();
        }
        for (byte value : content) {
            int unsigned = value & 0xFF;
            if (unsigned == 0 || unsigned == 0x7F) {
                throw unsupported();
            }
            if (unsigned < 0x20 && unsigned != '\t' && unsigned != '\n'
                    && unsigned != '\r' && unsigned != '\f') {
                throw unsupported();
            }
        }
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            decoder.decode(ByteBuffer.wrap(content));
        } catch (CharacterCodingException invalidUtf8) {
            throw unsupported();
        }
        return new DetectedType(extension, mimeType);
    }

    /**
     * Validates a ZIP (entry count, uncompressed budget, safe entry names) and
     * reports whether it is a Word document. {@code ZipInputStream} throws on a
     * malformed archive, which also covers the "valid central directory" rule
     * for our purposes.
     */
    private static ZipSummary inspectZip(byte[] content) {
        if (content.length < ZIP.length || !startsWithAny(content, ZIP)) {
            throw unsupported();
        }
        int entries = 0;
        long uncompressed = 0;
        boolean contentTypes = false;
        boolean documentXml = false;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(content))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                entries++;
                if (entries > MAX_ZIP_ENTRIES) {
                    throw unsupported();
                }
                String name = entry.getName();
                if (name == null || !safeEntryName(name)) {
                    throw unsupported();
                }
                if (name.equals("[Content_Types].xml")) {
                    contentTypes = true;
                }
                if (name.equals("word/document.xml")) {
                    documentXml = true;
                }
                byte[] buffer = new byte[8192];
                int read;
                while ((read = zip.read(buffer)) != -1) {
                    uncompressed += read;
                    if (uncompressed > MAX_ZIP_UNCOMPRESSED_BYTES) {
                        throw unsupported();
                    }
                }
                zip.closeEntry();
            }
        } catch (IOException malformed) {
            throw unsupported();
        }
        if (entries == 0) {
            throw unsupported();
        }
        return new ZipSummary(contentTypes && documentXml);
    }

    private static boolean safeEntryName(String name) {
        if (name.isEmpty() || name.indexOf('\0') >= 0) {
            return false;
        }
        // ZIP entries use '/', but a Windows-style '\' is equally ambiguous.
        String normalized = name.replace('\\', '/');
        if (normalized.startsWith("/") || (normalized.length() > 1 && normalized.charAt(1) == ':')) {
            return false;
        }
        for (String segment : normalized.split("/")) {
            if (segment.equals("..")) {
                return false;
            }
        }
        return true;
    }

    private static String extensionOf(String originalName) {
        if (originalName == null) {
            return null;
        }
        int dot = originalName.lastIndexOf('.');
        if (dot < 0 || dot == originalName.length() - 1) {
            return null;
        }
        return originalName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean startsWithAny(byte[] content, byte[]... magics) {
        for (byte[] magic : magics) {
            if (content.length >= magic.length
                    && Arrays.equals(Arrays.copyOf(content, magic.length), magic)) {
                return true;
            }
        }
        return false;
    }

    private static ApiException unsupported() {
        return ApiException.badRequest("不支持的文件类型");
    }

    private record ZipSummary(boolean docx) {
    }
}
