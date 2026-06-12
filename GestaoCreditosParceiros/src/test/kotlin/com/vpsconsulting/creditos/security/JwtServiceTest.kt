package com.vpsconsulting.creditos.security

import com.vpsconsulting.creditos.config.AppSecurityProperties
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JwtServiceTest {

    private val properties = AppSecurityProperties(
        jwtSecret = "test-jwt-secret-key-with-32-chars-min",
        jwtExpirationMs = 3600000,
        clients = mapOf("partner-api" to "partner-secret")
    )
    private val jwtService = JwtService(properties)

    @Test
    fun `deve autenticar client credentials validas`() {
        assertTrue(jwtService.authenticate("partner-api", "partner-secret"))
        assertFalse(jwtService.authenticate("partner-api", "wrong"))
    }

    @Test
    fun `deve gerar e validar token JWT`() {
        val token = jwtService.generateToken("partner-api")
        assertNotNull(token)

        val claims = jwtService.validateToken(token)
        assertEquals("partner-api", claims.subject)
    }

    private fun assertEquals(expected: String, actual: String?) {
        org.junit.jupiter.api.Assertions.assertEquals(expected, actual)
    }
}
