package com.vpsconsulting.creditos.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "app.security")
data class AppSecurityProperties(
    val jwtSecret: String = "change-me-in-production-use-at-least-32-chars!!",
    val jwtExpirationMs: Long = 3_600_000,
    val clients: Map<String, String> = mapOf(
        "partner-api" to "partner-secret",
        "admin-api" to "admin-secret"
    )
)
