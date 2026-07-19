package com.paperx.paper;

import org.springframework.stereotype.Service;

@Service
public class PaperParseCallbackService {
    private final PaperRepository paperRepository;

    public PaperParseCallbackService(PaperRepository paperRepository) {
        this.paperRepository = paperRepository;
    }

    public void applyResult(Long taskId, PaperParseCallbackRequest request) {
        if ("SUCCEEDED".equals(request.status())) {
            paperRepository.markParseSucceeded(taskId, request.pageCount(), request.paragraphCount());
            return;
        }
        paperRepository.markParseFailed(taskId, request.errorCode(), request.errorMessage());
    }
}
