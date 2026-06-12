package com.vps.gestaopedidos.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "Resposta com dados do parceiro")
public record PartnerResponse(

        UUID id,
        String name,
        BigDecimal creditLimit,
        BigDecimal creditUsed,
        BigDecimal availableCredit,
        Instant createdAt,
        Instant updatedAt
) {}
