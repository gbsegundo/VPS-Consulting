package com.vps.gestaopedidos.dto.response;

import com.vps.gestaopedidos.domain.enums.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Schema(description = "Resposta com dados do pedido")
public record OrderResponse(

        @Schema(description = "ID único do pedido")
        UUID id,

        @Schema(description = "ID do parceiro comercial")
        UUID partnerId,

        @Schema(description = "Itens do pedido")
        List<OrderItemResponse> items,

        @Schema(description = "Valor total do pedido")
        BigDecimal totalValue,

        @Schema(description = "Status atual do pedido")
        OrderStatus status,

        @Schema(description = "Data de criação")
        Instant createdAt,

        @Schema(description = "Data da última atualização")
        Instant updatedAt
) {

    @Schema(description = "Item do pedido")
    public record OrderItemResponse(
            UUID id,
            String product,
            Integer quantity,
            BigDecimal unitPrice,
            BigDecimal subtotal
    ) {}
}
