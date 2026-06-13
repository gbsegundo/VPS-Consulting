package com.vps.gestaopedidos.service;

import com.vps.gestaopedidos.domain.model.Partner;
import com.vps.gestaopedidos.exception.InsufficientCreditException;
import com.vps.gestaopedidos.exception.ResourceNotFoundException;
import com.vps.gestaopedidos.repository.PartnerRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PartnerCreditServiceTest {

    private static final UUID PARTNER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Mock
    private PartnerRepository partnerRepository;

    @InjectMocks
    private PartnerCreditService partnerCreditService;

    @Test
    @DisplayName("Deve encontrar parceiro por ID")
    void shouldFindPartner() {
        Partner partner = buildPartner("50000.00", "0.00");
        when(partnerRepository.findById(PARTNER_ID)).thenReturn(Optional.of(partner));

        Partner result = partnerCreditService.findPartner(PARTNER_ID);

        assertThat(result.getName()).isEqualTo("Parceiro Alpha");
    }

    @Test
    @DisplayName("Deve falhar ao buscar parceiro inexistente")
    void shouldFailWhenPartnerNotFound() {
        when(partnerRepository.findById(PARTNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> partnerCreditService.findPartner(PARTNER_ID))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Deve validar crédito disponível com lock pessimista")
    void shouldValidateAvailableCredit() {
        Partner partner = buildPartner("50000.00", "1000.00");
        when(partnerRepository.findByIdForUpdate(PARTNER_ID)).thenReturn(Optional.of(partner));

        partnerCreditService.validateAvailableCredit(PARTNER_ID, new BigDecimal("1000.00"));
    }

    @Test
    @DisplayName("Deve falhar validação com crédito insuficiente")
    void shouldFailValidationWithInsufficientCredit() {
        Partner partner = buildPartner("50000.00", "49900.00");
        when(partnerRepository.findByIdForUpdate(PARTNER_ID)).thenReturn(Optional.of(partner));

        assertThatThrownBy(() -> partnerCreditService.validateAvailableCredit(PARTNER_ID, new BigDecimal("200.00")))
                .isInstanceOf(InsufficientCreditException.class);
    }

    @Test
    @DisplayName("Deve falhar validação quando parceiro não existe")
    void shouldFailValidationWhenPartnerNotFound() {
        when(partnerRepository.findByIdForUpdate(PARTNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> partnerCreditService.validateAvailableCredit(PARTNER_ID, new BigDecimal("100.00")))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void shouldDebitCredit() {
        Partner partner = buildPartner("50000.00", "0.00");
        when(partnerRepository.findByIdForUpdate(PARTNER_ID)).thenReturn(Optional.of(partner));
        when(partnerRepository.save(any(Partner.class))).thenAnswer(invocation -> invocation.getArgument(0));

        partnerCreditService.debitCredit(PARTNER_ID, new BigDecimal("1500.00"));

        assertThat(partner.getCreditUsed()).isEqualByComparingTo("1500.00");
        verify(partnerRepository).save(partner);
    }

    @Test
    @DisplayName("Deve falhar débito com crédito insuficiente")
    void shouldFailDebitWithInsufficientCredit() {
        Partner partner = buildPartner("50000.00", "49500.00");
        when(partnerRepository.findByIdForUpdate(PARTNER_ID)).thenReturn(Optional.of(partner));

        assertThatThrownBy(() -> partnerCreditService.debitCredit(PARTNER_ID, new BigDecimal("1000.00")))
                .isInstanceOf(InsufficientCreditException.class);
    }

    @Test
    @DisplayName("Deve restaurar crédito do parceiro")
    void shouldRestoreCredit() {
        Partner partner = buildPartner("50000.00", "2000.00");
        when(partnerRepository.findByIdForUpdate(PARTNER_ID)).thenReturn(Optional.of(partner));
        when(partnerRepository.save(any(Partner.class))).thenAnswer(invocation -> invocation.getArgument(0));

        partnerCreditService.restoreCredit(PARTNER_ID, new BigDecimal("500.00"));

        assertThat(partner.getCreditUsed()).isEqualByComparingTo("1500.00");
    }

    @Test
    @DisplayName("Deve falhar débito quando parceiro não existe")
    void shouldFailDebitWhenPartnerNotFound() {
        when(partnerRepository.findByIdForUpdate(PARTNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> partnerCreditService.debitCredit(PARTNER_ID, new BigDecimal("100.00")))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Deve falhar restauração quando parceiro não existe")
    void shouldFailRestoreWhenPartnerNotFound() {
        when(partnerRepository.findByIdForUpdate(PARTNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> partnerCreditService.restoreCredit(PARTNER_ID, new BigDecimal("100.00")))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private Partner buildPartner(String limit, String used) {
        Partner partner = new Partner();
        partner.setId(PARTNER_ID);
        partner.setName("Parceiro Alpha");
        partner.setCreditLimit(new BigDecimal(limit));
        partner.setCreditUsed(new BigDecimal(used));
        return partner;
    }
}
