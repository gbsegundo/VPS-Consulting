package com.vpsconsulting.creditos.messaging

import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Test

class NotificationConsumerTest {

    private val consumer = NotificationConsumer()

    @Test
    fun `handleNotification deve processar payload sem erro`() {
        val payload = mapOf(
            "transactionId" to "tx-123",
            "partnerId" to "partner-456",
            "type" to "CREDITO",
            "amount" to 2000.0,
            "status" to "CONCLUIDA",
            "description" to "Teste consumer"
        )

        assertDoesNotThrow {
            consumer.handleNotification(payload)
        }
    }
}
