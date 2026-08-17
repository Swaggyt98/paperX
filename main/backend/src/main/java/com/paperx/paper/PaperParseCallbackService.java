package com.paperx.paper;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class PaperParseCallbackService {
    private static final String EMBEDDING_VERSION = "bge-small-zh-v1.5-v1";

    private final PaperRepository paperRepository;
    private final PaperEmbeddingPublisher paperEmbeddingPublisher;
    private final ApplicationEventPublisher eventPublisher;

    public PaperParseCallbackService(
            PaperRepository paperRepository,
            PaperEmbeddingPublisher paperEmbeddingPublisher,
            ApplicationEventPublisher eventPublisher
    ) {
        this.paperRepository = paperRepository;
        this.paperEmbeddingPublisher = paperEmbeddingPublisher;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public void applyResult(Long taskId, PaperParseCallbackRequest request) {
        if ("SUCCEEDED".equals(request.status())) {
            validateSuccess(request);
            boolean firstSuccess = paperRepository.markParseSucceeded(
                    taskId,
                    request.pageCount(),
                    request.paragraphCount(),
                    request.paragraphs()
            );
            if (!firstSuccess) {
                return;
            }
            Long paperId = paperRepository.findPaperIdByTaskId(taskId);
            PaperEmbeddingMessage message = paperRepository.findEmbeddingMessageByTaskId(taskId, EMBEDDING_VERSION);
            paperEmbeddingPublisher.publishAfterCommit(message);
            eventPublisher.publishEvent(new PaperParsedEvent(paperId));
            return;
        }
        paperRepository.markParseFailed(taskId, request.errorCode(), request.errorMessage());
    }

    private static void validateSuccess(PaperParseCallbackRequest request) {
        require(request.pageCount() != null && request.pageCount() >= 1);
        List<PaperParseParagraphRequest> paragraphs = request.paragraphs();
        require(request.paragraphCount() != null && request.paragraphCount() >= 0
                && paragraphs != null && request.paragraphCount() == paragraphs.size());
        Set<List<Integer>> positions = new HashSet<>();
        for (PaperParseParagraphRequest paragraph : paragraphs) {
            require(paragraph != null
                    && paragraph.pageNo() != null
                    && paragraph.pageNo() >= 1
                    && paragraph.pageNo() <= request.pageCount()
                    && paragraph.paragraphIndex() != null
                    && paragraph.paragraphIndex() >= 0
                    && positions.add(List.of(paragraph.pageNo(), paragraph.paragraphIndex())));
            PdfLocationValidator.validate(paragraph.location(), paragraph.pageNo());
        }
    }

    private static void require(boolean condition) {
        if (!condition) {
            throw new IllegalArgumentException("Parse callback is invalid.");
        }
    }
}
