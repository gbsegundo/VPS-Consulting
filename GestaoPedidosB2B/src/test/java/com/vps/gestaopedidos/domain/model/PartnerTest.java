package com.vps.gestaopedidos.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PartnerTest {

    @Test
    @DisplayName("Deve calcular crédito disponível corretamente")
    void shouldCalculateAvailableCredit() {
        Partner partner = new Partner();
        partner.setCreditLimit(new BigDecimal("10000.00"));
        partner.setCreditUsed(new BigDecimal("2500.00"));

        assertThat(partner.getAvailableCredit()).isEqualByComparingTo("7500.00");
        assertThat(partner.hasSufficientCredit(new BigDecimal("7500.00"))).isTrue();
        assertThat(partner.hasSufficientCredit(new BigDecimal("7500.01"))).isFalse();
    }

    @Test
    @DisplayName("Deve debitar crédito quando disponível")
    void shouldDebitCredit() {
        Partner partner = buildPartner("10000.00", "2000.00");

        partner.debitCredit(new BigDecimal("3000.00"));

        assertThat(partner.getCreditUsed()).isEqualByComparingTo("5000.00");
    }

    @Test
    @DisplayName("Deve falhar ao debitar crédito insuficiente")
    void shouldFailDebitWhenInsufficient() {
        Partner partner = buildPartner("10000.00", "9500.00");

        assertThatThrownBy(() -> partner.debitCredit(new BigDecimal("1000.00")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("Deve restaurar crédito sem ficar negativo")
    void shouldRestoreCreditWithoutGoingNegative() {
        Partner partner = buildPartner("10000.00", "5000.00");

        partner.restoreCredit(new BigDecimal("6000.00"));

        assertThat(partner.getCreditUsed()).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("Deve definir timestamps no PrePersist")
    void shouldSetTimestampsOnCreate() throws Exception {
        Partner partner = new Partner();
        invokeLifecycleCallback(partner, "onCreate");

        assertThat(partner.getCreatedAt()).isNotNull();
        assertThat(partner.getUpdatedAt()).isNotNull();
        assertThat(partner.getCreatedAt()).isEqualTo(partner.getUpdatedAt());
    }

    @Test
    @DisplayName("Deve atualizar timestamp no PreUpdate")
    void shouldUpdateTimestampOnUpdate() throws Exception {
        Partner partner = new Partner();
        invokeLifecycleCallback(partner, "onCreate");

        Instant createdAt = partner.getCreatedAt();
        Thread.sleep(5);
        invokeLifecycleCallback(partner, "onUpdate");

        assertThat(partner.getUpdatedAt()).isAfterOrEqualTo(createdAt);
    }

    @Test
    @DisplayName("Deve expor getters e setters")
    void shouldExposeAccessors() {
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();

        Partner partner = new Partner();
        partner.setId(id);
        partner.setName("Parceiro Teste");
        partner.setCreditLimit(new BigDecimal("30000.00"));
        partner.setCreditUsed(new BigDecimal("1000.00"));
        partner.setVersion(2L);
        partner.setCreatedAt(now);
        partner.setUpdatedAt(now);

        assertThat(partner.getId()).isEqualTo(id);
        assertThat(partner.getName()).isEqualTo("Parceiro Teste");
        assertThat(partner.getCreditLimit()).isEqualByComparingTo("30000.00");
        assertThat(partner.getCreditUsed()).isEqualByComparingTo("1000.00");
        assertThat(partner.getVersion()).isEqualTo(2L);
        assertThat(partner.getCreatedAt()).isEqualTo(now);
        assertThat(partner.getUpdatedAt()).isEqualTo(now);
    }

    @Test
    @DisplayName("Deve iniciar com crédito usado zero por padrão")
    void shouldDefaultCreditUsedToZero() {
        Partner partner = new Partner();
        partner.setCreditLimit(new BigDecimal("1000.00"));

        assertThat(partner.getCreditUsed()).isEqualByComparingTo("0.00");
    }

    private Partner buildPartner(String limit, String used) {
        Partner partner = new Partner();
        partner.setCreditLimit(new BigDecimal(limit));
        partner.setCreditUsed(new BigDecimal(used));
        return partner;
    }

    private void invokeLifecycleCallback(Partner partner, String methodName) throws Exception {
        Method method = Partner.class.getDeclaredMethod(methodName);
        method.setAccessible(true);
        method.invoke(partner);
    }
}
