package com.vinib.orderservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Centraliza todas as propriedades RabbitMQ em um único ponto tipado.
 * Evita @Value espalhado por Services e Config — binding automático via Spring Boot.
 */
@ConfigurationProperties(prefix = "app.rabbitmq")
public record RabbitMQProperties(
        String exchange,
        QueueProperties queue,
        RoutingKeyProperties routingKey
) {
    public record QueueProperties(
            String entrada,
            String dlq,
            String sucesso,
            String falha
    ) {}

    public record RoutingKeyProperties(
            String novo,
            String dlq,
            String sucesso,
            String falha
    ) {}
}
