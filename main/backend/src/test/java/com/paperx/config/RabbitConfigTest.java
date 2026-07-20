package com.paperx.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;

class RabbitConfigTest {
    private final RabbitConfig rabbitConfig = new RabbitConfig();

    @Test
    void declaresDurableParseQueueAndBinding() {
        TopicExchange exchange = rabbitConfig.paperParseExchange();
        Queue queue = rabbitConfig.paperParseQueue();
        Binding binding = rabbitConfig.paperParseBinding(queue, exchange);

        assertThat(queue.getName()).isEqualTo("paperx.ai.parse");
        assertThat(queue.isDurable()).isTrue();
        assertThat(binding.getExchange()).isEqualTo("paperx.paper.parse");
        assertThat(binding.getRoutingKey()).isEqualTo("paper.parse.requested");
    }

    @Test
    void declaresDurableEmbeddingQueueAndBinding() {
        TopicExchange exchange = rabbitConfig.paperEmbeddingExchange();
        Queue queue = rabbitConfig.paperEmbeddingQueue();
        Binding binding = rabbitConfig.paperEmbeddingBinding(queue, exchange);

        assertThat(queue.getName()).isEqualTo("paperx.ai.embedding");
        assertThat(queue.isDurable()).isTrue();
        assertThat(queue.getArguments()).containsEntry("x-single-active-consumer", true);
        assertThat(binding.getExchange()).isEqualTo("paperx.paper.embedding");
        assertThat(binding.getRoutingKey()).isEqualTo("paper.embedding.requested");
    }
}
