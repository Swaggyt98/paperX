package com.paperx.paper;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
}
