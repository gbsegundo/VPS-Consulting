package com.vpsconsulting.creditos.config

import org.springframework.amqp.rabbit.core.RabbitTemplate
import org.springframework.cache.CacheManager
import org.springframework.cache.concurrent.ConcurrentMapCacheManager
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Primary
import org.springframework.context.annotation.Profile
import org.mockito.Mockito.mock

@Configuration
@Profile("test | security-it")
class TestInfrastructureConfig {

    @Bean
    @Primary
    fun rabbitTemplate(): RabbitTemplate = mock(RabbitTemplate::class.java)

    @Bean
    fun cacheManager(): CacheManager = ConcurrentMapCacheManager("partner-balance")
}
