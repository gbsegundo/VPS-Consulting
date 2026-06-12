package com.vps.gestaopedidos.exception;

import com.vps.gestaopedidos.controller.OrderController;
import com.vps.gestaopedidos.service.OrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = OrderController.class)
@Import(GlobalExceptionHandler.class)
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private OrderService orderService;

    @Test
    @DisplayName("Deve retornar 404 para pedido não encontrado")
    void shouldReturn404WhenOrderNotFound() throws Exception {
        UUID id = UUID.randomUUID();
        when(orderService.findById(id)).thenThrow(new ResourceNotFoundException("Pedido não encontrado: " + id));

        mockMvc.perform(get("/api/v1/orders/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    @DisplayName("Deve retornar 400 para requisição inválida")
    void shouldReturn400ForValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    @DisplayName("Deve retornar 400 quando filtros de busca não são informados")
    void shouldReturn400WhenSearchFiltersMissing() throws Exception {
        mockMvc.perform(get("/api/v1/orders"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Informe o parâmetro 'status' ou o par 'startDate' e 'endDate'"));
    }

    @Test
    @DisplayName("Deve retornar 422 para crédito insuficiente")
    void shouldReturn422ForInsufficientCredit() throws Exception {
        when(orderService.createOrder(any())).thenThrow(new InsufficientCreditException("Sem crédito"));

        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"partnerId":"11111111-1111-1111-1111-111111111111","items":[{"product":"X","quantity":1,"unitPrice":100.00}]}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("Sem crédito"));
    }

    @Test
    @DisplayName("Deve retornar 409 para transição de status inválida")
    void shouldReturn409ForInvalidTransition() throws Exception {
        UUID id = UUID.randomUUID();
        when(orderService.updateStatus(any(), any()))
                .thenThrow(new InvalidOrderStatusTransitionException("Transição inválida"));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/orders/{id}/status", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ENVIADO\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Transição inválida"));
    }

    @Test
    @DisplayName("Deve retornar 500 para erro interno")
    void shouldReturn500ForGenericError() throws Exception {
        UUID id = UUID.randomUUID();
        when(orderService.findById(id)).thenThrow(new RuntimeException("Falha inesperada"));

        mockMvc.perform(get("/api/v1/orders/{id}", id))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Erro interno do servidor"));
    }

    @Test
    @DisplayName("Deve retornar 409 para conflito de concorrência")
    void shouldReturn409ForOptimisticLockConflict() throws Exception {
        UUID id = UUID.randomUUID();
        when(orderService.findById(id)).thenThrow(new ObjectOptimisticLockingFailureException(Object.class, id));

        mockMvc.perform(get("/api/v1/orders/{id}", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Conflito de concorrência. Tente novamente."));
    }

    @Test
    @DisplayName("Deve consultar pedidos por status via controller")
    void shouldSearchOrdersByStatusViaController() throws Exception {
        UUID id = UUID.randomUUID();
        when(orderService.findByStatus(com.vps.gestaopedidos.domain.enums.OrderStatus.PENDENTE))
                .thenReturn(List.of(new com.vps.gestaopedidos.dto.response.OrderResponse(
                        id, UUID.randomUUID(), List.of(), new java.math.BigDecimal("100.00"),
                        com.vps.gestaopedidos.domain.enums.OrderStatus.PENDENTE,
                        java.time.Instant.now(), java.time.Instant.now())));

        mockMvc.perform(get("/api/v1/orders").param("status", "PENDENTE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("PENDENTE"));
    }

    @Test
    @DisplayName("Deve consultar pedidos por período via controller")
    void shouldSearchOrdersByPeriodViaController() throws Exception {
        UUID id = UUID.randomUUID();
        when(orderService.findByPeriod(any(), any()))
                .thenReturn(List.of(new com.vps.gestaopedidos.dto.response.OrderResponse(
                        id, UUID.randomUUID(), List.of(), new java.math.BigDecimal("100.00"),
                        com.vps.gestaopedidos.domain.enums.OrderStatus.PENDENTE,
                        java.time.Instant.now(), java.time.Instant.now())));

        mockMvc.perform(get("/api/v1/orders")
                        .param("startDate", "2025-01-01T00:00:00Z")
                        .param("endDate", "2025-12-31T23:59:59Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id.toString()));
    }

    @Test
    @DisplayName("Deve retornar 400 quando apenas startDate é informado")
    void shouldReturn400WhenOnlyStartDateProvided() throws Exception {
        mockMvc.perform(get("/api/v1/orders").param("startDate", "2025-01-01T00:00:00Z"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Deve cancelar pedido via endpoint")
    void shouldCancelOrderViaEndpoint() throws Exception {
        UUID id = UUID.randomUUID();
        when(orderService.cancelOrder(id)).thenReturn(
                new com.vps.gestaopedidos.dto.response.OrderResponse(
                        id, UUID.randomUUID(), List.of(), new java.math.BigDecimal("100.00"),
                        com.vps.gestaopedidos.domain.enums.OrderStatus.CANCELADO,
                        java.time.Instant.now(), java.time.Instant.now()));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/orders/{id}/cancel", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADO"));
    }
}
