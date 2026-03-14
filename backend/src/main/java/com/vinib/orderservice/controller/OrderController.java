package com.vinib.orderservice.controller;

import com.vinib.orderservice.dto.OrderRequestDTO;
import com.vinib.orderservice.dto.OrderResponseDTO;
import com.vinib.orderservice.dto.OrderStatusDTO;
import com.vinib.orderservice.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/pedidos")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @PostMapping
    public ResponseEntity<OrderResponseDTO> createOrder(@Valid @RequestBody OrderRequestDTO request) {
        OrderResponseDTO response = orderService.createOrder(request);
        return ResponseEntity.accepted().body(response);
    }

    @GetMapping("/status/{id}")
    public ResponseEntity<OrderStatusDTO> getOrderStatus(@PathVariable("id") UUID id) {
        OrderStatusDTO status = orderService.getOrderStatus(id);
        return ResponseEntity.ok(status);
    }
}
