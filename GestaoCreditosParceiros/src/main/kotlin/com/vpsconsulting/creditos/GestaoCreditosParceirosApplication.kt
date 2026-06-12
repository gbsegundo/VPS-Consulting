package com.vpsconsulting.creditos

import com.vpsconsulting.creditos.config.AppSecurityProperties
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.runApplication
import org.springframework.cache.annotation.EnableCaching
import org.springframework.retry.annotation.EnableRetry
import org.springframework.scheduling.annotation.EnableScheduling

@SpringBootApplication
@EnableConfigurationProperties(AppSecurityProperties::class)
@EnableCaching
@EnableRetry
@EnableScheduling
class GestaoCreditosParceirosApplication

fun main(args: Array<String>) {
    runApplication<GestaoCreditosParceirosApplication>(*args)
}
