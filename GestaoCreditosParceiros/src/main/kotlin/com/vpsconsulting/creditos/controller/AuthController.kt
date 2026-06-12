package com.vpsconsulting.creditos.controller

import com.vpsconsulting.creditos.dto.TokenRequest
import com.vpsconsulting.creditos.dto.TokenResponse
import com.vpsconsulting.creditos.exception.BusinessException
import com.vpsconsulting.creditos.security.JwtService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirements
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Autenticação", description = "Obtenção de token JWT via client credentials")
class AuthController(
    private val jwtService: JwtService
) {

    @PostMapping("/token")
    @SecurityRequirements
    @Operation(
        summary = "Obter token JWT",
        description = "Autentica com clientId/clientSecret e retorna JWT Bearer para uso nos demais endpoints."
    )
    fun token(@Valid @RequestBody request: TokenRequest): TokenResponse {
        if (!jwtService.authenticate(request.clientId, request.clientSecret)) {
            throw BusinessException("Credenciais inválidas", HttpStatus.UNAUTHORIZED)
        }

        return TokenResponse(
            accessToken = jwtService.generateToken(request.clientId),
            expiresIn = jwtService.getExpirationSeconds()
        )
    }
}
