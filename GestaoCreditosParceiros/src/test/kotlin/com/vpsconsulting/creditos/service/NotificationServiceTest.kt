package com.vpsconsulting.creditos.service

import com.vpsconsulting.creditos.domain.Transaction
import com.vpsconsulting.creditos.domain.TransactionStatus
import com.vpsconsulting.creditos.domain.TransactionType
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.amqp.rabbit.core.RabbitTemplate
import java.math.BigDecimal
import java.util.UUID

@ExtendWith(MockitoExtension::class)
class NotificationServiceTest {

    @Mock
    private lateinit var rabbitTemplate: RabbitTemplate

    private lateinit var notificationService: NotificationService

    @BeforeEach
    fun setUp() {
        notificationService = NotificationService(
            rabbitTemplate = rabbitTemplate,
            significantThreshold = BigDecimal("1000.00"),
            exchange = "creditos.exchange",
            routingKey = "creditos.notifications"
        )
    }

    @Test
    fun `notifyIfSignificant nao deve enviar abaixo do threshold`() {
        notificationService.notifyIfSignificant(sampleTransaction(BigDecimal("500.00")))

        verify(rabbitTemplate, never()).convertAndSend(
            eq("creditos.exchange"),
            eq("creditos.notifications"),
            org.mockito.kotlin.any<Map<String, Any>>()
        )
    }

    @Test
    fun `notifyIfSignificant deve enviar acima do threshold`() {
        notificationService.notifyIfSignificant(sampleTransaction(BigDecimal("1500.00")))

        verify(rabbitTemplate).convertAndSend(
            eq("creditos.exchange"),
            eq("creditos.notifications"),
            org.mockito.kotlin.any<Map<String, Any>>()
        )
    }

    @Test
    fun `sendNotification deve publicar payload no RabbitMQ`() {
        val transaction = sampleTransaction(BigDecimal("2000.00"))

        notificationService.sendNotification(transaction)

        verify(rabbitTemplate).convertAndSend(
            eq("creditos.exchange"),
            eq("creditos.notifications"),
            org.mockito.kotlin.any<Map<String, Any>>()
        )
    }

    @Test
    fun `recoverSendNotification deve registrar falha sem propagar excecao`() {
        val transaction = sampleTransaction(BigDecimal("2000.00"))

        assertDoesNotThrow {
            notificationService.recoverSendNotification(RuntimeException("rabbit down"), transaction)
        }
    }

    private fun sampleTransaction(amount: BigDecimal) = Transaction(
        partnerId = UUID.randomUUID(),
        type = TransactionType.CREDITO,
        amount = amount,
        description = "notificacao teste",
        status = TransactionStatus.CONCLUIDA,
        idempotencyKey = "notify-key-001234"
    )
}
