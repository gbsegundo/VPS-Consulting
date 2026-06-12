package com.vps.gestaopedidos.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OrderItemTest {

    @Test
    @DisplayName("Deve calcular subtotal do item")
    void shouldCalculateSubtotal() {
        OrderItem item = new OrderItem();
        item.setProduct("Teclado");
        item.setQuantity(3);
        item.setUnitPrice(new BigDecimal("150.00"));

        assertThat(item.getSubtotal()).isEqualByComparingTo("450.00");
    }

    @Test
    @DisplayName("Deve expor getters e setters")
    void shouldExposeAccessors() {
        UUID id = UUID.randomUUID();
        Order order = new Order();

        OrderItem item = new OrderItem();
        item.setId(id);
        item.setOrder(order);
        item.setProduct("Mouse");
        item.setQuantity(2);
        item.setUnitPrice(new BigDecimal("75.00"));

        assertThat(item.getId()).isEqualTo(id);
        assertThat(item.getOrder()).isSameAs(order);
        assertThat(item.getProduct()).isEqualTo("Mouse");
        assertThat(item.getQuantity()).isEqualTo(2);
        assertThat(item.getUnitPrice()).isEqualByComparingTo("75.00");
    }
}
