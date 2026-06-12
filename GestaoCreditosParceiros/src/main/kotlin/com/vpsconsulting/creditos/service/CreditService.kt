package com.vpsconsulting.creditos.service

import com.vpsconsulting.creditos.domain.Transaction
import com.vpsconsulting.creditos.domain.TransactionStatus
import com.vpsconsulting.creditos.domain.TransactionType
import com.vpsconsulting.creditos.dto.BalanceSnapshot
import com.vpsconsulting.creditos.dto.CreditRequest
import com.vpsconsulting.creditos.dto.DebitRequest
import com.vpsconsulting.creditos.dto.TransactionPageResponse
import com.vpsconsulting.creditos.dto.TransactionResponse
import com.vpsconsulting.creditos.exception.InsufficientBalanceException
import com.vpsconsulting.creditos.metrics.CreditMetricsService
import com.vpsconsulting.creditos.repository.PartnerAccountRepository
import com.vpsconsulting.creditos.repository.TransactionRepository
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.retry.annotation.Backoff
import org.springframework.retry.annotation.Retryable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
class CreditService(
    private val partnerAccountService: PartnerAccountService,
    private val partnerAccountRepository: PartnerAccountRepository,
    private val idempotencyService: IdempotencyService,
    private val transactionRepository: TransactionRepository,
    private val notificationService: NotificationService,
    private val creditMetricsService: CreditMetricsService
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional(readOnly = true)
    fun getBalance(partnerId: UUID): BalanceSnapshot = partnerAccountService.getBalanceSnapshot(partnerId)

    @Transactional
    fun addCredit(partnerId: UUID, request: CreditRequest, idempotencyKey: String): TransactionResponse {
        idempotencyService.validateKey(idempotencyKey)
        idempotencyService.findExistingTransaction(idempotencyKey)?.let { return it.toResponse() }

        partnerAccountService.getOrCreateAccount(partnerId)

        val transaction = Transaction(
            partnerId = partnerId,
            type = TransactionType.CREDITO,
            amount = request.amount,
            description = request.description,
            idempotencyKey = idempotencyKey
        )

        val saved = idempotencyService.register(transaction)
        if (saved.status != TransactionStatus.PENDENTE) {
            return saved.toResponse()
        }

        return processCredit(saved)
    }

    @Transactional
    fun consumeCredit(partnerId: UUID, request: DebitRequest, idempotencyKey: String): TransactionResponse {
        idempotencyService.validateKey(idempotencyKey)
        idempotencyService.findExistingTransaction(idempotencyKey)?.let { return it.toResponse() }

        partnerAccountService.getOrCreateAccount(partnerId)

        val transaction = Transaction(
            partnerId = partnerId,
            type = TransactionType.DEBITO,
            amount = request.amount,
            description = request.description,
            idempotencyKey = idempotencyKey
        )

        val saved = idempotencyService.register(transaction)
        if (saved.status != TransactionStatus.PENDENTE) {
            return saved.toResponse()
        }

        return processDebit(saved)
    }

    @Transactional(readOnly = true)
    fun getTransactionHistory(partnerId: UUID, page: Int, size: Int): TransactionPageResponse {
        partnerAccountService.getOrCreateAccount(partnerId)

        val pageable = PageRequest.of(page, size)
        val result = transactionRepository.findByPartnerIdOrderByCreatedAtDesc(partnerId, pageable)

        return TransactionPageResponse(
            content = result.content.map { it.toResponse() },
            page = result.number,
            size = result.size,
            totalElements = result.totalElements,
            totalPages = result.totalPages
        )
    }

    @Retryable(
        retryFor = [ObjectOptimisticLockingFailureException::class],
        maxAttempts = 3,
        backoff = Backoff(delay = 100, multiplier = 2.0)
    )
    @Transactional
    fun processCredit(transaction: Transaction): TransactionResponse {
        return creditMetricsService.recordProcessing(TransactionType.CREDITO) {
            doProcessCredit(transaction)
        }
    }

    @Retryable(
        retryFor = [ObjectOptimisticLockingFailureException::class],
        maxAttempts = 3,
        backoff = Backoff(delay = 100, multiplier = 2.0)
    )
    @Transactional
    fun processDebit(transaction: Transaction): TransactionResponse {
        return creditMetricsService.recordProcessing(TransactionType.DEBITO) {
            doProcessDebit(transaction)
        }
    }

    @Retryable(
        retryFor = [ObjectOptimisticLockingFailureException::class],
        maxAttempts = 3,
        backoff = Backoff(delay = 100, multiplier = 2.0)
    )
    @Transactional
    private fun doProcessCredit(transaction: Transaction): TransactionResponse {
        val account = partnerAccountService.getAccountForUpdate(transaction.partnerId)
        account.balance = account.balance.add(transaction.amount)
        partnerAccountService.touchAccount(account)
        partnerAccountRepository.save(account)
        partnerAccountService.evictBalanceCache(transaction.partnerId)

        transaction.status = TransactionStatus.CONCLUIDA
        transaction.updatedAt = Instant.now()
        val saved = transactionRepository.save(transaction)

        log.info(
            "credit_processed transactionId={} partnerId={} amount={}",
            saved.id, saved.partnerId, saved.amount
        )

        notificationService.notifyIfSignificant(saved)
        creditMetricsService.recordTransaction(TransactionType.CREDITO, TransactionStatus.CONCLUIDA)
        return saved.toResponse()
    }

    @Transactional
    private fun doProcessDebit(transaction: Transaction): TransactionResponse {
        val account = partnerAccountService.getAccountForUpdate(transaction.partnerId)

        if (account.balance < transaction.amount) {
            transaction.status = TransactionStatus.FALHA
            transaction.failureReason = "Saldo insuficiente"
            transaction.updatedAt = Instant.now()
            val failed = transactionRepository.save(transaction)
            log.warn(
                "debit_failed_insufficient_balance transactionId={} partnerId={}",
                failed.id, failed.partnerId
            )
            creditMetricsService.recordTransaction(TransactionType.DEBITO, TransactionStatus.FALHA)
            throw InsufficientBalanceException(
                transaction.partnerId.toString(),
                transaction.amount.toPlainString(),
                account.balance.toPlainString()
            )
        }

        account.balance = account.balance.subtract(transaction.amount)
        partnerAccountService.touchAccount(account)
        partnerAccountRepository.save(account)
        partnerAccountService.evictBalanceCache(transaction.partnerId)

        transaction.status = TransactionStatus.CONCLUIDA
        transaction.updatedAt = Instant.now()
        val saved = transactionRepository.save(transaction)

        log.info(
            "debit_processed transactionId={} partnerId={} amount={}",
            saved.id, saved.partnerId, saved.amount
        )

        notificationService.notifyIfSignificant(saved)
        creditMetricsService.recordTransaction(TransactionType.DEBITO, TransactionStatus.CONCLUIDA)
        return saved.toResponse()
    }

    @Transactional
    fun reconcilePendingTransaction(transaction: Transaction): TransactionResponse {
        if (transaction.status != TransactionStatus.PENDENTE) {
            return transaction.toResponse()
        }

        return when (transaction.type) {
            TransactionType.CREDITO -> processCredit(transaction)
            TransactionType.DEBITO -> {
                try {
                    processDebit(transaction)
                } catch (_: InsufficientBalanceException) {
                    transactionRepository.findById(transaction.id).orElseThrow().toResponse()
                }
            }
        }
    }

    private fun Transaction.toResponse() = TransactionResponse(
        id = id,
        partnerId = partnerId,
        type = type,
        amount = amount,
        description = description,
        status = status,
        createdAt = createdAt,
        updatedAt = updatedAt,
        failureReason = failureReason
    )
}
