package com.vpsconsulting.creditos.dto

import com.vpsconsulting.creditos.domain.TransactionStatus
import com.vpsconsulting.creditos.domain.TransactionType
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

@Schema(description = "Saldo de créditos do parceiro")
data class BalanceResponse(
    @Schema(description = "Identificador do parceiro")
    val partnerId: UUID,

    @Schema(description = "Saldo disponível", example = "1500.00")
    val balance: BigDecimal,

    @Schema(description = "Data da última atualização")
    val updatedAt: Instant
)

@Schema(description = "Requisição para adicionar créditos")
data class CreditRequest(
    @field:NotNull
    @field:DecimalMin(value = "0.01", message = "Valor deve ser maior que zero")
    @Schema(description = "Valor a creditar", example = "500.00")
    val amount: BigDecimal,

    @field:NotBlank
    @field:Size(max = 500)
    @Schema(description = "Motivo/descrição da operação", example = "Bônus trimestral")
    val description: String
)

@Schema(description = "Requisição para consumir créditos")
data class DebitRequest(
    @field:NotNull
    @field:DecimalMin(value = "0.01", message = "Valor deve ser maior que zero")
    @Schema(description = "Valor a debitar", example = "100.00")
    val amount: BigDecimal,

    @field:NotBlank
    @field:Size(max = 500)
    @Schema(description = "Motivo/descrição da operação", example = "Venda reportada #12345")
    val description: String
)

@Schema(description = "Resposta de transação")
data class TransactionResponse(
    val id: UUID,
    val partnerId: UUID,
    val type: TransactionType,
    val amount: BigDecimal,
    val description: String,
    val status: TransactionStatus,
    val createdAt: Instant,
    val updatedAt: Instant,
    val failureReason: String? = null
)

@Schema(description = "Página de transações")
data class TransactionPageResponse(
    val content: List<TransactionResponse>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int
)

@Schema(description = "Resposta de erro padronizada")
data class ErrorResponse(
    val timestamp: Instant = Instant.now(),
    val status: Int,
    val error: String,
    val message: String,
    val path: String? = null
)
