package com.vpsconsulting.creditos.controller

import com.vpsconsulting.creditos.dto.BalanceResponse
import com.vpsconsulting.creditos.dto.CreditRequest
import com.vpsconsulting.creditos.dto.DebitRequest
import com.vpsconsulting.creditos.dto.TransactionPageResponse
import com.vpsconsulting.creditos.dto.TransactionResponse
import com.vpsconsulting.creditos.service.CreditService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.enums.ParameterIn
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/api/v1/partners/{partnerId}")
@Validated
@Tag(name = "Créditos de Parceiros", description = "Gestão de saldo, créditos, débitos e histórico")
class CreditController(
    private val creditService: CreditService
) {

    @GetMapping("/balance")
    @Operation(summary = "Consultar saldo de créditos", description = "Retorna o saldo atual do parceiro (com cache Redis)")
    @ApiResponses(
        ApiResponse(responseCode = "200", description = "Saldo retornado com sucesso"),
        ApiResponse(responseCode = "404", description = "Parceiro não encontrado", content = [Content()])
    )
    fun getBalance(
        @Parameter(description = "UUID do parceiro") @PathVariable partnerId: UUID
    ): BalanceResponse {
        val snapshot = creditService.getBalance(partnerId)
        return BalanceResponse(
            partnerId = snapshot.partnerId,
            balance = snapshot.balance,
            updatedAt = snapshot.updatedAt
        )
    }

    @PostMapping("/credits")
    @Operation(
        summary = "Adicionar créditos",
        description = "Credita valor na conta do parceiro. Requer header Idempotency-Key."
    )
    @ApiResponses(
        ApiResponse(responseCode = "201", description = "Crédito processado"),
        ApiResponse(responseCode = "400", description = "Requisição inválida", content = [Content()]),
        ApiResponse(responseCode = "409", description = "Conflito de idempotência", content = [Content()])
    )
    fun addCredit(
        @PathVariable partnerId: UUID,
        @Valid @RequestBody request: CreditRequest,
        @Parameter(
            name = "Idempotency-Key",
            `in` = ParameterIn.HEADER,
            description = "Chave única para garantir idempotência (8-100 caracteres)",
            required = true
        )
        @RequestHeader("Idempotency-Key") idempotencyKey: String
    ): ResponseEntity<TransactionResponse> {
        val response = creditService.addCredit(partnerId, request, idempotencyKey)
        return ResponseEntity.status(HttpStatus.CREATED).body(response)
    }

    @PostMapping("/credits/consume")
    @Operation(
        summary = "Consumir créditos",
        description = "Debita valor da conta do parceiro com validação de saldo. Requer header Idempotency-Key."
    )
    @ApiResponses(
        ApiResponse(responseCode = "201", description = "Débito processado"),
        ApiResponse(responseCode = "422", description = "Saldo insuficiente", content = [Content()]),
        ApiResponse(responseCode = "409", description = "Conflito de concorrência ou idempotência", content = [Content()])
    )
    fun consumeCredit(
        @PathVariable partnerId: UUID,
        @Valid @RequestBody request: DebitRequest,
        @RequestHeader("Idempotency-Key") idempotencyKey: String
    ): ResponseEntity<TransactionResponse> {
        val response = creditService.consumeCredit(partnerId, request, idempotencyKey)
        return ResponseEntity.status(HttpStatus.CREATED).body(response)
    }

    @GetMapping("/transactions")
    @Operation(summary = "Histórico de transações", description = "Lista transações do parceiro com paginação")
    @ApiResponses(
        ApiResponse(responseCode = "200", description = "Histórico retornado"),
        ApiResponse(responseCode = "404", description = "Parceiro não encontrado", content = [Content()])
    )
    fun getTransactions(
        @PathVariable partnerId: UUID,
        @Parameter(description = "Número da página (0-based)")
        @RequestParam(defaultValue = "0") @Min(0) page: Int,
        @Parameter(description = "Tamanho da página")
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int
    ): TransactionPageResponse {
        return creditService.getTransactionHistory(partnerId, page, size)
    }
}
