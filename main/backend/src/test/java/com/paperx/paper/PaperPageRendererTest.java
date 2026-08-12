package com.paperx.paper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PaperPageRendererTest {

    private static byte[] pdfBytes;

    @BeforeAll
    static void loadFixture() throws Exception {
        pdfBytes = SamplePdfFixture.ensureFixture();
    }

    @Mock PaperObjectStorage objectStorage;
    @Mock PaperRepository repository;

    private PaperRepository.FileAccess ownedAccess() {
        return new PaperRepository.FileAccess(
                1L, 3001L, 1L, "sample.pdf", "papers/sample.pdf", "application/pdf", 1024L);
    }

    private PaperResponse parsedPaper(int pageCount) {
        return new PaperResponse(
                1L, 1L, 1L, "sample.pdf", "application/pdf", 1024L,
                "PARSED", pageCount, Instant.now());
    }

    @Test
    void rendersFirstPageAsPng() throws Exception {
        lenient().when(objectStorage.open(anyString())).thenReturn(new ByteArrayInputStream(pdfBytes));
        lenient().when(repository.findFileAccessById(1L)).thenReturn(Optional.of(ownedAccess()));
        lenient().when(repository.findById(1L)).thenReturn(Optional.of(parsedPaper(2)));

        PaperPageRenderer renderer = new PaperPageRenderer(objectStorage, repository);
        byte[] png = renderer.render(1L, 1L, 1, 1200);

        assertThat(png).isNotEmpty();
        assertThat(png[0]).isEqualTo((byte) 0x89);
        assertThat(png[1]).isEqualTo((byte) 0x50);
        assertThat(png[2]).isEqualTo((byte) 0x4E);
        assertThat(png[3]).isEqualTo((byte) 0x47);
    }

    @Test
    void rejectsPageOutOfRange() throws Exception {
        lenient().when(objectStorage.open(anyString())).thenReturn(new ByteArrayInputStream(pdfBytes));
        lenient().when(repository.findFileAccessById(1L)).thenReturn(Optional.of(ownedAccess()));
        lenient().when(repository.findById(1L)).thenReturn(Optional.of(parsedPaper(2)));

        PaperPageRenderer renderer = new PaperPageRenderer(objectStorage, repository);
        assertThatThrownBy(() -> renderer.render(1L, 1L, 99, 1200))
                .isInstanceOf(PaperPageRenderer.PaperPageNotFoundException.class);
    }

    @Test
    void rejectsWidthBelowFloor() {
        PaperPageRenderer renderer = new PaperPageRenderer(objectStorage, repository);
        assertThatThrownBy(() -> renderer.render(1L, 1L, 1, 100))
                .isInstanceOf(PaperPageRenderer.PaperRenderInvalidWidthException.class);
    }

    @Test
    void rejectsWidthAboveCeiling() {
        PaperPageRenderer renderer = new PaperPageRenderer(objectStorage, repository);
        assertThatThrownBy(() -> renderer.render(1L, 1L, 1, 5000))
                .isInstanceOf(PaperPageRenderer.PaperRenderInvalidWidthException.class);
    }

    @Test
    void rejectsPaperOwnedByDifferentUser() {
        PaperRepository.FileAccess other = new PaperRepository.FileAccess(
                1L, 3001L, 999L, "sample.pdf", "papers/sample.pdf", "application/pdf", 1024L);
        lenient().when(repository.findFileAccessById(1L)).thenReturn(Optional.of(other));

        PaperPageRenderer renderer = new PaperPageRenderer(objectStorage, repository);
        assertThatThrownBy(() -> renderer.render(1L, 1L, 1, 1200))
                .isInstanceOf(PaperPageRenderer.PaperNotRenderableException.class);
    }

    @Test
    void rejectsUnparsedPaper() {
        lenient().when(repository.findFileAccessById(1L)).thenReturn(Optional.of(ownedAccess()));
        PaperResponse pending = new PaperResponse(
                1L, 1L, 1L, "sample.pdf", "application/pdf", 1024L,
                "PROCESSING", null, Instant.now());
        lenient().when(repository.findById(1L)).thenReturn(Optional.of(pending));

        PaperPageRenderer renderer = new PaperPageRenderer(objectStorage, repository);
        assertThatThrownBy(() -> renderer.render(1L, 1L, 1, 1200))
                .isInstanceOf(PaperPageRenderer.PaperNotRenderableException.class);
    }
}
