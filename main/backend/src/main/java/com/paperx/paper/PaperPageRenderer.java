package com.paperx.paper;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class PaperPageRenderer {

    private static final int MIN_WIDTH_PX = 400;
    private static final int MAX_WIDTH_PX = 2400;
    private static final int DEFAULT_WIDTH_PX = 1200;
    private static final int MAX_CACHE_ENTRIES = 64;

    private final PaperObjectStorage objectStorage;
    private final PaperRepository repository;
    private final Map<CacheKey, byte[]> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(MAX_CACHE_ENTRIES, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<CacheKey, byte[]> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            });

    @Autowired
    public PaperPageRenderer(PaperObjectStorage objectStorage, PaperRepository repository) {
        this.objectStorage = objectStorage;
        this.repository = repository;
    }

    public byte[] render(Long paperId, Long userId, int pageNo, int widthPx) {
        if (widthPx < MIN_WIDTH_PX || widthPx > MAX_WIDTH_PX) {
            throw new PaperRenderInvalidWidthException(widthPx);
        }
        PaperRepository.FileAccess access = repository.findFileAccessById(paperId)
                .orElseThrow(PaperNotRenderableException::new);
        if (!access.ownerId().equals(userId)) {
            throw new PaperNotRenderableException();
        }
        PaperResponse paper = repository.findById(paperId)
                .orElseThrow(PaperNotRenderableException::new);
        if (!"PARSED".equals(paper.status())) {
            throw new PaperNotRenderableException();
        }
        int totalPages = paper.pageCount() == null ? 0 : paper.pageCount();
        if (pageNo < 1 || pageNo > totalPages) {
            throw new PaperPageNotFoundException(pageNo, totalPages);
        }

        CacheKey key = new CacheKey(paperId, pageNo, widthPx);
        byte[] cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        byte[] png = renderFromObject(access.objectKey(), pageNo, widthPx);
        cache.put(key, png);
        return png;
    }

    private byte[] renderFromObject(String objectKey, int pageNo, int widthPx) {
        try (InputStream stream = objectStorage.open(objectKey)) {
            byte[] pdfBytes = stream.readAllBytes();
            try (PDDocument document = Loader.loadPDF(pdfBytes)) {
                int total = document.getNumberOfPages();
                if (pageNo < 1 || pageNo > total) {
                    throw new PaperPageNotFoundException(pageNo, total);
                }
                float scale = Math.max(1f, widthPx / document.getPage(0).getMediaBox().getWidth());
                PDFRenderer renderer = new PDFRenderer(document);
                BufferedImage image = renderer.renderImage(pageNo - 1, scale);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                ImageIO.write(image, "png", out);
                return out.toByteArray();
            }
        } catch (IOException ex) {
            throw new PaperRenderFailedException(ex);
        }
    }

    public static int defaultWidth() {
        return DEFAULT_WIDTH_PX;
    }

    private record CacheKey(Long paperId, int pageNo, int widthPx) {}

    public static final class PaperNotRenderableException extends RuntimeException {
        public PaperNotRenderableException() { super("paper not renderable"); }
        public PaperNotRenderableException(String message) { super(message); }
    }

    public static final class PaperPageNotFoundException extends RuntimeException {
        public PaperPageNotFoundException(int pageNo, int total) {
            super("page " + pageNo + " out of range (1.." + total + ")");
        }
    }

    public static final class PaperRenderFailedException extends RuntimeException {
        public PaperRenderFailedException(Throwable cause) { super(cause); }
    }

    public static final class PaperRenderInvalidWidthException extends RuntimeException {
        public PaperRenderInvalidWidthException(int widthPx) {
            super("width must be within [" + MIN_WIDTH_PX + ", " + MAX_WIDTH_PX + "] but was " + widthPx);
        }
    }
}