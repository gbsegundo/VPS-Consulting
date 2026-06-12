package com.vps.gestaopedidos.controller;

import com.vps.gestaopedidos.dto.request.CreateOrderRequest;
import com.vps.gestaopedidos.dto.request.UpdateOrderStatusRequest;
import com.vps.gestaopedidos.dto.response.OrderResponse;
import com.vps.gestaopedidos.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/orders")
@Tag(name = "Pedidos", description = "Operações de gestão de pedidos B2B")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    @Operation(summary = "Cadastrar pedido", description = "Cria um novo pedido após validar crédito do parceiro")
    @ApiResponse(responseCode = "201", description = "Pedido criado com sucesso")
    @ApiResponse(responseCode = "422", description = "Crédito insuficiente")
    public ResponseEntity<OrderResponse> create(@Valid @RequestBody CreateOrderRequest request) {
        OrderResponse response = orderService.createOrder(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consultar pedido por ID")
    public OrderResponse findById(@PathVariable UUID id) {
        return orderService.findById(id);
    }

    @GetMapping
    @Operation(summary = "Consultar pedidos", description = "Filtra por status ou por período de criação")
    public List<OrderResponse> search(
            @Parameter(description = "Status do pedido")
            @RequestParam(required = false) com.vps.gestaopedidos.domain.enums.OrderStatus status,
            @Parameter(description = "Data inicial (ISO-8601)", example = "2025-01-01T00:00:00Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startDate,
            @Parameter(description = "Data final (ISO-8601)", example = "2025-12-31T23:59:59Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endDate) {

        if (status != null) {
            return orderService.findByStatus(status);
        }
        if (startDate != null && endDate != null) {
            return orderService.findByPeriod(startDate, endDate);
        }
        throw new com.vps.gestaopedidos.exception.BusinessException(
                "Informe o parâmetro 'status' ou o par 'startDate' e 'endDate'");
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Atualizar status do pedido")
    @ApiResponse(responseCode = "200", description = "Status atualizado")
    @ApiResponse(responseCode = "409", description = "Transição de status inválida")
    public OrderResponse updateStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateOrderStatusRequest request) {
        return orderService.updateStatus(id, request.status());
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancelar pedido", description = "Cancela o pedido e restaura crédito se já debitado")
    public OrderResponse cancel(@PathVariable UUID id) {
        return orderService.cancelOrder(id);
    }
}
