package com.vpsconsulting.creditos.security

import com.fasterxml.jackson.databind.ObjectMapper
import com.vpsconsulting.creditos.dto.ErrorResponse
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.AuthenticationException
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.access.AccessDeniedHandler
import org.springframework.stereotype.Component

@Component
class JsonAuthenticationEntryPoint(
    private val objectMapper: ObjectMapper
) : AuthenticationEntryPoint {

    override fun commence(
        request: HttpServletRequest,
        response: HttpServletResponse,
        authException: AuthenticationException
    ) {
        writeError(response, request, HttpStatus.UNAUTHORIZED, "Autenticação necessária. Use Bearer JWT.")
    }

    fun handleAccessDenied(
        request: HttpServletRequest,
        response: HttpServletResponse,
        accessDeniedException: AccessDeniedException
    ) {
        writeError(response, request, HttpStatus.FORBIDDEN, "Acesso negado.")
    }

    private fun writeError(
        response: HttpServletResponse,
        request: HttpServletRequest,
        status: HttpStatus,
        message: String
    ) {
        response.status = status.value()
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        objectMapper.writeValue(
            response.outputStream,
            ErrorResponse(
                status = status.value(),
                error = status.reasonPhrase,
                message = message,
                path = request.requestURI
            )
        )
    }
}

@Component
class JsonAccessDeniedHandler(
    private val authenticationEntryPoint: JsonAuthenticationEntryPoint
) : AccessDeniedHandler {

    override fun handle(
        request: HttpServletRequest,
        response: HttpServletResponse,
        accessDeniedException: AccessDeniedException
    ) {
        authenticationEntryPoint.handleAccessDenied(request, response, accessDeniedException)
    }
}
