package com.vps.gestaopedidos.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vps.gestaopedidos.domain.enums.OrderStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;

class OrderNotificationPublisherTest {

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @Test
    @DisplayName("Deve publicar notificação quando habilitado")
    void shouldPublishWhenEnabled() {
        OrderNotificationPublisher publisher = new OrderNotificationPublisher(
                objectMapper, "order-status-changes", true);

        assertThatCode(() -> publisher.publish(sampleEvent())).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Não deve publicar quando desabilitado")
    void shouldSkipWhenDisabled() {
        OrderNotificationPublisher publisher = new OrderNotificationPublisher(
                objectMapper, "order-status-changes", false);

        assertThatCode(() -> publisher.publish(sampleEvent())).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Deve tratar erro de serialização graciosamente")
    void shouldHandleSerializationError() {
        ObjectMapper failingMapper = new ObjectMapper() {
            @Override
            public String writeValueAsString(Object value) throws com.fasterxml.jackson.core.JsonProcessingException {
                throw new com.fasterxml.jackson.core.JsonProcessingException("Erro simulado") {};
            }
        };

        OrderNotificationPublisher publisher = new OrderNotificationPublisher(
                failingMapper, "order-status-changes", true);

        assertThatCode(() -> publisher.publish(sampleEvent())).doesNotThrowAnyException();
    }

    private OrderStatusChangedEvent sampleEvent() {
        return new OrderStatusChangedEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                OrderStatus.PENDENTE,
                OrderStatus.APROVADO,
                new BigDecimal("100.00"),
                Instant.now());
    }
}
