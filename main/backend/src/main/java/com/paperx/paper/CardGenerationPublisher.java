package com.paperx.paper;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Publishes {@link CardGenerationMessage} to the {@code paperx.paper.card}
 * exchange so the AI service can extract a structured reading card for
 * the paper that just finished parsing.
 */
@Component
public class CardGenerationPublisher {
    private final RabbitTemplate rabbitTemplate;
    private final String exchange;
    private final String routingKey;

    public CardGenerationPublisher(
            RabbitTemplate rabbitTemplate,
            @Value("${paperx.rabbit.card-exchange:paperx.paper.card}") String exchange,
            @Value("${paperx.rabbit.card-routing-key:card.generate.requested}") String routingKey
    ) {
        this.rabbitTemplate = rabbitTemplate;
        this.exchange = exchange;
        this.routingKey = routingKey;
    }

    public void publishCardGeneration(Long paperId, Long knowledgeBaseId) {
        rabbitTemplate.convertAndSend(
                exchange,
                routingKey,
                new CardGenerationMessage(paperId, knowledgeBaseId)
        );
    }
}
