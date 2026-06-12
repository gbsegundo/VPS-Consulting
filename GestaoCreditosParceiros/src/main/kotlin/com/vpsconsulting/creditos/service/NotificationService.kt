package com.vpsconsulting.creditos.service

import com.vpsconsulting.creditos.domain.Transaction
import com.vpsconsulting.creditos.domain.TransactionType
import org.slf4j.LoggerFactory
import org.springframework.amqp.rabbit.core.RabbitTemplate
import org.springframework.beans.factory.annotation.Value
import org.springframework.retry.annotation.Backoff
import org.springframework.retry.annotation.Recover
import org.springframework.retry.annotation.Retryable
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.time.Instant

@Service
class NotificationService(
    private val rabbitTemplate: RabbitTemplate,
    @Value("\${app.notification.significant-threshold:1000.00}") private val significantThreshold: BigDecimal,
    @Value("\${app.rabbitmq.exchange:creditos.exchange}") private val exchange: String,
    @Value("\${app.rabbitmq.routing-key:creditos.notifications}") private val routingKey: String
) {

    private val log = LoggerFactory.getLogger(javaClass)

    fun notifyIfSignificant(transaction: Transaction) {
        if (transaction.amount >= significantThreshold) {
            sendNotification(transaction)
        }
    }

    @Retryable(
        retryFor = [Exception::class],
        maxAttempts = 3,
        backoff = Backoff(delay = 500, multiplier = 2.0)
    )
    fun sendNotification(transaction: Transaction) {
        val payload = mapOf(
            "transactionId" to transaction.id.toString(),
            "partnerId" to transaction.partnerId.toString(),
            "type" to transaction.type.name,
            "amount" to transaction.amount,
            "description" to transaction.description,
            "status" to transaction.status.name,
            "timestamp" to Instant.now().toString()
        )

        rabbitTemplate.convertAndSend(exchange, routingKey, payload)
        log.info(
            "notification_sent transactionId={} partnerId={} amount={}",
            transaction.id, transaction.partnerId, transaction.amount
        )
    }

    @Recover
    fun recoverSendNotification(ex: Exception, transaction: Transaction) {
        log.error(
            "notification_failed transactionId={} partnerId={} error={}",
            transaction.id, transaction.partnerId, ex.message
        )
    }
}
