package com.vpsconsulting.creditos.service

import com.vpsconsulting.creditos.domain.Transaction
import com.vpsconsulting.creditos.domain.TransactionStatus
import com.vpsconsulting.creditos.domain.TransactionType
import com.vpsconsulting.creditos.exception.IdempotencyConflictException
import com.vpsconsulting.creditos.exception.InvalidIdempotencyKeyException
import com.vpsconsulting.creditos.repository.IdempotencyRecordRepository
import com.vpsconsulting.creditos.repository.TransactionRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.dao.DataIntegrityViolationException
import java.math.BigDecimal
import java.util.Optional
import java.util.UUID

@ExtendWith(MockitoExtension::class)
class IdempotencyServiceTest {

    @Mock
    private lateinit var idempotencyRecordRepository: IdempotencyRecordRepository

    @Mock
    private lateinit var transactionRepository: TransactionRepository

    @InjectMocks
    private lateinit var idempotencyService: IdempotencyService

    private val partnerId = UUID.randomUUID()

    @Test
    fun `validateKey deve rejeitar chave invalida`() {
        assertThrows(InvalidIdempotencyKeyException::class.java) {
            idempotencyService.validateKey(null)
        }
        assertThrows(InvalidIdempotencyKeyException::class.java) {
            idempotencyService.validateKey("curta")
        }
    }

    @Test
    fun `findExistingTransaction deve retornar transacao quando existir`() {
        val transaction = sampleTransaction("key-12345678")
        whenever(transactionRepository.findByIdempotencyKey("key-12345678"))
            .thenReturn(Optional.of(transaction))

        val result = idempotencyService.findExistingTransaction("key-12345678")

        assertEquals(transaction.id, result!!.id)
    }

    @Test
    fun `register deve persistir transacao e registro de idempotencia`() {
        val transaction = sampleTransaction("key-register-01")
        whenever(transactionRepository.save(transaction)).thenReturn(transaction)

        val result = idempotencyService.register(transaction)

        assertEquals(transaction.id, result.id)
        verify(idempotencyRecordRepository).save(any())
    }

    @Test
    fun `register deve retornar transacao existente quando chave duplicada com mesmo payload`() {
        val transaction = sampleTransaction("key-duplicate-1")
        val existing = sampleTransaction("key-duplicate-1")
        whenever(transactionRepository.save(transaction)).thenThrow(DataIntegrityViolationException("dup"))
        whenever(transactionRepository.findByIdempotencyKey("key-duplicate-1")).thenReturn(Optional.of(existing))

        val result = idempotencyService.register(transaction)

        assertEquals(existing.id, result.id)
    }

    @Test
    fun `register deve lancar conflito quando chave duplicada com payload diferente`() {
        val transaction = sampleTransaction("key-duplicate-2", amount = BigDecimal("100.00"))
        val existing = sampleTransaction("key-duplicate-2", amount = BigDecimal("200.00"))
        whenever(transactionRepository.save(transaction)).thenThrow(DataIntegrityViolationException("dup"))
        whenever(transactionRepository.findByIdempotencyKey("key-duplicate-2")).thenReturn(Optional.of(existing))

        assertThrows(IdempotencyConflictException::class.java) {
            idempotencyService.register(transaction)
        }
    }

    @Test
    fun `register deve lancar conflito quando chave duplicada sem transacao existente`() {
        val transaction = sampleTransaction("key-duplicate-3")
        whenever(transactionRepository.save(transaction)).thenThrow(DataIntegrityViolationException("dup"))
        whenever(transactionRepository.findByIdempotencyKey("key-duplicate-3")).thenReturn(Optional.empty())

        assertThrows(IdempotencyConflictException::class.java) {
            idempotencyService.register(transaction)
        }
    }

    private fun sampleTransaction(
        key: String,
        amount: BigDecimal = BigDecimal("100.00")
    ) = Transaction(
        partnerId = partnerId,
        type = TransactionType.CREDITO,
        amount = amount,
        description = "teste",
        status = TransactionStatus.PENDENTE,
        idempotencyKey = key
    )
}
