package com.paperx.qa;

import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class QaController {
    private final QaSessionService sessionService;

    public QaController(QaSessionService sessionService) {
        this.sessionService = sessionService;
    }

    @PostMapping("/knowledge-bases/{kbId}/qa/sessions")
    Map<String, Long> createSession(
            @PathVariable Long kbId,
            @Valid @RequestBody CreateQaSessionRequest request,
            Authentication authentication
    ) {
        return Map.of("sessionId", sessionService.create(authentication.getName(), kbId, request));
    }

    @GetMapping("/knowledge-bases/{kbId}/qa/sessions")
    QaSessionListResponse listSessions(@PathVariable Long kbId, Authentication authentication) {
        return sessionService.list(authentication.getName(), kbId);
    }

    @GetMapping("/qa/sessions/{sessionId}")
    QaSessionDetailResponse getSession(@PathVariable Long sessionId, Authentication authentication) {
        return sessionService.get(authentication.getName(), sessionId);
    }
}
