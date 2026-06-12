package com.vps.gestaopedidos.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vps.gestaopedidos.domain.enums.OrderStatus;
import com.vps.gestaopedidos.dto.request.CreateOrderRequest;
import com.vps.gestaopedidos.dto.request.UpdateOrderStatusRequest;
import com.vps.gestaopedidos.dto.response.OrderResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
@ActiveProfiles("test")
class OrderIntegrationTest {

    private static final UUID PARTNER_ALPHA = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID PARTNER_GAMMA = UUID.fromString("33333333-3333-3333-3333-333333333333");

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("gestao_pedidos_test")
            .withUsername("postgres")
            .withPassword("postgres");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("Fluxo completo: criar, aprovar e consultar pedido")
    void fullOrderFlow() throws Exception {
        CreateOrderRequest request = new CreateOrderRequest(
                PARTNER_ALPHA,
                List.of(new CreateOrderRequest.OrderItemRequest("Notebook", 1, new BigDecimal("1500.00")))
        );

        MvcResult createResult = mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDENTE"))
                .andExpect(jsonPath("$.totalValue").value(1500.00))
                .andReturn();

        OrderResponse created = objectMapper.readValue(
                createResult.getResponse().getContentAsString(), OrderResponse.class);

        mockMvc.perform(patch("/api/v1/orders/{id}/status", created.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateOrderStatusRequest(OrderStatus.APROVADO))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APROVADO"));

        mockMvc.perform(get("/api/v1/orders/{id}", created.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(created.id().toString()))
                .andExpect(jsonPath("$.status").value("APROVADO"));
    }

    @Test
    @DisplayName("Deve rejeitar pedido quando crédito insuficiente")
    void shouldRejectOrderWithInsufficientCredit() throws Exception {
        CreateOrderRequest request = new CreateOrderRequest(
                PARTNER_GAMMA,
                List.of(new CreateOrderRequest.OrderItemRequest("Servidor", 1, new BigDecimal("1000.00")))
        );

        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    @DisplayName("Deve cancelar pedido e restaurar crédito")
    void shouldCancelOrderAndRestoreCredit() throws Exception {
        CreateOrderRequest request = new CreateOrderRequest(
                PARTNER_ALPHA,
                List.of(new CreateOrderRequest.OrderItemRequest("Mouse", 10, new BigDecimal("50.00")))
        );

        MvcResult createResult = mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        OrderResponse created = objectMapper.readValue(
                createResult.getResponse().getContentAsString(), OrderResponse.class);

        mockMvc.perform(patch("/api/v1/orders/{id}/status", created.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateOrderStatusRequest(OrderStatus.APROVADO))))
                .andExpect(status().isOk());

        MvcResult partnerBeforeCancel = mockMvc.perform(get("/api/v1/partners/{id}", PARTNER_ALPHA))
                .andExpect(status().isOk())
                .andReturn();

        BigDecimal creditUsedBeforeCancel = objectMapper.readTree(partnerBeforeCancel.getResponse().getContentAsString())
                .get("creditUsed").decimalValue();

        assertThat(creditUsedBeforeCancel).isGreaterThan(BigDecimal.ZERO);

        mockMvc.perform(post("/api/v1/orders/{id}/cancel", created.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADO"));

        MvcResult partnerAfterCancel = mockMvc.perform(get("/api/v1/partners/{id}", PARTNER_ALPHA))
                .andExpect(status().isOk())
                .andReturn();

        BigDecimal creditUsedAfterCancel = objectMapper.readTree(partnerAfterCancel.getResponse().getContentAsString())
                .get("creditUsed").decimalValue();

        assertThat(creditUsedAfterCancel).isLessThan(creditUsedBeforeCancel);
    }

    @Test
    @DisplayName("Deve consultar pedidos por período")
    void shouldFindOrdersByPeriod() throws Exception {
        mockMvc.perform(get("/api/v1/orders")
                        .param("startDate", "2025-01-01T00:00:00Z")
                        .param("endDate", "2025-12-31T23:59:59Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    @DisplayName("Deve retornar 404 para parceiro inexistente")
    void shouldReturn404WhenPartnerNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/partners/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Deve retornar 404 para pedido inexistente")
    void shouldReturn404WhenOrderNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/orders/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }
}
