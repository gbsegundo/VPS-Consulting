package com.vpsconsulting.creditos.security

import com.vpsconsulting.creditos.config.AppSecurityProperties
import io.jsonwebtoken.Claims
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import org.springframework.stereotype.Service
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.Date
import javax.crypto.SecretKey

@Service
class JwtService(
    private val securityProperties: AppSecurityProperties
) {

    private val secretKey: SecretKey by lazy {
        Keys.hmacShaKeyFor(securityProperties.jwtSecret.toByteArray(StandardCharsets.UTF_8))
    }

    fun authenticate(clientId: String, clientSecret: String): Boolean {
        return securityProperties.clients[clientId] == clientSecret
    }

    fun generateToken(clientId: String): String {
        val now = Instant.now()
        val expiration = now.plusMillis(securityProperties.jwtExpirationMs)

        return Jwts.builder()
            .subject(clientId)
            .issuer("gestao-creditos-parceiros")
            .issuedAt(Date.from(now))
            .expiration(Date.from(expiration))
            .signWith(secretKey)
            .compact()
    }

    fun validateToken(token: String): Claims {
        return Jwts.parser()
            .verifyWith(secretKey)
            .build()
            .parseSignedClaims(token)
            .payload
    }

    fun getExpirationSeconds(): Long = securityProperties.jwtExpirationMs / 1000
}
