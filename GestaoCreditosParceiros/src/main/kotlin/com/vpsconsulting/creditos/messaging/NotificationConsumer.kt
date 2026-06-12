package com.vpsconsulting.creditos.messaging

import org.slf4j.LoggerFactory
import org.springframework.amqp.rabbit.annotation.RabbitListener
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component

@Component
@Profile("!test & !security-it")
class NotificationConsumer {

    private val log = LoggerFactory.getLogger(javaClass)

    @RabbitListener(queues = ["\${app.rabbitmq.queue}"])
    fun handleNotification(payload: Map<String, Any?>) {
        log.info(
            "notification_received transactionId={} partnerId={} type={} amount={} status={} description={}",
            payload["transactionId"],
            payload["partnerId"],
            payload["type"],
            payload["amount"],
            payload["status"],
            payload["description"]
        )
    }
}
