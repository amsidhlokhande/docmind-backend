package com.amsidh.mvc.util;

import com.amsidh.mvc.exception.DocMindException;
import com.amsidh.mvc.exception.ErrorCode;
import com.amsidh.mvc.exception.InvalidFileException;
import com.amsidh.mvc.exception.UnsupportedFileTypeException;
import lombok.extern.slf4j.Slf4j;
import org.apache.tika.Tika;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Security-hardened validation utility for uploaded documents.
 * Enforces extension allowlisting, filename traversal checks, Apache Tika magic-byte/content detection,
 * DOCX archive structure checks, size/batch caps, and streaming SHA-256 hashing.
 */
@Slf4j
public final class FileValidationUtil {

    public static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "docx", "txt", "md", "csv");
    public static final long MAX_FILE_SIZE_BYTES = 25L * 1024L * 1024L;
    public static final int MAX_BATCH_FILES = 10;

    private static final int MAX_FILENAME_LENGTH = 255;
    private static final int STREAM_BUFFER_SIZE = 8192;
    private static final int TEXT_INSPECTION_BYTES = 8192;
    private static final int MAX_ZIP_ENTRIES_TO_INSPECT = 200;

    private static final String DOCX_MIME =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final String TIKA_OOXML_MIME = "application/x-tika-ooxml";
    private static final String ZIP_MIME = "application/zip";
    private static final String PDF_MIME = "application/pdf";
    private static final String OCTET_STREAM_MIME = "application/octet-stream";

    private static final Pattern WINDOWS_DRIVE_PATTERN = Pattern.compile("^[A-Za-z]:.*");
    private static final Pattern UNSAFE_FILENAME_CHARS = Pattern.compile("[^A-Za-z0-9._ -]");
    private static final Pattern MULTI_UNDERSCORE = Pattern.compile("_+");
    private static final Pattern MULTI_WHITESPACE = Pattern.compile("\\s+");

    private static final Map<String, Set<String>> ALLOWED_DETECTED_MIME_TYPES = Map.of(
            "pdf", Set.of(PDF_MIME),
            "docx", Set.of(DOCX_MIME, TIKA_OOXML_MIME, ZIP_MIME),
            "txt", Set.of(
                    "text/plain",
                    "text/markdown",
                    "text/x-markdown",
                    "text/x-web-markdown",
                    "text/csv",
                    "application/csv",
                    "text/x-csv",
                    "text/tab-separated-values",
                    "text/x-log"
            ),
            "md", Set.of(
                    "text/plain",
                    "text/markdown",
                    "text/x-markdown",
                    "text/x-web-markdown"
            ),
            "csv", Set.of(
                    "text/plain",
                    "text/csv",
                    "application/csv",
                    "text/x-csv",
                    "text/tab-separated-values"
            )
    );

    private static final Map<String, Set<String>> ALLOWED_DECLARED_MIME_TYPES = Map.of(
            "pdf", Set.of(PDF_MIME, "application/x-pdf", OCTET_STREAM_MIME),
            "docx", Set.of(DOCX_MIME, TIKA_OOXML_MIME, ZIP_MIME, OCTET_STREAM_MIME),
            "txt", Set.of("text/plain", OCTET_STREAM_MIME),
            "md", Set.of("text/plain", "text/markdown", "text/x-markdown", "text/x-web-markdown", OCTET_STREAM_MIME),
            "csv", Set.of("text/plain", "text/csv", "application/csv", "text/x-csv", "application/vnd.ms-excel", OCTET_STREAM_MIME)
    );

    private static final Map<String, String> CANONICAL_CONTENT_TYPES = Map.of(
            "pdf", PDF_MIME,
            "docx", DOCX_MIME,
            "txt", "text/plain",
            "md", "text/markdown",
            "csv", "text/csv"
    );

    private static final Set<String> TEXT_EXTENSIONS = Set.of("txt", "md", "csv");

    private static final Tika TIKA = new Tika();

    private FileValidationUtil() {
    }

    /**
     * Immutable validation result containing safe metadata and SHA-256 digest.
     */
    public record ValidatedFile(
            String originalFilename,
            String sanitizedFilename,
            String fileExtension,
            String contentType,
            long fileSize,
            String checksumSha256
    ) {
    }

    /**
     * Validates a batch upload list against emptiness and maximum batch file count.
     */
    public static void validateBatch(List<MultipartFile> files) {
        if (files == null || files.isEmpty()) {
            throw new InvalidFileException("At least one file must be provided for batch upload.");
        }
        if (files.size() > MAX_BATCH_FILES) {
            throw new InvalidFileException(
                    "Batch upload exceeds maximum allowed file count of " + MAX_BATCH_FILES + " (received " + files.size() + ")."
            );
        }
        for (int i = 0; i < files.size(); i++) {
            if (files.get(i) == null) {
                throw new InvalidFileException("File at index " + i + " must not be null.");
            }
        }
    }

    /**
     * Performs full security validation on a single uploaded file, including filename checks,
     * extension allowlist, declared MIME compatibility, content/magic-byte detection via Apache Tika,
     * DOCX archive verification, text binary-byte rejection, and streaming SHA-256 computation.
     */
    public static ValidatedFile validateFile(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() <= 0) {
            throw new InvalidFileException("Uploaded file must not be null or empty.");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new DocMindException(
                    ErrorCode.FILE_SIZE_EXCEEDED,
                    "File size " + file.getSize() + " bytes exceeds maximum allowed limit of "
                            + MAX_FILE_SIZE_BYTES + " bytes (25 MB)."
            );
        }

        String rawFilename = file.getOriginalFilename();
        validateRawFilename(rawFilename);

        String extension = extractExtension(rawFilename);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new UnsupportedFileTypeException(
                    "Unsupported file extension '." + extension + "'. Allowed extensions: "
                            + String.join(", ", ALLOWED_EXTENSIONS.stream().sorted().toList())
            );
        }

        String sanitizedFilename = sanitizeFilename(rawFilename);
        validateDeclaredContentType(file.getContentType(), extension);
        validateFileContent(file, extension);

        String checksumSha256;
        try (InputStream in = file.getInputStream()) {
            checksumSha256 = computeSha256(in);
        } catch (IOException ex) {
            throw new InvalidFileException("Failed to read uploaded file stream for checksum calculation.", ex);
        }

        String canonicalContentType = CANONICAL_CONTENT_TYPES.getOrDefault(extension, "application/octet-stream");
        return new ValidatedFile(
                rawFilename,
                sanitizedFilename,
                extension,
                canonicalContentType,
                file.getSize(),
                checksumSha256
        );
    }

    /**
     * Validates that the raw filename contains no null bytes, control characters, path separators,
     * absolute paths, drive prefixes, or path traversal sequences.
     */
    public static void validateRawFilename(String filename) {
        if (!StringUtils.hasText(filename)) {
            throw new InvalidFileException("Filename must not be null or blank.");
        }
        for (int i = 0; i < filename.length(); i++) {
            char ch = filename.charAt(i);
            if (ch == '\0' || ch < 0x20 || ch == 0x7F) {
                throw new InvalidFileException("Filename contains illegal control or null byte characters.");
            }
        }
        if (filename.contains("..")
                || filename.contains("/")
                || filename.contains("\\")
                || WINDOWS_DRIVE_PATTERN.matcher(filename).matches()) {
            throw new InvalidFileException("Filename contains disallowed path traversal or separator characters.");
        }
        String trimmed = filename.trim();
        if (trimmed.isEmpty() || ".".equals(trimmed) || trimmed.startsWith(".") && trimmed.indexOf('.', 1) < 0) {
            throw new InvalidFileException("Filename must include a valid base name and extension.");
        }
    }

    /**
     * Extracts and normalizes the lowercase extension from a validated filename.
     */
    public static String extractExtension(String filename) {
        if (!StringUtils.hasText(filename)) {
            throw new InvalidFileException("Filename must not be null or blank.");
        }
        String trimmed = filename.trim();
        int lastDot = trimmed.lastIndexOf('.');
        if (lastDot <= 0 || lastDot == trimmed.length() - 1) {
            throw new UnsupportedFileTypeException("File must have a valid extension. Allowed: "
                    + String.join(", ", ALLOWED_EXTENSIONS.stream().sorted().toList()));
        }
        return trimmed.substring(lastDot + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * Sanitizes a validated filename for safe storage and display while preserving its extension.
     */
    public static String sanitizeFilename(String filename) {
        validateRawFilename(filename);
        String trimmed = filename.trim();
        int lastDot = trimmed.lastIndexOf('.');
        String baseName = lastDot > 0 ? trimmed.substring(0, lastDot) : trimmed;
        String extension = lastDot > 0 ? "." + trimmed.substring(lastDot + 1).toLowerCase(Locale.ROOT) : "";

        String cleanedBase = UNSAFE_FILENAME_CHARS.matcher(baseName).replaceAll("_");
        cleanedBase = MULTI_WHITESPACE.matcher(cleanedBase).replaceAll(" ").trim();
        cleanedBase = MULTI_UNDERSCORE.matcher(cleanedBase).replaceAll("_");
        if (cleanedBase.isEmpty() || cleanedBase.chars().allMatch(c -> c == '_' || c == '.')) {
            cleanedBase = "document";
        }

        int maxBaseLength = Math.max(1, MAX_FILENAME_LENGTH - extension.length());
        if (cleanedBase.length() > maxBaseLength) {
            cleanedBase = cleanedBase.substring(0, maxBaseLength);
        }
        return cleanedBase + extension;
    }

    /**
     * Computes a lowercase hex SHA-256 checksum by streaming the input in fixed-size chunks.
     */
    public static String computeSha256(InputStream inputStream) throws IOException {
        if (inputStream == null) {
            throw new InvalidFileException("Input stream must not be null.");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[STREAM_BUFFER_SIZE];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                digest.update(buffer, 0, bytesRead);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable in the JVM", ex);
        }
    }

    private static void validateDeclaredContentType(String rawContentType, String extension) {
        if (!StringUtils.hasText(rawContentType)) {
            return;
        }
        String normalized = normalizeMimeType(rawContentType);
        Set<String> allowed = ALLOWED_DECLARED_MIME_TYPES.getOrDefault(extension, Set.of());
        if (!allowed.contains(normalized)) {
            throw new UnsupportedFileTypeException(
                    "Declared content type '" + normalized + "' does not match file extension '." + extension + "'."
            );
        }
    }

    private static void validateFileContent(MultipartFile file, String extension) {
        String detectedMime;
        try (InputStream in = new BufferedInputStream(file.getInputStream(), STREAM_BUFFER_SIZE)) {
            // Detect using content/magic bytes only (no filename hint) to prevent extension spoofing.
            detectedMime = normalizeMimeType(TIKA.detect(in));
        } catch (IOException ex) {
            throw new InvalidFileException("Failed to inspect uploaded file content.", ex);
        }

        Set<String> allowedDetected = ALLOWED_DETECTED_MIME_TYPES.getOrDefault(extension, Set.of());
        if (!allowedDetected.contains(detectedMime)) {
            log.warn("Rejected file with mismatched content type: extension={}, detectedMime={}", extension, detectedMime);
            throw new UnsupportedFileTypeException(
                    "File content type '" + detectedMime + "' does not match allowed type for '." + extension + "' files."
            );
        }

        if ("docx".equals(extension) && (ZIP_MIME.equals(detectedMime) || TIKA_OOXML_MIME.equals(detectedMime))) {
            validateDocxArchiveStructure(file);
        }

        if (TEXT_EXTENSIONS.contains(extension)) {
            rejectBinaryNullBytes(file, extension);
        }
    }

    private static void validateDocxArchiveStructure(MultipartFile file) {
        boolean hasContentTypes = false;
        boolean hasWordDocument = false;
        int entryCount = 0;

        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(file.getInputStream(), STREAM_BUFFER_SIZE))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > MAX_ZIP_ENTRIES_TO_INSPECT) {
                    break;
                }
                String name = entry.getName();
                if ("[Content_Types].xml".equals(name)) {
                    hasContentTypes = true;
                } else if ("word/document.xml".equals(name)) {
                    hasWordDocument = true;
                }
                if (hasContentTypes && hasWordDocument) {
                    return;
                }
            }
        } catch (IOException ex) {
            throw new UnsupportedFileTypeException("Uploaded .docx file is not a valid OOXML archive.", ex);
        }

        if (!hasContentTypes || !hasWordDocument) {
            throw new UnsupportedFileTypeException(
                    "Uploaded .docx file is missing required Word document archive entries."
            );
        }
    }

    private static void rejectBinaryNullBytes(MultipartFile file, String extension) {
        try (InputStream in = file.getInputStream()) {
            byte[] sample = new byte[TEXT_INSPECTION_BYTES];
            int read = in.read(sample);
            for (int i = 0; i < read; i++) {
                if (sample[i] == 0) {
                    throw new UnsupportedFileTypeException(
                            "Uploaded '." + extension + "' file contains binary null bytes and is not valid plain text."
                    );
                }
            }
        } catch (IOException ex) {
            throw new InvalidFileException("Failed to inspect uploaded text file content.", ex);
        }
    }

    private static String normalizeMimeType(String mimeType) {
        if (!StringUtils.hasText(mimeType)) {
            return OCTET_STREAM_MIME;
        }
        int semicolon = mimeType.indexOf(';');
        String base = semicolon >= 0 ? mimeType.substring(0, semicolon) : mimeType;
        return base.trim().toLowerCase(Locale.ROOT);
    }
}
