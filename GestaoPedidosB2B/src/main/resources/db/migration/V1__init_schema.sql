-- Parceiros comerciais e limite de crédito
CREATE TABLE partners (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name        VARCHAR(255) NOT NULL,
    credit_limit NUMERIC(19, 2) NOT NULL CHECK (credit_limit >= 0),
    credit_used  NUMERIC(19, 2) NOT NULL DEFAULT 0 CHECK (credit_used >= 0),
    version     BIGINT NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_credit_used_within_limit CHECK (credit_used <= credit_limit)
);

CREATE INDEX idx_partners_name ON partners (name);

-- Pedidos B2B
CREATE TABLE orders (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    partner_id  UUID NOT NULL REFERENCES partners (id),
    total_value NUMERIC(19, 2) NOT NULL CHECK (total_value >= 0),
    status      VARCHAR(30) NOT NULL DEFAULT 'PENDENTE',
    version     BIGINT NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_orders_partner_id ON orders (partner_id);
CREATE INDEX idx_orders_status ON orders (status);
CREATE INDEX idx_orders_created_at ON orders (created_at);
CREATE INDEX idx_orders_status_created_at ON orders (status, created_at);

-- Itens do pedido
CREATE TABLE order_items (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id    UUID NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    product     VARCHAR(255) NOT NULL,
    quantity    INTEGER NOT NULL CHECK (quantity > 0),
    unit_price  NUMERIC(19, 2) NOT NULL CHECK (unit_price >= 0)
);

CREATE INDEX idx_order_items_order_id ON order_items (order_id);

-- Dados iniciais para demonstração
INSERT INTO partners (id, name, credit_limit, credit_used) VALUES
    ('11111111-1111-1111-1111-111111111111', 'Parceiro Alpha Ltda', 50000.00, 0),
    ('22222222-2222-2222-2222-222222222222', 'Parceiro Beta SA', 25000.00, 5000.00),
    ('33333333-3333-3333-3333-333333333333', 'Parceiro Gamma ME', 10000.00, 9500.00);
