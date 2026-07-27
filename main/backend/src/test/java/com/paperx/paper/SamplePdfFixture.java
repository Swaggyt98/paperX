package com.paperx.paper;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Test-only helper that materialises a deterministic 2-page PDF at
 * {@code src/test/resources/pdfs/sample.pdf} when missing. Tests read this
 * fixture through {@link PaperObjectStorage} mocks so the renderer is exercised
 * against a real PDF byte stream instead of null dependencies.
 */
public final class SamplePdfFixture {
    public static final Path FIXTURE_PATH = Paths.get("src", "test", "resources", "pdfs", "sample.pdf");

    private SamplePdfFixture() {}

    public static byte[] twoPagePdfBytes() throws IOException {
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            document.addPage(new PDPage());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }

    public static byte[] ensureFixture() throws IOException {
        if (Files.exists(FIXTURE_PATH)) {
            return Files.readAllBytes(FIXTURE_PATH);
        }
        Files.createDirectories(FIXTURE_PATH.getParent());
        byte[] bytes = twoPagePdfBytes();
        Files.write(FIXTURE_PATH, bytes);
        return bytes;
    }
}