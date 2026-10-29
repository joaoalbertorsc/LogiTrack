CREATE TABLE orders (
    id                UUID          PRIMARY KEY,
    customer_id       UUID          NOT NULL,
    courier_id        UUID,
    description       VARCHAR(500)  NOT NULL,
    pickup_address    VARCHAR(300)  NOT NULL,
    delivery_address  VARCHAR(300)  NOT NULL,
    recipient_name    VARCHAR(120)  NOT NULL,
    status            VARCHAR(20)   NOT NULL,
    version           BIGINT        NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ   NOT NULL,
    updated_at        TIMESTAMPTZ   NOT NULL,
    CONSTRAINT chk_orders_status CHECK (status IN ('CRIADO', 'COLETADO', 'EM_ROTA', 'ENTREGUE', 'CANCELADO'))
);

CREATE INDEX idx_orders_customer_id ON orders (customer_id);
CREATE INDEX idx_orders_courier_id ON orders (courier_id);
CREATE INDEX idx_orders_status ON orders (status);
