package com.vpsconsulting.creditos.service

import com.vpsconsulting.creditos.domain.PartnerAccount
import com.vpsconsulting.creditos.domain.Transaction
import com.vpsconsulting.creditos.domain.TransactionStatus
import com.vpsconsulting.creditos.domain.TransactionType
import com.vpsconsulting.creditos.dto.CreditRequest
import com.vpsconsulting.creditos.dto.DebitRequest
import com.vpsconsulting.creditos.exception.InvalidIdempotencyKeyException
import com.vpsconsulting.creditos.exception.InsufficientBalanceException
import com.vpsconsulting.creditos.repository.PartnerAccountRepository
import com.vpsconsulting.creditos.repository.TransactionRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.util.UUID

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CreditServiceIntegrationTest {

    @Autowired
    private lateinit var creditService: CreditService

    @Autowired
    private lateinit var partnerAccountRepository: PartnerAccountRepository

    @Autowired
    private lateinit var transactionRepository: TransactionRepository

    private lateinit var partnerId: UUID

    @BeforeEach
    fun setUp() {
        partnerId = UUID.randomUUID()
    }

    @Test
    fun `deve retornar saldo zero para novo parceiro`() {
        val balance = creditService.getBalance(partnerId)
        assertEquals(BigDecimal.ZERO.setScale(2), balance.balance.setScale(2))
    }

    @Test
    fun `deve adicionar creditos e atualizar saldo`() {
        val response = creditService.addCredit(
            partnerId,
            CreditRequest(BigDecimal("500.00"), "Credito inicial"),
            "idem-credit-001"
        )

        assertEquals(TransactionStatus.CONCLUIDA, response.status)
        assertEquals(TransactionType.CREDITO, response.type)
        assertEquals(BigDecimal("500.00"), response.amount)

        val balance = creditService.getBalance(partnerId)
        assertEquals(BigDecimal("500.00"), balance.balance)
    }

    @Test
    fun `deve consumir creditos com validacao de saldo`() {
        creditService.addCredit(
            partnerId,
            CreditRequest(BigDecimal("300.00"), "Credito"),
            "idem-credit-002"
        )

        val debit = creditService.consumeCredit(
            partnerId,
            DebitRequest(BigDecimal("100.00"), "Venda"),
            "idem-debit-001"
        )

        assertEquals(TransactionStatus.CONCLUIDA, debit.status)
        assertEquals(BigDecimal("200.00"), creditService.getBalance(partnerId).balance)
    }

    @Test
    fun `deve falhar consumo com saldo insuficiente`() {
        creditService.addCredit(
            partnerId,
            CreditRequest(BigDecimal("50.00"), "Credito"),
            "idem-credit-003"
        )

        assertThrows(InsufficientBalanceException::class.java) {
            creditService.consumeCredit(
                partnerId,
                DebitRequest(BigDecimal("100.00"), "Venda acima do saldo"),
                "idem-debit-fail-001"
            )
        }

        val failed = transactionRepository.findByIdempotencyKey("idem-debit-fail-001").orElseThrow()
        assertEquals(TransactionStatus.FALHA, failed.status)
        assertEquals(BigDecimal("50.00"), creditService.getBalance(partnerId).balance)
    }

    @Test
    fun `deve garantir idempotencia em operacoes repetidas`() {
        val first = creditService.addCredit(
            partnerId,
            CreditRequest(BigDecimal("200.00"), "Credito idempotente"),
            "idem-same-key-001"
        )

        val second = creditService.addCredit(
            partnerId,
            CreditRequest(BigDecimal("200.00"), "Credito idempotente"),
            "idem-same-key-001"
        )

        assertEquals(first.id, second.id)
        assertEquals(BigDecimal("200.00"), creditService.getBalance(partnerId).balance)
    }

    @Test
    fun `deve retornar historico paginado de transacoes`() {
        creditService.addCredit(partnerId, CreditRequest(BigDecimal("100.00"), "T1"), "hist-001")
        creditService.addCredit(partnerId, CreditRequest(BigDecimal("200.00"), "T2"), "hist-002")

        val history = creditService.getTransactionHistory(partnerId, 0, 10)

        assertEquals(2, history.totalElements)
        assertEquals(2, history.content.size)
    }

    @Test
    fun `deve rejeitar chave de idempotencia invalida`() {
        assertThrows(InvalidIdempotencyKeyException::class.java) {
            creditService.addCredit(
                partnerId,
                CreditRequest(BigDecimal("10.00"), "Credito"),
                "curta"
            )
        }
    }

    @Test
    fun `reconcilePendingTransaction deve retornar imediatamente se nao pendente`() {
        val completed = creditService.addCredit(
            partnerId,
            CreditRequest(BigDecimal("50.00"), "Ja concluida"),
            "reconcile-done-001"
        )

        val transaction = transactionRepository.findById(completed.id).orElseThrow()
        val response = creditService.reconcilePendingTransaction(transaction)

        assertEquals(TransactionStatus.CONCLUIDA, response.status)
    }
}
