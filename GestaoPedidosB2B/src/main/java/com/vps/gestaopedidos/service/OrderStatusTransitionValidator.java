package com.vps.gestaopedidos.service;

import com.vps.gestaopedidos.domain.enums.OrderStatus;
import com.vps.gestaopedidos.exception.InvalidOrderStatusTransitionException;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

@Component
public class OrderStatusTransitionValidator {

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED_TRANSITIONS = new EnumMap<>(OrderStatus.class);

    static {
        ALLOWED_TRANSITIONS.put(OrderStatus.PENDENTE, EnumSet.of(OrderStatus.APROVADO, OrderStatus.CANCELADO));
        ALLOWED_TRANSITIONS.put(OrderStatus.APROVADO, EnumSet.of(OrderStatus.EM_PROCESSAMENTO, OrderStatus.CANCELADO));
        ALLOWED_TRANSITIONS.put(OrderStatus.EM_PROCESSAMENTO, EnumSet.of(OrderStatus.ENVIADO, OrderStatus.CANCELADO));
        ALLOWED_TRANSITIONS.put(OrderStatus.ENVIADO, EnumSet.of(OrderStatus.ENTREGUE, OrderStatus.CANCELADO));
        ALLOWED_TRANSITIONS.put(OrderStatus.ENTREGUE, EnumSet.noneOf(OrderStatus.class));
        ALLOWED_TRANSITIONS.put(OrderStatus.CANCELADO, EnumSet.noneOf(OrderStatus.class));
    }

    public void validate(OrderStatus current, OrderStatus target) {
        Set<OrderStatus> allowed = ALLOWED_TRANSITIONS.getOrDefault(current, EnumSet.noneOf(OrderStatus.class));
        if (!allowed.contains(target)) {
            throw new InvalidOrderStatusTransitionException(String.format(
                    "Transição de status inválida: %s -> %s", current, target));
        }
    }

    public boolean isCreditDebitedStatus(OrderStatus status) {
        return status != OrderStatus.PENDENTE && status != OrderStatus.CANCELADO;
    }
}
