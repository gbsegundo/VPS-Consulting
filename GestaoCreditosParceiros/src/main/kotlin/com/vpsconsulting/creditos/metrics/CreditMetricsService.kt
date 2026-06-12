package com.vpsconsulting.creditos.metrics

import com.vpsconsulting.creditos.domain.TransactionStatus
import com.vpsconsulting.creditos.domain.TransactionType
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.stereotype.Service

@Service
class CreditMetricsService(
    private val meterRegistry: MeterRegistry
) {

    fun recordTransaction(type: TransactionType, status: TransactionStatus) {
        meterRegistry.counter(
            "creditos.transactions.total",
            "type", type.name,
            "status", status.name
        ).increment()
    }

    fun <T> recordProcessing(type: TransactionType, block: () -> T): T {
        val timer = meterRegistry.timer("creditos.transaction.processing.duration", "type", type.name)
        return timer.recordCallable(block)!!
    }
}
