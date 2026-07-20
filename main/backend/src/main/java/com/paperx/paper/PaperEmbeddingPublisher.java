package com.paperx.paper;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class PaperEmbeddingPublisher {
    private static final Logger logger = LoggerFactory.getLogger(PaperEmbeddingPublisher.class);
    static final String EXCHANGE = "paperx.paper.embedding";
    static final String ROUTING_KEY = "paper.embedding.requested";

    private final RabbitTemplate rabbitTemplate;
    private final PaperRepository paperRepository;

    public PaperEmbeddingPublisher(RabbitTemplate rabbitTemplate, PaperRepository paperRepository) {
        this.rabbitTemplate = rabbitTemplate;
        this.paperRepository = paperRepository;
    }

    public void publishAfterCommit(PaperEmbeddingMessage message) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("Embedding messages must be scheduled inside a transaction.");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    rabbitTemplate.convertAndSend(EXCHANGE, ROUTING_KEY, message);
                } catch (RuntimeException exception) {
                    logger.error(
                            "embedding message publish failed paper_id={} knowledge_base_id={}",
                            message.paperId(),
                            message.knowledgeBaseId(),
                            exception
                    );
                    try {
                        paperRepository.markEmbeddingPublishFailed(message.paperId());
                    } catch (RuntimeException statusException) {
                        logger.error(
                                "embedding publish failure status update failed paper_id={}",
                                message.paperId(),
                                statusException
                        );
                    }
                }
            }
        });
    }
}
