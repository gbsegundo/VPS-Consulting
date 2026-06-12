package com.vpsconsulting.creditos.dto

import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

data class BalanceSnapshot(
    val partnerId: UUID,
    val balance: BigDecimal,
    val updatedAt: Instant
)
