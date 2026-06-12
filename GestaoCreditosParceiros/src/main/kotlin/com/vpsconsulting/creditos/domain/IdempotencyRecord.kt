package com.vpsconsulting.creditos.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "idempotency_records")
class IdempotencyRecord(
    @Id
    @Column(name = "idempotency_key", nullable = false, length = 100)
    val idempotencyKey: String,

    @Column(name = "transaction_id", nullable = false)
    val transactionId: UUID,

    @Column(name = "partner_id", nullable = false)
    val partnerId: UUID,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now()
) {
    protected constructor() : this(
        idempotencyKey = "",
        transactionId = UUID.randomUUID(),
        partnerId = UUID.randomUUID()
    )
}
