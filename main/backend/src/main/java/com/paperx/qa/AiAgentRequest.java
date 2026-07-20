package com.paperx.qa;

public record AiAgentRequest(
        Long sessionId,
        Long knowledgeBaseId,
        String question,
        QaAnswerMode answerMode
) {
}
