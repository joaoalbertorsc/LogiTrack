package com.logitrack.order.entity;

/**
 * Order lifecycle. The happy path is CRIADO -> COLETADO -> EM_ROTA -> ENTREGUE; an order can only be
 * cancelled while it is still CRIADO. ENTREGUE and CANCELADO are terminal.
 */
public enum OrderStatus {
    CRIADO,
    COLETADO,
    EM_ROTA,
    ENTREGUE,
    CANCELADO;

    public boolean canTransitionTo(OrderStatus next) {
        return switch (this) {
            case CRIADO -> next == COLETADO || next == CANCELADO;
            case COLETADO -> next == EM_ROTA;
            case EM_ROTA -> next == ENTREGUE;
            case ENTREGUE, CANCELADO -> false;
        };
    }

    public boolean isTerminal() {
        return this == ENTREGUE || this == CANCELADO;
    }
}
