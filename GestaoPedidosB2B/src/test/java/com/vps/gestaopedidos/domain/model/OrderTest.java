package com.vps.gestaopedidos.domain.model;

import com.vps.gestaopedidos.domain.enums.OrderStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OrderTest {

    @Test
    @DisplayName("Deve adicionar item e associar pedido")
    void shouldAddItemAndLinkOrder() {
        Order order = new Order();
        OrderItem item = new OrderItem();
        item.setProduct("Monitor");
        item.setQuantity(1);
        item.setUnitPrice(new BigDecimal("899.00"));

        order.addItem(item);

        assertThat(order.getItems()).containsExactly(item);
        assertThat(item.getOrder()).isSameAs(order);
    }

    @Test
    @DisplayName("Deve definir timestamps no PrePersist")
    void shouldSetTimestampsOnCreate() throws Exception {
        Order order = new Order();
        invokeLifecycleCallback(order, "onCreate");

        assertThat(order.getCreatedAt()).isNotNull();
        assertThat(order.getUpdatedAt()).isNotNull();
        assertThat(order.getCreatedAt()).isEqualTo(order.getUpdatedAt());
    }

    @Test
    @DisplayName("Deve atualizar timestamp no PreUpdate")
    void shouldUpdateTimestampOnUpdate() throws Exception {
        Order order = new Order();
        invokeLifecycleCallback(order, "onCreate");

        Instant createdAt = order.getCreatedAt();
        Thread.sleep(5);
        invokeLifecycleCallback(order, "onUpdate");

        assertThat(order.getUpdatedAt()).isAfterOrEqualTo(createdAt);
    }

    @Test
    @DisplayName("Deve expor getters e setters")
    void shouldExposeAccessors() {
        UUID id = UUID.randomUUID();
        UUID partnerId = UUID.randomUUID();
        Instant now = Instant.now();
        OrderItem item = new OrderItem();

        Order order = new Order();
        order.setId(id);
        order.setPartnerId(partnerId);
        order.setTotalValue(new BigDecimal("1200.00"));
        order.setStatus(OrderStatus.APROVADO);
        order.setVersion(1L);
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        order.setItems(List.of(item));

        assertThat(order.getId()).isEqualTo(id);
        assertThat(order.getPartnerId()).isEqualTo(partnerId);
        assertThat(order.getTotalValue()).isEqualByComparingTo("1200.00");
        assertThat(order.getStatus()).isEqualTo(OrderStatus.APROVADO);
        assertThat(order.getVersion()).isEqualTo(1L);
        assertThat(order.getCreatedAt()).isEqualTo(now);
        assertThat(order.getUpdatedAt()).isEqualTo(now);
        assertThat(order.getItems()).containsExactly(item);
    }

    @Test
    @DisplayName("Deve iniciar com status PENDENTE por padrão")
    void shouldDefaultToPendingStatus() {
        assertThat(new Order().getStatus()).isEqualTo(OrderStatus.PENDENTE);
    }

    private void invokeLifecycleCallback(Order order, String methodName) throws Exception {
        Method method = Order.class.getDeclaredMethod(methodName);
        method.setAccessible(true);
        method.invoke(order);
    }
}
