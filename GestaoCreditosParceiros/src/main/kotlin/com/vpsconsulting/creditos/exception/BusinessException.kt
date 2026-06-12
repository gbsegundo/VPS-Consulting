package com.vpsconsulting.creditos.exception

import org.springframework.http.HttpStatus

open class BusinessException(
    message: String,
    val status: HttpStatus = HttpStatus.BAD_REQUEST
) : RuntimeException(message)

class InsufficientBalanceException(partnerId: String, requested: String, available: String) :
    BusinessException(
        "Saldo insuficiente para o parceiro $partnerId. Solicitado: $requested, Disponível: $available",
        HttpStatus.UNPROCESSABLE_ENTITY
    )

class PartnerNotFoundException(partnerId: String) :
    BusinessException("Parceiro não encontrado: $partnerId", HttpStatus.NOT_FOUND)

class IdempotencyConflictException(message: String) :
    BusinessException(message, HttpStatus.CONFLICT)

class InvalidIdempotencyKeyException :
    BusinessException("Header Idempotency-Key é obrigatório e deve ter entre 8 e 100 caracteres", HttpStatus.BAD_REQUEST)
