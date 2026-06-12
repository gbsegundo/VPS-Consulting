package com.vpsconsulting.creditos.security

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.authentication.BadCredentialsException

class JsonAuthenticationEntryPointTest {

    private val objectMapper: ObjectMapper = jacksonObjectMapper().registerModule(JavaTimeModule())
    private val entryPoint = JsonAuthenticationEntryPoint(objectMapper)
    private val accessDeniedHandler = JsonAccessDeniedHandler(entryPoint)

    @Test
    fun `commence deve retornar 401 JSON`() {
        val request = MockHttpServletRequest("GET", "/api/v1/partners/1/balance")
        val response = MockHttpServletResponse()

        entryPoint.commence(request, response, BadCredentialsException("bad"))

        assertEquals(HttpStatus.UNAUTHORIZED.value(), response.status)
        val body = objectMapper.readTree(response.contentAsString)
        assertTrue(body.get("message").asText().contains("Bearer JWT"))
    }

    @Test
    fun `handleAccessDenied deve retornar 403 JSON`() {
        val request = MockHttpServletRequest("GET", "/actuator/prometheus")
        val response = MockHttpServletResponse()

        accessDeniedHandler.handle(request, response, AccessDeniedException("denied"))

        assertEquals(HttpStatus.FORBIDDEN.value(), response.status)
        val body = objectMapper.readTree(response.contentAsString)
        assertEquals("Acesso negado.", body.get("message").asText())
    }
}
