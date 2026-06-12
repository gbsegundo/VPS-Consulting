package com.vps.gestaopedidos.notification;

import com.vps.gestaopedidos.domain.enums.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record OrderStatusChangedEvent(
        UUID orderId,
        UUID partnerId,
        OrderStatus previousStatus,
        OrderStatus newStatus,
        BigDecimal totalValue,
        Instant occurredAt
) {}
