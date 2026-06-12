package com.vps.gestaopedidos.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Simula publicação em broker de mensageria (Kafka/RabbitMQ).
 * Em produção, substituir por KafkaTemplate ou RabbitTemplate.
 */
@Component
public class OrderNotificationPublisher {

    private static final Logger log = LoggerFactory.getLogger(OrderNotificationPublisher.class);

    private final ObjectMapper objectMapper;
    private final String topic;
    private final boolean enabled;

    public OrderNotificationPublisher(
            ObjectMapper objectMapper,
            @Value("${app.notification.topic}") String topic,
            @Value("${app.notification.enabled:true}") boolean enabled) {
        this.objectMapper = objectMapper;
        this.topic = topic;
        this.enabled = enabled;
    }

    @Async
    public void publish(OrderStatusChangedEvent event) {
        if (!enabled) {
            return;
        }

        MDC.put("orderId", event.orderId().toString());
        MDC.put("partnerId", event.partnerId().toString());

        try {
            String payload = objectMapper.writeValueAsString(event);
            log.info(
                    "NOTIFICATION_PUBLISHED topic={} orderId={} partnerId={} transition={}->{} payload={}",
                    topic,
                    event.orderId(),
                    event.partnerId(),
                    event.previousStatus(),
                    event.newStatus(),
                    payload);
        } catch (JsonProcessingException e) {
            log.error("Falha ao serializar evento de notificação para pedido {}", event.orderId(), e);
        } finally {
            MDC.remove("orderId");
            MDC.remove("partnerId");
        }
    }
}
