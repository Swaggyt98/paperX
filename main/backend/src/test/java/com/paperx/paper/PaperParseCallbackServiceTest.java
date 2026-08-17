package com.paperx.paper;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class PaperParseCallbackServiceTest {
    private final PaperRepository repository = mock(PaperRepository.class);
    private final PaperEmbeddingPublisher embeddingPublisher = mock(PaperEmbeddingPublisher.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final PaperParseCallbackService service =
            new PaperParseCallbackService(repository, embeddingPublisher, eventPublisher);

    @Test
    void rejectsInvalidSuccessEnvelopeBeforeRepositoryWrites() {
        List<PaperParseCallbackRequest> invalidRequests = List.of(
                success(null, 1, List.of(paragraph(1, 0, null))),
                success(0, 1, List.of(paragraph(1, 0, null))),
                success(1, null, List.of(paragraph(1, 0, null))),
                success(1, 0, null),
                success(1, 2, List.of(paragraph(1, 0, null))),
                success(1, 1, List.of(paragraph(null, 0, null))),
                success(1, 1, List.of(paragraph(0, 0, null))),
                success(1, 1, List.of(paragraph(2, 0, null))),
                success(1, 1, List.of(paragraph(1, -1, null))),
                success(1, 1, List.of(paragraph(1, 0, location(2)))),
                success(1, 2, List.of(paragraph(1, 0, null), paragraph(1, 0, null)))
        );

        for (PaperParseCallbackRequest request : invalidRequests) {
            assertThatThrownBy(() -> service.applyResult(5001L, request))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        verifyNoInteractions(repository, embeddingPublisher, eventPublisher);
    }

    private static PaperParseCallbackRequest success(
            Integer pageCount,
            Integer paragraphCount,
            List<PaperParseParagraphRequest> paragraphs
    ) {
        return new PaperParseCallbackRequest("SUCCEEDED", pageCount, paragraphCount, paragraphs, null, null);
    }

    private static PaperParseParagraphRequest paragraph(
            Integer pageNo,
            Integer paragraphIndex,
            PdfLocation location
    ) {
        return new PaperParseParagraphRequest(pageNo, paragraphIndex, "text", location);
    }

    private static PdfLocation location(int pageNo) {
        return new PdfLocation(pageNo, List.of(0.0, 0.0, 612.0, 792.0), 612.0, 792.0, 0,
                List.of(List.of(72.0, 700.0, 240.0, 714.0)));
    }
}
