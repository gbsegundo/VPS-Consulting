package com.vpsconsulting.creditos.repository

import com.vpsconsulting.creditos.domain.Transaction
import com.vpsconsulting.creditos.domain.TransactionStatus
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.Instant
import java.util.Optional
import java.util.UUID

interface TransactionRepository : JpaRepository<Transaction, UUID> {

    fun findByPartnerIdOrderByCreatedAtDesc(partnerId: UUID, pageable: Pageable): Page<Transaction>

    fun findByIdempotencyKey(idempotencyKey: String): Optional<Transaction>

    @Query(
        """
        SELECT t FROM Transaction t
        WHERE t.status = :status
        AND t.updatedAt < :threshold
        ORDER BY t.createdAt ASC
        """
    )
    fun findStalePendingTransactions(
        @Param("status") status: TransactionStatus,
        @Param("threshold") threshold: Instant,
        pageable: Pageable
    ): List<Transaction>
}
