package com.vinib.orderservice.config;

import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@RequiredArgsConstructor
public class RabbitMQConfig {

    private final RabbitMQProperties props;

    @Bean
    public MessageConverter messageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(messageConverter());
        return template;
    }

    @Bean
    public DirectExchange pedidosExchange() {
        return new DirectExchange(props.exchange());
    }

    @Bean
    public Queue queueEntrada() {
        return QueueBuilder.durable(props.queue().entrada())
                .withArgument("x-dead-letter-exchange", props.exchange())
                .withArgument("x-dead-letter-routing-key", props.routingKey().dlq())
                .build();
    }

    @Bean
    public Queue queueDlq() {
        return QueueBuilder.durable(props.queue().dlq()).build();
    }

    @Bean
    public Queue queueSucesso() {
        return QueueBuilder.durable(props.queue().sucesso()).build();
    }

    @Bean
    public Queue queueFalha() {
        return QueueBuilder.durable(props.queue().falha()).build();
    }

    @Bean
    public Binding bindingEntrada() {
        return BindingBuilder.bind(queueEntrada()).to(pedidosExchange()).with(props.routingKey().novo());
    }

    @Bean
    public Binding bindingDlq() {
        return BindingBuilder.bind(queueDlq()).to(pedidosExchange()).with(props.routingKey().dlq());
    }

    @Bean
    public Binding bindingSucesso() {
        return BindingBuilder.bind(queueSucesso()).to(pedidosExchange()).with(props.routingKey().sucesso());
    }

    @Bean
    public Binding bindingFalha() {
        return BindingBuilder.bind(queueFalha()).to(pedidosExchange()).with(props.routingKey().falha());
    }
}
