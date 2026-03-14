package com.vinib.orderclient.model;

import java.time.LocalDateTime;
import java.util.UUID;

public record OrderStatus(UUID orderId, String status, LocalDateTime processedAt, String errorMessage) {}
