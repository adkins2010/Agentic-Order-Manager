CREATE TABLE IF NOT EXISTS orders (
    id BIGSERIAL PRIMARY KEY,
    order_number VARCHAR(255),
    source VARCHAR(255),
    customer_id VARCHAR(255),
    customer_name VARCHAR(255),
    customer_phone VARCHAR(255),
    delivery_address VARCHAR(255),
    notes VARCHAR(2000),
    status VARCHAR(255),
    total_uah NUMERIC(38, 2),
    created_at TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS order_items (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT REFERENCES orders(id) ON DELETE CASCADE,
    product_name VARCHAR(255),
    quantity INTEGER NOT NULL,
    unit_price_uah NUMERIC(38, 2)
);

CREATE INDEX IF NOT EXISTS idx_orders_status_created_at ON orders(status, created_at);
CREATE INDEX IF NOT EXISTS idx_orders_customer_id ON orders(customer_id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_orders_order_number ON orders(order_number);

