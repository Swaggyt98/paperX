package com.paperx.paper;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaperParseCallbackService {
    private static final String EMBEDDING_VERSION = "bge-small-zh-v1.5-v1";

    private final PaperRepository paperRepository;
    private final PaperEmbeddingPublisher paperEmbeddingPublisher;

    public PaperParseCallbackService(
            PaperRepository paperRepository,
            PaperEmbeddingPublisher paperEmbeddingPublisher
    ) {
        this.paperRepository = paperRepository;
        this.paperEmbeddingPublisher = paperEmbeddingPublisher;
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
            PaperEmbeddingMessage message = paperRepository.findEmbeddingMessageByTaskId(taskId, EMBEDDING_VERSION);
            paperEmbeddingPublisher.publishAfterCommit(message);
            return;
        }
        paperRepository.markParseFailed(taskId, request.errorCode(), request.errorMessage());
    }
}
