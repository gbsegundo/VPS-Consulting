package com.vpsconsulting.creditos.service

import com.vpsconsulting.creditos.domain.IdempotencyRecord
import com.vpsconsulting.creditos.domain.Transaction
import com.vpsconsulting.creditos.exception.IdempotencyConflictException
import com.vpsconsulting.creditos.exception.InvalidIdempotencyKeyException
import com.vpsconsulting.creditos.repository.IdempotencyRecordRepository
import com.vpsconsulting.creditos.repository.TransactionRepository
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class IdempotencyService(
    private val idempotencyRecordRepository: IdempotencyRecordRepository,
    private val transactionRepository: TransactionRepository
) {

    private val log = LoggerFactory.getLogger(javaClass)

    fun validateKey(idempotencyKey: String?) {
        if (idempotencyKey.isNullOrBlank() || idempotencyKey.length !in 8..100) {
            throw InvalidIdempotencyKeyException()
        }
    }

    @Transactional(readOnly = true)
    fun findExistingTransaction(idempotencyKey: String): Transaction? {
        return transactionRepository.findByIdempotencyKey(idempotencyKey).orElse(null)
    }

    @Transactional
    fun register(transaction: Transaction): Transaction {
        try {
            val savedTransaction = transactionRepository.save(transaction)
            idempotencyRecordRepository.save(
                IdempotencyRecord(
                    idempotencyKey = savedTransaction.idempotencyKey,
                    transactionId = savedTransaction.id,
                    partnerId = savedTransaction.partnerId
                )
            )
            return savedTransaction
        } catch (ex: DataIntegrityViolationException) {
            log.warn("idempotency_conflict key={}", transaction.idempotencyKey)
            val existing = transactionRepository.findByIdempotencyKey(transaction.idempotencyKey)
                .orElseThrow { IdempotencyConflictException("Chave de idempotência já utilizada") }

            if (existing.partnerId != transaction.partnerId ||
                existing.type != transaction.type ||
                existing.amount.compareTo(transaction.amount) != 0
            ) {
                throw IdempotencyConflictException(
                    "Chave de idempotência reutilizada com payload diferente"
                )
            }
            return existing
        }
    }
}
