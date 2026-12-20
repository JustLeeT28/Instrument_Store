-- Normalize only aliases previously accepted by OrderStatusConverter.
UPDATE orders SET status = CASE lower(trim(status))
    WHEN 'pending' THEN 'pending_payment' WHEN 'pending-payment' THEN 'pending_payment'
    WHEN 'waiting_payment' THEN 'pending_payment' WHEN 'waiting-payment' THEN 'pending_payment'
    WHEN 'confirmed' THEN 'preparing' WHEN 'canceled' THEN 'cancelled'
    ELSE lower(trim(status)) END;
ALTER TABLE orders ADD CONSTRAINT ck_order_status
    CHECK (status IN ('pending_payment','preparing','shipping','delivered','cancelled'));

-- Fulfillment or a legacy COMPLETED session alone is not proof of payment.
ALTER TABLE orders ADD COLUMN payment_status varchar(24) NOT NULL DEFAULT 'REVIEW_REQUIRED';
UPDATE orders SET payment_status = 'PENDING' WHERE status = 'pending_payment';
ALTER TABLE orders ADD CONSTRAINT ck_order_payment_status
    CHECK (payment_status IN ('PENDING','PAID','REVIEW_REQUIRED','CANCELLED','REFUND_PENDING','REFUNDED'));
ALTER TABLE orders ADD CONSTRAINT ck_order_pending_payment
    CHECK (status <> 'pending_payment' OR payment_status = 'PENDING');

CREATE TABLE order_status_history (
    id uuid PRIMARY KEY, order_id uuid NOT NULL REFERENCES orders(id),
    previous_status varchar(32), new_status varchar(32) NOT NULL,
    payment_status varchar(24) NOT NULL, actor_id uuid REFERENCES users(id),
    source varchar(24) NOT NULL, changed_at timestamp with time zone NOT NULL
);
-- Record a migration snapshot, not an invented time of the last transition.
INSERT INTO order_status_history (id, order_id, new_status, payment_status, source, changed_at)
SELECT id, id, status, payment_status, 'MIGRATION', CURRENT_TIMESTAMP FROM orders;

CREATE INDEX ix_order_history_time ON order_status_history(order_id, changed_at);
CREATE INDEX ix_orders_user_time ON orders(user_id, created_at DESC);
CREATE INDEX ix_orders_status_time ON orders(status, created_at DESC);
CREATE INDEX ix_orders_time ON orders(created_at DESC);
CREATE INDEX ix_items_order ON order_items(order_id);
CREATE UNIQUE INDEX ux_sessions_completed_order ON payment_sessions(completed_order_id);
ALTER TABLE payment_sessions ADD CONSTRAINT fk_session_completed_order
    FOREIGN KEY (completed_order_id) REFERENCES orders(id);
ALTER TABLE payment_sessions ADD CONSTRAINT ck_session_completion
    CHECK ((status = 'COMPLETED' AND completed_order_id IS NOT NULL)
        OR (status IN ('PENDING','CANCELLED') AND completed_order_id IS NULL));
ALTER TABLE products ADD CONSTRAINT ck_product_stock CHECK (stock_qty >= 0);
ALTER TABLE coupons ADD CONSTRAINT ck_coupon_quantity CHECK (quantity >= 0);
ALTER TABLE cart_items ADD CONSTRAINT ck_cart_quantity CHECK (quantity > 0);
ALTER TABLE order_items ADD CONSTRAINT ck_order_quantity CHECK (quantity > 0);
CREATE UNIQUE INDEX ux_cart_product ON cart_items(cart_id, product_id);
