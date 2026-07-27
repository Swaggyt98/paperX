package com.paperx.deletion;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class DeletionPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final String deleteExchange;

    public DeletionPublisher(RabbitTemplate rabbitTemplate,
                             @Value("${paperx.rabbit.delete-exchange:paperx.paper.delete}") String deleteExchange) {
        this.rabbitTemplate = rabbitTemplate;
        this.deleteExchange = deleteExchange;
    }

    public void publishPaperDelete(Long paperId, Long jobId) {
        rabbitTemplate.convertAndSend(deleteExchange, "paper.delete.requested",
                new PaperDeleteTaskMessage(paperId, jobId));
    }
}
