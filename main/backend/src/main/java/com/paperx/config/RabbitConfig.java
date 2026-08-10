package com.paperx.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {
    @Bean
    TopicExchange paperParseExchange() {
        return new TopicExchange("paperx.paper.parse", true, false);
    }

    @Bean
    Queue paperParseQueue() {
        return new Queue("paperx.ai.parse", true);
    }

    @Bean
    Binding paperParseBinding(Queue paperParseQueue, TopicExchange paperParseExchange) {
        return BindingBuilder.bind(paperParseQueue)
                .to(paperParseExchange)
                .with("paper.parse.requested");
    }

    @Bean
    TopicExchange paperEmbeddingExchange() {
        return new TopicExchange("paperx.paper.embedding", true, false);
    }

    @Bean
    Queue paperEmbeddingQueue() {
        return QueueBuilder.durable("paperx.ai.embedding")
                .withArgument("x-single-active-consumer", true)
                .build();
    }

    @Bean
    Binding paperEmbeddingBinding(Queue paperEmbeddingQueue, TopicExchange paperEmbeddingExchange) {
        return BindingBuilder.bind(paperEmbeddingQueue)
                .to(paperEmbeddingExchange)
                .with("paper.embedding.requested");
    }



    @Bean
    TopicExchange paperDeleteExchange() {
        return new TopicExchange("paperx.paper.delete", true, false);
    }

    @Bean
    Queue paperDeleteQueue() {
        return new Queue("paperx.ai.delete", true);
    }

    @Bean
    Binding paperDeleteBinding(Queue paperDeleteQueue, TopicExchange paperDeleteExchange) {
        return BindingBuilder.bind(paperDeleteQueue)
                .to(paperDeleteExchange)
                .with("paper.delete.requested");
    }

    @Bean
    TopicExchange paperCardExchange() {
        return new TopicExchange("paperx.paper.card", true, false);
    }

    @Bean
    Queue paperCardQueue() {
        return QueueBuilder.durable("paperx.ai.card")
                .withArgument("x-single-active-consumer", true)
                .build();
    }

    @Bean
    Binding paperCardBinding(Queue paperCardQueue, TopicExchange paperCardExchange) {
        return BindingBuilder.bind(paperCardQueue)
                .to(paperCardExchange)
                .with("card.generate.requested");
    }

    @Bean
    MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }

    @Bean
    SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            ConnectionFactory connectionFactory,
            MessageConverter messageConverter
    ) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connectionFactory);
        factory.setMessageConverter(messageConverter);
        return factory;
    }
}
