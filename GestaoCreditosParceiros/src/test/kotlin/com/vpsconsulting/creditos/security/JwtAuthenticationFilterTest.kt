package com.vpsconsulting.creditos.security

import io.jsonwebtoken.Claims
import jakarta.servlet.FilterChain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.http.HttpHeaders
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.context.SecurityContextHolder

@ExtendWith(MockitoExtension::class)
class JwtAuthenticationFilterTest {

    @Mock
    private lateinit var jwtService: JwtService

    @Mock
    private lateinit var filterChain: FilterChain

    @Mock
    private lateinit var claims: Claims

    @InjectMocks
    private lateinit var filter: JwtAuthenticationFilter

    @AfterEach
    fun tearDown() {
        SecurityContextHolder.clearContext()
    }

    @Test
    fun `deve autenticar quando token JWT valido`() {
        val request = MockHttpServletRequest().apply {
            addHeader(HttpHeaders.AUTHORIZATION, "Bearer valid-token")
        }
        val response = MockHttpServletResponse()
        whenever(jwtService.validateToken("valid-token")).thenReturn(claims)
        whenever(claims.subject).thenReturn("partner-api")

        filter.doFilter(request, response, filterChain)

        assertNotNull(SecurityContextHolder.getContext().authentication)
        verify(filterChain).doFilter(request, response)
    }

    @Test
    fun `deve limpar contexto quando token JWT invalido`() {
        val request = MockHttpServletRequest().apply {
            addHeader(HttpHeaders.AUTHORIZATION, "Bearer invalid-token")
        }
        val response = MockHttpServletResponse()
        whenever(jwtService.validateToken("invalid-token")).thenThrow(RuntimeException("invalid"))

        filter.doFilter(request, response, filterChain)

        assertNull(SecurityContextHolder.getContext().authentication)
        verify(filterChain).doFilter(request, response)
    }

    @Test
    fun `deve continuar sem autenticacao quando header ausente`() {
        val request = MockHttpServletRequest()
        val response = MockHttpServletResponse()

        filter.doFilter(request, response, filterChain)

        assertNull(SecurityContextHolder.getContext().authentication)
        verify(filterChain).doFilter(request, response)
    }
}
