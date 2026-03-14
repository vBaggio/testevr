package com.vinib.orderservice.service;

import com.vinib.orderservice.config.RabbitMQProperties;
import com.vinib.orderservice.dto.OrderRequestDTO;
import com.vinib.orderservice.dto.OrderStatusDTO;
import com.vinib.orderservice.exception.ProcessingException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderConsumerService {

    private final OrderService orderService;
    private final RabbitTemplate rabbitTemplate;
    private final RabbitMQProperties props;

    @RabbitListener(queues = "${app.rabbitmq.queue.entrada}")
    public void processOrder(Message<OrderRequestDTO> message) {
        OrderRequestDTO payload = message.getPayload();
        UUID orderId = UUID.fromString((String) message.getHeaders().get("orderId"));

        log.info("Iniciando processamento do pedido: id={}, produto={}", orderId, payload.product());

        try {
            // Simula tempo de processamento entre 1 e 10 segundos
            int tempoProcessamento = 1000 + (int) (Math.random() * 9000);
            Thread.sleep(tempoProcessamento);

            if (Math.random() < 0.2) {
                throw new ProcessingException("Falha simulada no processamento do pedido " + orderId);
            }

            // SUCESSO: publica status e atualiza Map
            OrderStatusDTO statusSucesso = new OrderStatusDTO(orderId, "SUCESSO", LocalDateTime.now(), null);
            rabbitTemplate.convertAndSend(props.exchange(), props.routingKey().sucesso(), statusSucesso);
            orderService.updateOrderStatus(orderId, "SUCESSO", null);

            log.info("Pedido processado com sucesso: id={}", orderId);

        } catch (ProcessingException ex) {
            log.error("Falha no processamento do pedido: id={}, motivo={}", orderId, ex.getMessage());

            // ORDEM CRÍTICA: publicar e atualizar ANTES do throw — código após throw não executa
            OrderStatusDTO statusFalha = new OrderStatusDTO(orderId, "FALHA", LocalDateTime.now(), ex.getMessage());
            rabbitTemplate.convertAndSend(props.exchange(), props.routingKey().falha(), statusFalha);
            orderService.updateOrderStatus(orderId, "FALHA", ex.getMessage());

            // Rejeita a mensagem → RabbitMQ encaminha para DLQ automaticamente
            throw new AmqpRejectAndDontRequeueException("Pedido rejeitado para DLQ: " + orderId, ex);

        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AmqpRejectAndDontRequeueException("Thread interrompida durante processamento", ex);
        }
    }
}
