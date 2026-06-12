package com.vpsconsulting.creditos.service

import com.vpsconsulting.creditos.domain.TransactionStatus
import com.vpsconsulting.creditos.repository.TransactionRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.data.domain.PageRequest
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.time.Instant
import java.time.temporal.ChronoUnit

@Service
class ReconciliationService(
    private val transactionRepository: TransactionRepository,
    private val creditService: CreditService,
    @Value("\${app.reconciliation.pending-threshold-seconds:30}") private val pendingThresholdSeconds: Long,
    @Value("\${app.reconciliation.batch-size:50}") private val batchSize: Int
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedDelayString = "\${app.reconciliation.interval-ms:60000}")
    fun reconcilePendingTransactions() {
        val threshold = Instant.now().minus(pendingThresholdSeconds, ChronoUnit.SECONDS)
        val pending = transactionRepository.findStalePendingTransactions(
            status = TransactionStatus.PENDENTE,
            threshold = threshold,
            pageable = PageRequest.of(0, batchSize)
        )

        if (pending.isEmpty()) {
            return
        }

        log.info("reconciliation_started count={}", pending.size)

        pending.forEach { transaction ->
            try {
                creditService.reconcilePendingTransaction(transaction)
                log.info("reconciliation_resolved transactionId={}", transaction.id)
            } catch (ex: Exception) {
                log.error("reconciliation_failed transactionId={}", transaction.id, ex)
            }
        }
    }
}
