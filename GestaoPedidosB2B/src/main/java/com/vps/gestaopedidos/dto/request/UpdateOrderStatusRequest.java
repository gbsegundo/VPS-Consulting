package com.vps.gestaopedidos.dto.request;

import com.vps.gestaopedidos.domain.enums.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Requisição para atualização de status do pedido")
public record UpdateOrderStatusRequest(

        @NotNull
        @Schema(description = "Novo status do pedido", example = "APROVADO")
        OrderStatus status
) {}
