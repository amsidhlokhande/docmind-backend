package com.amsidh.mvc.util;

import com.amsidh.mvc.exception.DocMindException;
import com.amsidh.mvc.exception.ErrorCode;
import com.amsidh.mvc.exception.InvalidFileException;
import com.amsidh.mvc.exception.UnsupportedFileTypeException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileValidationUtilTest {

    @Test
    @DisplayName("Accepts valid PDF with %PDF- magic bytes")
    void acceptsValidPdf() {
        byte[] pdfBytes = ("%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF\n")
                .getBytes(StandardCharsets.US_ASCII);
        MockMultipartFile file = new MockMultipartFile(
                "file", "report.pdf", "application/pdf", pdfBytes);

        FileValidationUtil.ValidatedFile result = FileValidationUtil.validateFile(file);

        assertEquals("pdf", result.fileExtension());
        assertEquals("application/pdf", result.contentType());
        assertEquals("report.pdf", result.sanitizedFilename());
        assertEquals(pdfBytes.length, result.fileSize());
        assertEquals(64, result.checksumSha256().length());
    }

    @Test
    @DisplayName("Accepts valid TXT file")
    void acceptsValidTxt() {
        byte[] txtBytes = "Hello DocMind RAG knowledge base.\nLine two.".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile(
                "file", "notes.txt", "text/plain", txtBytes);

        FileValidationUtil.ValidatedFile result = FileValidationUtil.validateFile(file);

        assertEquals("txt", result.fileExtension());
        assertEquals("text/plain", result.contentType());
        assertEquals("notes.txt", result.sanitizedFilename());
    }

    @Test
    @DisplayName("Accepts valid MD file")
    void acceptsValidMarkdown() {
        byte[] mdBytes = "# Architecture\n\n- Spring Boot 4\n- pgvector\n".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile(
                "file", "README.md", "text/markdown", mdBytes);

        FileValidationUtil.ValidatedFile result = FileValidationUtil.validateFile(file);

        assertEquals("md", result.fileExtension());
        assertEquals("text/markdown", result.contentType());
    }

    @Test
    @DisplayName("Accepts valid CSV file")
    void acceptsValidCsv() {
        byte[] csvBytes = "id,name,role\n1,Alice,Engineer\n2,Bob,Architect\n".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile(
                "file", "team.csv", "text/csv", csvBytes);

        FileValidationUtil.ValidatedFile result = FileValidationUtil.validateFile(file);

        assertEquals("csv", result.fileExtension());
        assertEquals("text/csv", result.contentType());
    }

    @Test
    @DisplayName("Accepts valid DOCX ZIP/OOXML archive")
    void acceptsValidDocx() throws IOException {
        byte[] docxBytes = createMinimalZip(true);
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "proposal.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                docxBytes);

        FileValidationUtil.ValidatedFile result = FileValidationUtil.validateFile(file);

        assertEquals("docx", result.fileExtension());
        assertEquals("application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                result.contentType());
        assertNotNull(result.checksumSha256());
    }

    @Test
    @DisplayName("Rejects empty file and null file")
    void rejectsEmptyAndNullFiles() {
        MockMultipartFile empty = new MockMultipartFile(
                "file", "empty.pdf", "application/pdf", new byte[0]);

        assertThrows(InvalidFileException.class, () -> FileValidationUtil.validateFile(empty));
        assertThrows(InvalidFileException.class, () -> FileValidationUtil.validateFile(null));
    }

    @Test
    @DisplayName("Rejects unsupported extensions (.exe, .sh, no extension)")
    void rejectsUnsupportedExtensions() {
        MockMultipartFile exe = new MockMultipartFile(
                "file", "malware.exe", "application/octet-stream", "MZfake".getBytes(StandardCharsets.UTF_8));
        MockMultipartFile sh = new MockMultipartFile(
                "file", "script.sh", "text/plain", "#!/bin/sh\necho hi".getBytes(StandardCharsets.UTF_8));
        MockMultipartFile noExt = new MockMultipartFile(
                "file", "README", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));

        assertThrows(UnsupportedFileTypeException.class, () -> FileValidationUtil.validateFile(exe));
        assertThrows(UnsupportedFileTypeException.class, () -> FileValidationUtil.validateFile(sh));
        assertThrows(UnsupportedFileTypeException.class, () -> FileValidationUtil.validateFile(noExt));
    }

    @Test
    @DisplayName("Rejects path traversal and separator filenames")
    void rejectsPathTraversalFilenames() {
        byte[] pdfBytes = "%PDF-1.4\ncontent\n".getBytes(StandardCharsets.US_ASCII);
        List<String> maliciousNames = List.of(
                "../evil.pdf",
                "..\\evil.pdf",
                "subdir/evil.pdf",
                "C:\\temp\\evil.pdf",
                "/etc/passwd.pdf"
        );

        for (String name : maliciousNames) {
            MockMultipartFile file = new MockMultipartFile("file", name, "application/pdf", pdfBytes);
            assertThrows(InvalidFileException.class,
                    () -> FileValidationUtil.validateFile(file),
                    "Expected rejection for filename: " + name);
        }
    }

    @Test
    @DisplayName("Rejects filename containing null byte")
    void rejectsNullByteFilename() {
        byte[] pdfBytes = "%PDF-1.4\ncontent\n".getBytes(StandardCharsets.US_ASCII);
        MockMultipartFile file = new MockMultipartFile(
                "file", "safe\0.pdf", "application/pdf", pdfBytes);

        assertThrows(InvalidFileException.class, () -> FileValidationUtil.validateFile(file));
    }

    @Test
    @DisplayName("Rejects spoofed extension when plain script bytes are renamed to .pdf")
    void rejectsSpoofedPdfExtension() {
        byte[] scriptBytes = "#!/bin/bash\nrm -rf /\n".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile spoofed = new MockMultipartFile(
                "file", "totally-safe.pdf", "application/pdf", scriptBytes);

        assertThrows(UnsupportedFileTypeException.class, () -> FileValidationUtil.validateFile(spoofed));
    }

    @Test
    @DisplayName("Rejects text file containing binary null bytes")
    void rejectsBinaryNullBytesInTextFile() {
        byte[] binaryContent = new byte[]{'h', 'e', 'l', 'l', 'o', 0, 'w', 'o', 'r', 'l', 'd'};
        MockMultipartFile file = new MockMultipartFile(
                "file", "fake.txt", "text/plain", binaryContent);

        assertThrows(UnsupportedFileTypeException.class, () -> FileValidationUtil.validateFile(file));
    }

    @Test
    @DisplayName("Rejects ZIP missing required DOCX OOXML entries")
    void rejectsInvalidDocxArchive() throws IOException {
        byte[] zipBytes = createMinimalZip(false);
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "fake.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                zipBytes);

        assertThrows(UnsupportedFileTypeException.class, () -> FileValidationUtil.validateFile(file));
    }

    @Test
    @DisplayName("Rejects batch exceeding MAX_BATCH_FILES or empty batch")
    void validatesBatchLimits() {
        assertThrows(InvalidFileException.class, () -> FileValidationUtil.validateBatch(List.of()));

        List<MultipartFile> tooMany = new ArrayList<>();
        for (int i = 0; i < FileValidationUtil.MAX_BATCH_FILES + 1; i++) {
            tooMany.add(new MockMultipartFile("files", "f" + i + ".txt", "text/plain",
                    "data".getBytes(StandardCharsets.UTF_8)));
        }
        assertThrows(InvalidFileException.class, () -> FileValidationUtil.validateBatch(tooMany));
    }

    @Test
    @DisplayName("Rejects file exceeding MAX_FILE_SIZE_BYTES")
    void rejectsOversizedFile() {
        MultipartFile oversized = new MockMultipartFile(
                "file", "huge.pdf", "application/pdf", new byte[]{1}) {
            @Override
            public long getSize() {
                return FileValidationUtil.MAX_FILE_SIZE_BYTES + 1;
            }
        };

        DocMindException ex = assertThrows(DocMindException.class,
                () -> FileValidationUtil.validateFile(oversized));
        assertEquals(ErrorCode.FILE_SIZE_EXCEEDED, ex.getErrorCode());
    }

    @Test
    @DisplayName("SHA-256 checksum is deterministic and differs for modified content")
    void sha256ChecksumDeterminismAndMismatch() throws IOException {
        byte[] contentA = "DocMind deterministic checksum payload".getBytes(StandardCharsets.UTF_8);
        byte[] contentB = "DocMind deterministic checksum payload!".getBytes(StandardCharsets.UTF_8);

        String hashA1 = FileValidationUtil.computeSha256(new ByteArrayInputStream(contentA));
        String hashA2 = FileValidationUtil.computeSha256(new ByteArrayInputStream(contentA));
        String hashB = FileValidationUtil.computeSha256(new ByteArrayInputStream(contentB));

        assertEquals(hashA1, hashA2);
        assertNotEquals(hashA1, hashB);
        assertEquals(64, hashA1.length());
        assertTrue(hashA1.matches("^[0-9a-f]{64}$"));
    }

    private byte[] createMinimalZip(boolean includeDocxEntries) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            if (includeDocxEntries) {
                zos.putNextEntry(new ZipEntry("[Content_Types].xml"));
                zos.write("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"/>"
                        .getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();

                zos.putNextEntry(new ZipEntry("word/document.xml"));
                zos.write("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"/>"
                        .getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            } else {
                zos.putNextEntry(new ZipEntry("random.txt"));
                zos.write("not a docx".getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return baos.toByteArray();
    }
}
