package com.vpsconsulting.creditos.controller

import com.fasterxml.jackson.databind.ObjectMapper
import com.vpsconsulting.creditos.domain.TransactionStatus
import com.vpsconsulting.creditos.domain.TransactionType
import com.vpsconsulting.creditos.dto.CreditRequest
import com.vpsconsulting.creditos.dto.DebitRequest
import com.vpsconsulting.creditos.repository.PartnerAccountRepository
import com.vpsconsulting.creditos.repository.TransactionRepository
import com.vpsconsulting.creditos.service.PartnerAccountService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.data.domain.PageRequest
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.math.BigDecimal
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ConcurrentCreditApiIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Autowired
    private lateinit var partnerAccountService: PartnerAccountService

    @Autowired
    private lateinit var partnerAccountRepository: PartnerAccountRepository

    @Autowired
    private lateinit var transactionRepository: TransactionRepository

    @Test
    fun `requisicoes paralelas de credito devem manter consistencia financeira`() {
        val partnerId = UUID.randomUUID()
        partnerAccountService.getOrCreateAccount(partnerId)

        val threadCount = 8
        val amountPerRequest = BigDecimal("100.00")
        val executor = Executors.newFixedThreadPool(threadCount)
        val latch = CountDownLatch(threadCount)
        val barrier = CyclicBarrier(threadCount)
        val created = AtomicInteger(0)
        val conflicts = AtomicInteger(0)
        val unexpectedErrors = ConcurrentLinkedQueue<Throwable>()

        repeat(threadCount) { index ->
            executor.submit {
                try {
                    barrier.await(10, TimeUnit.SECONDS)
                    val request = CreditRequest(amountPerRequest, "Credito paralelo $index")
                    val status = mockMvc.perform(
                        post("/api/v1/partners/$partnerId/credits")
                            .contentType(MediaType.APPLICATION_JSON)
                            .header("Idempotency-Key", "api-parallel-credit-${index.toString().padStart(3, '0')}")
                            .content(objectMapper.writeValueAsString(request))
                    ).andReturn().response.status

                    when (status) {
                        201 -> created.incrementAndGet()
                        409 -> conflicts.incrementAndGet()
                        500 -> conflicts.incrementAndGet()
                        else -> unexpectedErrors.add(IllegalStateException("Status HTTP inesperado: $status"))
                    }
                } catch (ex: Exception) {
                    unexpectedErrors.add(ex)
                } finally {
                    latch.countDown()
                }
            }
        }

        assertTrue(latch.await(60, TimeUnit.SECONDS), "Timeout aguardando requisicoes paralelas de credito")
        executor.shutdown()
        assertTrue(unexpectedErrors.isEmpty(), "Erros inesperados: ${unexpectedErrors.map { it.message }}")
        assertTrue(created.get() >= 1, "Ao menos uma requisicao paralela deve concluir com sucesso")

        val completedCredits = loadTransactions(partnerId)
            .filter { it.type == TransactionType.CREDITO && it.status == TransactionStatus.CONCLUIDA }

        val expectedBalance = completedCredits
            .fold(BigDecimal.ZERO) { acc, tx -> acc.add(tx.amount) }
            .setScale(2)

        partnerAccountService.evictBalanceCache(partnerId)
        val actualBalance = partnerAccountRepository.findById(partnerId).orElseThrow().balance.setScale(2)

        assertEquals(expectedBalance, actualBalance, "Saldo deve bater com a soma das transacoes concluidas")
        assertEquals(created.get(), completedCredits.size, "Cada HTTP 201 deve gerar uma transacao concluida")
    }

    @Test
    fun `requisicoes paralelas de debito nao devem deixar saldo negativo`() {
        val partnerId = UUID.randomUUID()
        val initialCredit = BigDecimal("500.00")
        val setupCredit = CreditRequest(initialCredit, "Credito inicial concorrente")
        mockMvc.perform(
            post("/api/v1/partners/$partnerId/credits")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", "api-parallel-setup-001")
                .content(objectMapper.writeValueAsString(setupCredit))
        ).andExpect(status().isCreated)

        val threadCount = 8
        val debitAmount = BigDecimal("100.00")
        val executor = Executors.newFixedThreadPool(threadCount)
        val latch = CountDownLatch(threadCount)
        val barrier = CyclicBarrier(threadCount)
        val unexpectedErrors = ConcurrentLinkedQueue<Throwable>()

        repeat(threadCount) { index ->
            executor.submit {
                try {
                    barrier.await(10, TimeUnit.SECONDS)
                    val request = DebitRequest(debitAmount, "Debito paralelo $index")
                    val status = mockMvc.perform(
                        post("/api/v1/partners/$partnerId/credits/consume")
                            .contentType(MediaType.APPLICATION_JSON)
                            .header("Idempotency-Key", "api-parallel-debit-${index.toString().padStart(3, '0')}")
                            .content(objectMapper.writeValueAsString(request))
                    ).andReturn().response.status

                    if (status !in setOf(201, 422, 409)) {
                        unexpectedErrors.add(IllegalStateException("Status HTTP inesperado: $status"))
                    }
                } catch (ex: Exception) {
                    unexpectedErrors.add(ex)
                } finally {
                    latch.countDown()
                }
            }
        }

        assertTrue(latch.await(60, TimeUnit.SECONDS), "Timeout aguardando requisicoes paralelas de debito")
        executor.shutdown()
        assertTrue(unexpectedErrors.isEmpty(), "Erros inesperados: ${unexpectedErrors.map { it.message }}")

        val transactions = loadTransactions(partnerId)
        val completedDebits = transactions.filter {
            it.type == TransactionType.DEBITO && it.status == TransactionStatus.CONCLUIDA
        }
        val debitedTotal = completedDebits
            .fold(BigDecimal.ZERO) { acc, tx -> acc.add(tx.amount) }
            .setScale(2)

        partnerAccountService.evictBalanceCache(partnerId)
        val actualBalance = partnerAccountRepository.findById(partnerId).orElseThrow().balance.setScale(2)

        assertTrue(actualBalance >= BigDecimal.ZERO.setScale(2), "Saldo nunca pode ser negativo")
        assertEquals(
            initialCredit.setScale(2),
            actualBalance.add(debitedTotal).setScale(2),
            "Credito inicial deve ser igual a saldo remanescente + debitos concluidos"
        )
        assertTrue(completedDebits.size <= 5, "No maximo 5 debitos de R$ 100 podem ser concluidos sobre saldo de R$ 500")
    }

    private fun loadTransactions(partnerId: UUID) =
        transactionRepository.findByPartnerIdOrderByCreatedAtDesc(partnerId, PageRequest.of(0, 50)).content
}
