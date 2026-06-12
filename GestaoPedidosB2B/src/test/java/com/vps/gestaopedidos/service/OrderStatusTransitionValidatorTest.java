package com.vps.gestaopedidos.service;

import com.vps.gestaopedidos.domain.enums.OrderStatus;
import com.vps.gestaopedidos.exception.InvalidOrderStatusTransitionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderStatusTransitionValidatorTest {

    private OrderStatusTransitionValidator validator;

    @BeforeEach
    void setUp() {
        validator = new OrderStatusTransitionValidator();
    }

    @ParameterizedTest
    @CsvSource({
            "PENDENTE, APROVADO",
            "PENDENTE, CANCELADO",
            "APROVADO, EM_PROCESSAMENTO",
            "EM_PROCESSAMENTO, ENVIADO",
            "ENVIADO, ENTREGUE"
    })
    @DisplayName("Deve permitir transições válidas")
    void shouldAllowValidTransitions(OrderStatus from, OrderStatus to) {
        assertThatCode(() -> validator.validate(from, to)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Deve rejeitar transição de ENTREGUE para CANCELADO")
    void shouldRejectInvalidTransition() {
        assertThatThrownBy(() -> validator.validate(OrderStatus.ENTREGUE, OrderStatus.CANCELADO))
                .isInstanceOf(InvalidOrderStatusTransitionException.class);
    }

    @Test
    @DisplayName("Deve identificar status com crédito debitado")
    void shouldIdentifyCreditDebitedStatus() {
        assertThat(validator.isCreditDebitedStatus(com.vps.gestaopedidos.domain.enums.OrderStatus.APROVADO)).isTrue();
        assertThat(validator.isCreditDebitedStatus(com.vps.gestaopedidos.domain.enums.OrderStatus.PENDENTE)).isFalse();
        assertThat(validator.isCreditDebitedStatus(com.vps.gestaopedidos.domain.enums.OrderStatus.CANCELADO)).isFalse();
    }
}
