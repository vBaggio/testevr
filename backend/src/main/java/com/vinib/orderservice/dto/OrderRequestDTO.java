package com.vinib.orderservice.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record OrderRequestDTO(
        @NotBlank(message = "O produto não pode ser vazio")
        String product,

        @Min(value = 1, message = "A quantidade deve ser maior que zero")
        int quantity
) {}
