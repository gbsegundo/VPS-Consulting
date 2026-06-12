package com.vps.gestaopedidos.mapper;

import com.vps.gestaopedidos.domain.model.Order;
import com.vps.gestaopedidos.domain.model.OrderItem;
import com.vps.gestaopedidos.domain.model.Partner;
import com.vps.gestaopedidos.dto.response.OrderResponse;
import com.vps.gestaopedidos.dto.response.PartnerResponse;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class OrderMapper {

    public OrderResponse toResponse(Order order) {
        List<OrderResponse.OrderItemResponse> items = order.getItems().stream()
                .map(this::toItemResponse)
                .toList();

        return new OrderResponse(
                order.getId(),
                order.getPartnerId(),
                items,
                order.getTotalValue(),
                order.getStatus(),
                order.getCreatedAt(),
                order.getUpdatedAt()
        );
    }

    public List<OrderResponse> toResponseList(List<Order> orders) {
        return orders.stream().map(this::toResponse).toList();
    }

    public PartnerResponse toResponse(Partner partner) {
        return new PartnerResponse(
                partner.getId(),
                partner.getName(),
                partner.getCreditLimit(),
                partner.getCreditUsed(),
                partner.getAvailableCredit(),
                partner.getCreatedAt(),
                partner.getUpdatedAt()
        );
    }

    private OrderResponse.OrderItemResponse toItemResponse(OrderItem item) {
        return new OrderResponse.OrderItemResponse(
                item.getId(),
                item.getProduct(),
                item.getQuantity(),
                item.getUnitPrice(),
                item.getSubtotal()
        );
    }
}
