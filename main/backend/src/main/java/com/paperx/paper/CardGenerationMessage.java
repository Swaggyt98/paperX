package com.paperx.paper;

/**
 * Body of the {@code paperx.card.generate} RabbitMQ message published
 * after a paper transitions to PARSED. The AI consumer reads the
 * parsed paragraphs from the Backend, calls the LLM, and posts the
 * resulting card back via the internal callback endpoint.
 */
public record CardGenerationMessage(Long paperId, Long knowledgeBaseId) {
}
