package com.vpsconsulting.creditos.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.vpsconsulting.creditos.domain.PartnerAccount
import com.vpsconsulting.creditos.domain.Transaction
import com.vpsconsulting.creditos.domain.TransactionStatus
import com.vpsconsulting.creditos.domain.TransactionType
import com.vpsconsulting.creditos.dto.CreditRequest
import com.vpsconsulting.creditos.dto.DebitRequest
import com.vpsconsulting.creditos.repository.PartnerAccountRepository
import com.vpsconsulting.creditos.repository.TransactionRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.doAnswer
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.SpyBean
import org.springframework.http.MediaType
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.test.context.ActiveProfiles
import java.math.BigDecimal
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

@SpringBootTest
@ActiveProfiles("test")
class CreditServiceRetryIntegrationTest {

    @Autowired
    private lateinit var creditService: CreditService

    @Autowired
    private lateinit var partnerAccountService: PartnerAccountService

    @Autowired
    private lateinit var transactionRepository: TransactionRepository

    @Autowired
    private lateinit var entityManager: EntityManager

    @SpyBean
    private lateinit var partnerAccountRepository: PartnerAccountRepository

    @Test
    fun `processCredit deve retentar apos ObjectOptimisticLockingFailureException`() {
        val partnerId = UUID.randomUUID()
        partnerAccountService.getOrCreateAccount(partnerId)

        val pending = transactionRepository.save(
            Transaction(
                partnerId = partnerId,
                type = TransactionType.CREDITO,
                amount = BigDecimal("150.00"),
                description = "Credito pendente para retry",
                status = TransactionStatus.PENDENTE,
                idempotencyKey = "retry-opt-lock-001"
            )
        )

        val saveAttempts = AtomicInteger(0)
        stubSaveToFailOnceOnOptimisticLock(partnerId, saveAttempts)

        val response = creditService.processCredit(pending)

        assertEquals(TransactionStatus.CONCLUIDA, response.status)
        assertEquals(BigDecimal("150.00"), creditService.getBalance(partnerId).balance.setScale(2))
        assertEquals(2, saveAttempts.get(), "Primeira tentativa falha e segunda conclui via @Retryable")
    }

    @Test
    fun `processDebit deve retentar apos ObjectOptimisticLockingFailureException`() {
        val partnerId = UUID.randomUUID()
        creditService.addCredit(
            partnerId,
            CreditRequest(BigDecimal("300.00"), "Credito para retry de debito"),
            "retry-debit-setup-01"
        )

        val pending = transactionRepository.save(
            Transaction(
                partnerId = partnerId,
                type = TransactionType.DEBITO,
                amount = BigDecimal("75.00"),
                description = "Debito pendente para retry",
                status = TransactionStatus.PENDENTE,
                idempotencyKey = "retry-opt-lock-002"
            )
        )

        val saveAttempts = AtomicInteger(0)
        stubSaveToFailOnceOnOptimisticLock(partnerId, saveAttempts)

        val response = creditService.processDebit(pending)

        assertEquals(TransactionStatus.CONCLUIDA, response.status)
        assertEquals(BigDecimal("225.00"), creditService.getBalance(partnerId).balance.setScale(2))
        assertEquals(2, saveAttempts.get(), "Primeira tentativa falha e segunda conclui via @Retryable")
    }

    private fun stubSaveToFailOnceOnOptimisticLock(partnerId: UUID, saveAttempts: AtomicInteger) {
        doAnswer { invocation ->
            if (saveAttempts.getAndIncrement() == 0) {
                throw ObjectOptimisticLockingFailureException(PartnerAccount::class.java, partnerId)
            }
            val account = invocation.getArgument<PartnerAccount>(0)
            entityManager.merge(account).also { entityManager.flush() }
        }.`when`(partnerAccountRepository).save(any(PartnerAccount::class.java))
    }
}
