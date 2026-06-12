package com.vps.gestaopedidos.controller;

import com.vps.gestaopedidos.dto.response.PartnerResponse;
import com.vps.gestaopedidos.mapper.OrderMapper;
import com.vps.gestaopedidos.service.PartnerCreditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/partners")
@Tag(name = "Parceiros", description = "Consulta de parceiros e crédito disponível")
public class PartnerController {

    private final PartnerCreditService partnerCreditService;
    private final OrderMapper orderMapper;

    public PartnerController(PartnerCreditService partnerCreditService, OrderMapper orderMapper) {
        this.partnerCreditService = partnerCreditService;
        this.orderMapper = orderMapper;
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consultar parceiro por ID")
    public PartnerResponse findById(@PathVariable UUID id) {
        return orderMapper.toResponse(partnerCreditService.findPartner(id));
    }
}
