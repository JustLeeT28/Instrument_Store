-- Totals remain physical inventory / unused coupon uses. Holds reduce availability only.
ALTER TABLE products ADD COLUMN reserved_qty integer NOT NULL DEFAULT 0;
ALTER TABLE products ADD COLUMN inventory_version bigint NOT NULL DEFAULT 0;
ALTER TABLE products ADD CONSTRAINT ck_product_holds CHECK (reserved_qty BETWEEN 0 AND stock_qty);
ALTER TABLE coupons ADD COLUMN reserved_qty integer NOT NULL DEFAULT 0;
ALTER TABLE coupons ADD COLUMN inventory_version bigint NOT NULL DEFAULT 0;
ALTER TABLE coupons ADD CONSTRAINT ck_coupon_holds CHECK (reserved_qty BETWEEN 0 AND quantity);

-- A pending session with a deadline owns the quantities in items_json and one coupon use.
-- Pre-V3 sessions have no deadline and never release someone else's inventory.
ALTER TABLE payment_sessions ADD COLUMN expires_at timestamp with time zone;
ALTER TABLE payment_sessions ADD COLUMN next_check_at timestamp with time zone;
ALTER TABLE payment_sessions ADD COLUMN hold_key varchar(100);
ALTER TABLE payment_sessions ADD CONSTRAINT ck_session_hold CHECK (
    (expires_at IS NULL AND hold_key IS NULL AND next_check_at IS NULL)
    OR (expires_at IS NOT NULL AND status = 'PENDING' AND hold_key IS NOT NULL AND next_check_at IS NOT NULL)
    OR (expires_at IS NOT NULL AND status <> 'PENDING' AND hold_key IS NULL AND next_check_at IS NULL)
);
CREATE UNIQUE INDEX ux_session_hold ON payment_sessions(hold_key);
CREATE INDEX ix_session_recheck ON payment_sessions(status, next_check_at);
