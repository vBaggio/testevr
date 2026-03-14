package com.vinib.orderservice.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record OrderStatusDTO(
        UUID orderId,
        String status,
        LocalDateTime processedAt,
        String errorMessage
) {}
