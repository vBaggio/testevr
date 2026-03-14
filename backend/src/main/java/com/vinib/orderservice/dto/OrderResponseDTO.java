package com.vinib.orderservice.dto;

import java.util.UUID;

public record OrderResponseDTO(
        UUID id,
        String status
) {}
