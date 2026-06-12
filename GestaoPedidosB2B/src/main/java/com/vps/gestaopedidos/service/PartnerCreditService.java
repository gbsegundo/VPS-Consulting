package com.vps.gestaopedidos.service;

import com.vps.gestaopedidos.domain.model.Partner;
import com.vps.gestaopedidos.exception.InsufficientCreditException;
import com.vps.gestaopedidos.exception.ResourceNotFoundException;
import com.vps.gestaopedidos.repository.PartnerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class PartnerCreditService {

    private static final Logger log = LoggerFactory.getLogger(PartnerCreditService.class);

    private final PartnerRepository partnerRepository;

    public PartnerCreditService(PartnerRepository partnerRepository) {
        this.partnerRepository = partnerRepository;
    }

    @Transactional(readOnly = true)
    public Partner findPartner(UUID partnerId) {
        return partnerRepository.findById(partnerId)
                .orElseThrow(() -> new ResourceNotFoundException("Parceiro não encontrado: " + partnerId));
    }

    @Transactional
    public void validateAvailableCredit(UUID partnerId, BigDecimal orderValue) {
        Partner partner = partnerRepository.findByIdForUpdate(partnerId)
                .orElseThrow(() -> new ResourceNotFoundException("Parceiro não encontrado: " + partnerId));

        if (!partner.hasSufficientCredit(orderValue)) {
            throw new InsufficientCreditException(String.format(
                    "Parceiro %s não possui crédito suficiente. Disponível: %s, necessário: %s",
                    partner.getName(),
                    partner.getAvailableCredit(),
                    orderValue));
        }
        log.debug("Crédito validado para parceiro {} - valor: {}", partnerId, orderValue);
    }

    @Transactional
    public void debitCredit(UUID partnerId, BigDecimal amount) {
        Partner partner = partnerRepository.findByIdForUpdate(partnerId)
                .orElseThrow(() -> new ResourceNotFoundException("Parceiro não encontrado: " + partnerId));

        if (!partner.hasSufficientCredit(amount)) {
            throw new InsufficientCreditException(String.format(
                    "Crédito insuficiente para débito. Disponível: %s, necessário: %s",
                    partner.getAvailableCredit(),
                    amount));
        }

        partner.debitCredit(amount);
        partnerRepository.save(partner);
        log.info("Crédito debitado - parceiro: {}, valor: {}, usado: {}/{}",
                partnerId, amount, partner.getCreditUsed(), partner.getCreditLimit());
    }

    @Transactional
    public void restoreCredit(UUID partnerId, BigDecimal amount) {
        Partner partner = partnerRepository.findByIdForUpdate(partnerId)
                .orElseThrow(() -> new ResourceNotFoundException("Parceiro não encontrado: " + partnerId));

        partner.restoreCredit(amount);
        partnerRepository.save(partner);
        log.info("Crédito restaurado - parceiro: {}, valor: {}, usado: {}/{}",
                partnerId, amount, partner.getCreditUsed(), partner.getCreditLimit());
    }
}
