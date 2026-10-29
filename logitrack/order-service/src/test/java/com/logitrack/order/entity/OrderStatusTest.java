package com.logitrack.order.entity;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class OrderStatusTest {

    @ParameterizedTest(name = "{0} -> {1} allowed")
    @CsvSource({
            "CRIADO, COLETADO",
            "CRIADO, CANCELADO",
            "COLETADO, EM_ROTA",
            "EM_ROTA, ENTREGUE"
    })
    void allowsTheDocumentedTransitions(OrderStatus from, OrderStatus to) {
        assertThat(from.canTransitionTo(to)).isTrue();
    }

    @ParameterizedTest(name = "{0} -> {1} rejected")
    @CsvSource({
            "CRIADO, CRIADO",
            "CRIADO, EM_ROTA",
            "CRIADO, ENTREGUE",
            "COLETADO, CRIADO",
            "COLETADO, COLETADO",
            "COLETADO, ENTREGUE",
            "COLETADO, CANCELADO",
            "EM_ROTA, CRIADO",
            "EM_ROTA, COLETADO",
            "EM_ROTA, CANCELADO",
            "EM_ROTA, EM_ROTA"
    })
    void rejectsEveryOtherTransition(OrderStatus from, OrderStatus to) {
        assertThat(from.canTransitionTo(to)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"ENTREGUE", "CANCELADO"})
    void terminalStatusesCannotMoveAnywhere(OrderStatus terminal) {
        assertThat(terminal.isTerminal()).isTrue();
        for (OrderStatus next : OrderStatus.values()) {
            assertThat(terminal.canTransitionTo(next)).isFalse();
        }
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"CRIADO", "COLETADO", "EM_ROTA"})
    void openStatusesAreNotTerminal(OrderStatus open) {
        assertThat(open.isTerminal()).isFalse();
    }
}
