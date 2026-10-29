CREATE TABLE couriers (
    id                 UUID          PRIMARY KEY,
    name               VARCHAR(120)  NOT NULL,
    status             VARCHAR(20)   NOT NULL,
    active_deliveries  INTEGER       NOT NULL DEFAULT 0,
    last_assigned_at   TIMESTAMPTZ   NOT NULL,
    version            BIGINT        NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ   NOT NULL,
    CONSTRAINT chk_couriers_status CHECK (status IN ('AVAILABLE', 'UNAVAILABLE')),
    CONSTRAINT chk_couriers_active CHECK (active_deliveries >= 0)
);

CREATE TABLE deliveries (
    id                UUID          PRIMARY KEY,
    order_id          UUID          NOT NULL UNIQUE,
    customer_id       UUID,
    courier_id        UUID          REFERENCES couriers (id),
    pickup_address    VARCHAR(300),
    delivery_address  VARCHAR(300),
    status            VARCHAR(30)   NOT NULL,
    created_at        TIMESTAMPTZ   NOT NULL,
    assigned_at       TIMESTAMPTZ,
    closed_at         TIMESTAMPTZ,
    CONSTRAINT chk_deliveries_status CHECK (status IN ('PENDING_ASSIGNMENT', 'ASSIGNED', 'COMPLETED', 'CANCELLED'))
);

CREATE INDEX idx_deliveries_courier_id ON deliveries (courier_id);
CREATE INDEX idx_deliveries_status_created ON deliveries (status, created_at);
