package com.vpsconsulting.creditos.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank

@Schema(description = "Requisição de autenticação OAuth2-style (client credentials)")
data class TokenRequest(
    @field:NotBlank
    @Schema(description = "Identificador do cliente API", example = "partner-api")
    val clientId: String,

    @field:NotBlank
    @Schema(description = "Segredo do cliente API", example = "partner-secret")
    val clientSecret: String
)

@Schema(description = "Resposta com token JWT")
data class TokenResponse(
    @Schema(description = "Token JWT de acesso")
    val accessToken: String,

    @Schema(description = "Tipo do token", example = "Bearer")
    val tokenType: String = "Bearer",

    @Schema(description = "Tempo de expiração em segundos", example = "3600")
    val expiresIn: Long
)
