package com.vpsconsulting.creditos.metrics

import com.vpsconsulting.creditos.domain.TransactionStatus
import com.vpsconsulting.creditos.domain.TransactionType
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CreditMetricsServiceTest {

    private val registry = SimpleMeterRegistry()
    private val metrics = CreditMetricsService(registry)

    @Test
    fun `deve incrementar contador de transacoes por tipo e status`() {
        metrics.recordTransaction(TransactionType.CREDITO, TransactionStatus.CONCLUIDA)
        metrics.recordTransaction(TransactionType.DEBITO, TransactionStatus.FALHA)

        assertEquals(
            1.0,
            registry.get("creditos.transactions.total")
                .tag("type", "CREDITO")
                .tag("status", "CONCLUIDA")
                .counter()
                .count()
        )
        assertEquals(
            1.0,
            registry.get("creditos.transactions.total")
                .tag("type", "DEBITO")
                .tag("status", "FALHA")
                .counter()
                .count()
        )
    }

    @Test
    fun `deve registrar latencia de processamento`() {
        metrics.recordProcessing(TransactionType.CREDITO) {
            Thread.sleep(10)
            "ok"
        }

        val timer = registry.get("creditos.transaction.processing.duration")
            .tag("type", "CREDITO")
            .timer()

        assertEquals(1, timer.count())
    }
}
