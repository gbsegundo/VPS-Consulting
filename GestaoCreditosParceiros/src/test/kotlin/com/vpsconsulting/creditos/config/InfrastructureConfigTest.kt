package com.vpsconsulting.creditos.config

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.springframework.data.redis.connection.RedisConnectionFactory

class InfrastructureConfigTest {

    @Test
    fun `RabbitMqConfig deve criar exchange queue e binding`() {
        val config = RabbitMqConfig(
            exchangeName = "test.exchange",
            queueName = "test.queue",
            routingKey = "test.route"
        )

        val exchange = config.creditExchange()
        val queue = config.notificationQueue()
        val binding = config.notificationBinding(queue, exchange)

        assertEquals("test.exchange", exchange.name)
        assertEquals("test.queue", queue.name)
        assertEquals("test.route", binding.routingKey)
        assertNotNull(config.jsonMessageConverter())
    }

    @Test
    fun `RedisCacheConfig deve criar cache manager`() {
        val config = RedisCacheConfig(cacheTtlSeconds = 120)
        val connectionFactory = mock(RedisConnectionFactory::class.java)

        val cacheManager = config.cacheManager(connectionFactory)

        assertNotNull(cacheManager.getCache("partner-balance"))
    }
}
