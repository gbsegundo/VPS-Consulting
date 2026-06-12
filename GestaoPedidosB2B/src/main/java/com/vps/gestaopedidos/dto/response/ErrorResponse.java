package com.vps.gestaopedidos.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Resposta padrão de erro da API")
public record ErrorResponse(

        @Schema(description = "Timestamp do erro")
        Instant timestamp,

        @Schema(description = "Código HTTP")
        int status,

        @Schema(description = "Tipo do erro")
        String error,

        @Schema(description = "Mensagem descritiva")
        String message,

        @Schema(description = "Caminho da requisição")
        String path
) {}
