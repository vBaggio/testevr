package com.vinib.orderservice.dto;

public record ErrorResponseDTO(
        int status,
        String message
) {}
