package com.vinib.orderservice.service;

import com.vinib.orderservice.config.RabbitMQProperties;
import com.vinib.orderservice.dto.OrderRequestDTO;
import com.vinib.orderservice.dto.OrderResponseDTO;
import com.vinib.orderservice.dto.OrderStatusDTO;
import com.vinib.orderservice.exception.OrderNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private RabbitMQProperties props;

    @Mock
    private RabbitMQProperties.RoutingKeyProperties routingKeyProps;

    @InjectMocks
    private OrderService orderService;

    @Test
    @DisplayName("Deve publicar mensagem no exchange correto com a routing key correta")
    void createOrder_devePublicarNaFilaCorreta() {
        // Arrange
        when(props.exchange()).thenReturn("pedidos.exchange");
        when(props.routingKey()).thenReturn(routingKeyProps);
        when(routingKeyProps.novo()).thenReturn("pedido.novo");
        OrderRequestDTO request = new OrderRequestDTO("Produto Teste", 3);

        // Act
        orderService.createOrder(request);

        // Assert
        verify(rabbitTemplate).convertAndSend(
                eq("pedidos.exchange"),
                eq("pedido.novo"),
                eq(request),
                any(MessagePostProcessor.class)
        );
    }

    @Test
    @DisplayName("Deve retornar status RECEBIDO imediatamente após criar o pedido")
    void createOrder_deveRetornarStatusRecebido() {
        // Arrange
        when(props.exchange()).thenReturn("pedidos.exchange");
        when(props.routingKey()).thenReturn(routingKeyProps);
        when(routingKeyProps.novo()).thenReturn("pedido.novo");
        OrderRequestDTO request = new OrderRequestDTO("Notebook", 1);

        // Act
        OrderResponseDTO response = orderService.createOrder(request);

        // Assert
        assertThat(response.id()).isNotNull();
        assertThat(response.status()).isEqualTo("RECEBIDO");
    }

    @Test
    @DisplayName("Deve gerar UUID único para cada pedido criado")
    void createOrder_deveGerarUuidUnico() {
        // Arrange
        when(props.exchange()).thenReturn("pedidos.exchange");
        when(props.routingKey()).thenReturn(routingKeyProps);
        when(routingKeyProps.novo()).thenReturn("pedido.novo");
        OrderRequestDTO request = new OrderRequestDTO("Mouse", 2);

        // Act
        OrderResponseDTO response1 = orderService.createOrder(request);
        OrderResponseDTO response2 = orderService.createOrder(request);

        // Assert
        assertThat(response1.id()).isNotEqualTo(response2.id());
    }

    @Test
    @DisplayName("Deve retornar status do pedido existente")
    void getOrderStatus_deveRetornarStatusDoPedido() {
        // Arrange
        when(props.exchange()).thenReturn("pedidos.exchange");
        when(props.routingKey()).thenReturn(routingKeyProps);
        when(routingKeyProps.novo()).thenReturn("pedido.novo");
        OrderResponseDTO created = orderService.createOrder(new OrderRequestDTO("Teclado", 1));

        // Act
        OrderStatusDTO status = orderService.getOrderStatus(created.id());

        // Assert
        assertThat(status.orderId()).isEqualTo(created.id());
        assertThat(status.status()).isEqualTo("RECEBIDO");
    }

    @Test
    @DisplayName("Deve lançar OrderNotFoundException para id inexistente")
    void getOrderStatus_deveLancarExcecaoParaIdInexistente() {
        // Arrange
        UUID idInexistente = UUID.randomUUID();

        // Act & Assert
        assertThatThrownBy(() -> orderService.getOrderStatus(idInexistente))
                .isInstanceOf(OrderNotFoundException.class)
                .hasMessageContaining(idInexistente.toString());
    }

    @Test
    @DisplayName("Deve atualizar status do pedido no Map")
    void updateOrderStatus_deveAtualizarStatus() {
        // Arrange
        when(props.exchange()).thenReturn("pedidos.exchange");
        when(props.routingKey()).thenReturn(routingKeyProps);
        when(routingKeyProps.novo()).thenReturn("pedido.novo");
        OrderResponseDTO created = orderService.createOrder(new OrderRequestDTO("Monitor", 1));

        // Act
        orderService.updateOrderStatus(created.id(), "SUCESSO", null);

        // Assert
        assertThat(orderService.getOrderStatus(created.id()).status()).isEqualTo("SUCESSO");
    }
}
