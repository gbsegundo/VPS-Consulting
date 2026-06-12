package com.vpsconsulting.creditos.service

import com.vpsconsulting.creditos.domain.Transaction
import com.vpsconsulting.creditos.domain.TransactionStatus
import com.vpsconsulting.creditos.domain.TransactionType
import com.vpsconsulting.creditos.dto.CreditRequest
import com.vpsconsulting.creditos.repository.TransactionRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ReconciliationServiceIntegrationTest {

    @Autowired
    private lateinit var creditService: CreditService

    @Autowired
    private lateinit var reconciliationService: ReconciliationService

    @Autowired
    private lateinit var transactionRepository: TransactionRepository

    @Test
    fun `deve conciliar transacao pendente`() {
        val partnerId = UUID.randomUUID()
        creditService.getBalance(partnerId)

        val pending = transactionRepository.save(
            Transaction(
                partnerId = partnerId,
                type = TransactionType.CREDITO,
                amount = BigDecimal("250.00"),
                description = "Pendente para conciliacao",
                status = TransactionStatus.PENDENTE,
                idempotencyKey = "reconcile-pending-001",
                updatedAt = Instant.now().minus(2, ChronoUnit.MINUTES)
            )
        )

        reconciliationService.reconcilePendingTransactions()

        val reconciled = transactionRepository.findById(pending.id).orElseThrow()
        assertEquals(TransactionStatus.CONCLUIDA, reconciled.status)
        assertEquals(BigDecimal("250.00"), creditService.getBalance(partnerId).balance)
    }

    @Test
    fun `deve conciliar debito pendente sem saldo como falha`() {
        val partnerId = UUID.randomUUID()
        creditService.getBalance(partnerId)

        val pending = transactionRepository.save(
            Transaction(
                partnerId = partnerId,
                type = TransactionType.DEBITO,
                amount = BigDecimal("500.00"),
                description = "Debito pendente sem saldo",
                status = TransactionStatus.PENDENTE,
                idempotencyKey = "reconcile-debit-fail-001",
                updatedAt = Instant.now().minus(2, ChronoUnit.MINUTES)
            )
        )

        reconciliationService.reconcilePendingTransactions()

        val reconciled = transactionRepository.findById(pending.id).orElseThrow()
        assertEquals(TransactionStatus.FALHA, reconciled.status)
        assertEquals(BigDecimal.ZERO.setScale(2), creditService.getBalance(partnerId).balance.setScale(2))
    }
}
