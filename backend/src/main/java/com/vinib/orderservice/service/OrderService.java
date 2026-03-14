package com.vinib.orderservice.service;

import com.vinib.orderservice.config.RabbitMQProperties;
import com.vinib.orderservice.dto.OrderRequestDTO;
import com.vinib.orderservice.dto.OrderResponseDTO;
import com.vinib.orderservice.dto.OrderStatusDTO;
import com.vinib.orderservice.exception.OrderNotFoundException;
import com.vinib.orderservice.model.Order;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final RabbitTemplate rabbitTemplate;
    private final RabbitMQProperties props;

    // Armazenamento em memória — sem banco de dados conforme enunciado
    private final ConcurrentHashMap<UUID, Order> orderStore = new ConcurrentHashMap<>();

    public OrderResponseDTO createOrder(OrderRequestDTO dto) {
        UUID id = UUID.randomUUID();
        Order order = new Order(id, dto.product(), dto.quantity(), LocalDateTime.now(), "RECEBIDO");
        orderStore.put(id, order);

        rabbitTemplate.convertAndSend(props.exchange(), props.routingKey().novo(), dto, message -> {
            message.getMessageProperties().setHeader("orderId", id.toString());
            return message;
        });

        log.info("Pedido criado e publicado na fila: id={}, produto={}", id, dto.product());
        return new OrderResponseDTO(id, order.getStatus());
    }

    public OrderStatusDTO getOrderStatus(UUID id) {
        Order order = orderStore.get(id);
        if (order == null) {
            throw new OrderNotFoundException(id);
        }
        return new OrderStatusDTO(order.getId(), order.getStatus(), order.getCreatedAt(), null);
    }

    public void updateOrderStatus(UUID id, String status, String errorMessage) {
        Order order = orderStore.get(id);
        if (order != null) {
            order.setStatus(status);
            log.info("Status do pedido {} atualizado para: {}", id, status);
        }
    }
}
