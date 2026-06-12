package com.vpsconsulting.creditos.exception

import com.vpsconsulting.creditos.dto.CreditRequest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.springframework.core.MethodParameter
import org.springframework.http.HttpStatus
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.validation.BeanPropertyBindingResult
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingRequestHeaderException
import java.math.BigDecimal

class GlobalExceptionHandlerTest {

    private lateinit var handler: GlobalExceptionHandler
    private lateinit var request: MockHttpServletRequest

    @BeforeEach
    fun setUp() {
        handler = GlobalExceptionHandler()
        request = MockHttpServletRequest("GET", "/api/v1/test")
    }

    @Test
    fun `deve tratar BusinessException`() {
        val response = handler.handleBusinessException(
            InsufficientBalanceException("p1", "100", "50"),
            request
        )

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.statusCode)
        assertTrue(response.body!!.message.contains("Saldo insuficiente"))
    }

    @Test
    fun `deve tratar PartnerNotFoundException`() {
        val response = handler.handleBusinessException(
            PartnerNotFoundException("partner-xyz"),
            request
        )

        assertEquals(HttpStatus.NOT_FOUND, response.statusCode)
        assertTrue(response.body!!.message.contains("partner-xyz"))
    }

    @Test
    fun `deve tratar MissingRequestHeaderException`() {
        val methodParameter = mock(MethodParameter::class.java)
        val response = handler.handleMissingHeader(
            MissingRequestHeaderException("Idempotency-Key", methodParameter),
            request
        )

        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
        assertTrue(response.body!!.message.contains("Idempotency-Key"))
    }

    @Test
    fun `deve tratar MethodArgumentNotValidException`() {
        val creditRequest = CreditRequest(BigDecimal("-1.00"), "invalido")
        val bindingResult = BeanPropertyBindingResult(creditRequest, "creditRequest")
        bindingResult.rejectValue("amount", "Min", "must be greater than 0")
        val methodParameter = mock(MethodParameter::class.java)
        val exception = MethodArgumentNotValidException(methodParameter, bindingResult)

        val response = handler.handleValidationException(exception, request)

        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
        assertTrue(response.body!!.message.contains("amount"))
    }

    @Test
    fun `deve tratar ObjectOptimisticLockingFailureException`() {
        val response = handler.handleOptimisticLock(
            ObjectOptimisticLockingFailureException(Object::class.java, "id"),
            request
        )

        assertEquals(HttpStatus.CONFLICT, response.statusCode)
        assertTrue(response.body!!.message.contains("concorrência"))
    }

    @Test
    fun `deve tratar Exception generica`() {
        val response = handler.handleGenericException(RuntimeException("boom"), request)

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.statusCode)
        assertEquals("Erro interno do servidor", response.body!!.message)
    }
}
