package com.paperx.paper;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaperParseCallbackService {
    private final PaperRepository paperRepository;

    public PaperParseCallbackService(PaperRepository paperRepository) {
        this.paperRepository = paperRepository;
    }

    @Transactional
    public void applyResult(Long taskId, PaperParseCallbackRequest request) {
        if ("SUCCEEDED".equals(request.status())) {
            paperRepository.markParseSucceeded(
                    taskId,
                    request.pageCount(),
                    request.paragraphCount(),
                    request.paragraphs()
            );
            return;
        }
        paperRepository.markParseFailed(taskId, request.errorCode(), request.errorMessage());
    }
}
