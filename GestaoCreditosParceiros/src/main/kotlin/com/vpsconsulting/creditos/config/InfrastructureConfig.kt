package com.vpsconsulting.creditos.config

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.module.kotlin.kotlinModule
import com.vpsconsulting.creditos.dto.BalanceSnapshot
import org.springframework.amqp.core.Binding
import org.springframework.amqp.core.BindingBuilder
import org.springframework.amqp.core.DirectExchange
import org.springframework.amqp.core.Queue
import org.springframework.amqp.core.QueueBuilder
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter
import org.springframework.amqp.support.converter.MessageConverter
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.data.redis.cache.RedisCacheConfiguration
import org.springframework.data.redis.cache.RedisCacheManager
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer
import org.springframework.data.redis.serializer.RedisSerializationContext
import java.time.Duration

@Configuration
@Profile("!test & !security-it")
class RabbitMqConfig(
    @Value("\${app.rabbitmq.exchange:creditos.exchange}") private val exchangeName: String,
    @Value("\${app.rabbitmq.queue:creditos.notifications.queue}") private val queueName: String,
    @Value("\${app.rabbitmq.routing-key:creditos.notifications}") private val routingKey: String
) {

    @Bean
    fun creditExchange(): DirectExchange = DirectExchange(exchangeName, true, false)

    @Bean
    fun notificationQueue(): Queue = QueueBuilder.durable(queueName).build()

    @Bean
    fun notificationBinding(queue: Queue, exchange: DirectExchange): Binding =
        BindingBuilder.bind(queue).to(exchange).with(routingKey)

    @Bean
    fun jsonMessageConverter(): MessageConverter = Jackson2JsonMessageConverter()
}

@Configuration
@Profile("!test & !security-it")
class RedisCacheConfig(
    @Value("\${app.cache.ttl-seconds:60}") private val cacheTtlSeconds: Long
) {

    @Bean
    fun cacheManager(connectionFactory: RedisConnectionFactory): RedisCacheManager {
        val objectMapper = ObjectMapper()
            .registerModule(JavaTimeModule())
            .registerModule(kotlinModule())
        val serializer = Jackson2JsonRedisSerializer(objectMapper, BalanceSnapshot::class.java)

        val config = RedisCacheConfiguration.defaultCacheConfig()
            .entryTtl(Duration.ofSeconds(cacheTtlSeconds))
            .serializeValuesWith(
                RedisSerializationContext.SerializationPair.fromSerializer(serializer)
            )
            .disableCachingNullValues()

        return RedisCacheManager.builder(connectionFactory)
            .cacheDefaults(config)
            .build()
    }
}
