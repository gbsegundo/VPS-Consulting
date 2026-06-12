package com.vps.gestaopedidos.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Schema(description = "Requisição para criação de pedido")
public record CreateOrderRequest(

        @NotNull
        @Schema(description = "ID do parceiro comercial", example = "11111111-1111-1111-1111-111111111111")
        UUID partnerId,

        @NotEmpty
        @Valid
        @Schema(description = "Lista de itens do pedido")
        List<OrderItemRequest> items
) {

    @Schema(description = "Item do pedido")
    public record OrderItemRequest(

            @NotBlank
            @Schema(description = "Nome ou código do produto", example = "Notebook Pro 15")
            String product,

            @NotNull
            @Min(1)
            @Schema(description = "Quantidade", example = "2")
            Integer quantity,

            @NotNull
            @DecimalMin(value = "0.01")
            @Schema(description = "Preço unitário", example = "3500.00")
            BigDecimal unitPrice
    ) {}
}
