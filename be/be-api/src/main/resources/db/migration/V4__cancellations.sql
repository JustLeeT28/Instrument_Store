CREATE TABLE cancellation_requests (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES orders(id),
    active_order_id uuid UNIQUE REFERENCES orders(id),
    customer_id uuid NOT NULL REFERENCES users(id),
    reason varchar(180) NOT NULL,
    note varchar(1000),
    bank_cipher text,
    amount numeric(12,2) NOT NULL CHECK (amount >= 0),
    status varchar(24) NOT NULL CHECK (status IN ('REQUESTED','REJECTED','REFUND_PENDING','REFUNDED','CANCELLED')),
    requested_at timestamp with time zone NOT NULL,
    reviewed_at timestamp with time zone,
    reviewed_by uuid REFERENCES users(id),
    rejection_reason varchar(500),
    refund_ref varchar(100) UNIQUE,
    refunded_at timestamp with time zone,
    refunded_by uuid REFERENCES users(id),
    receipt_cipher text,
    CONSTRAINT ck_active_request CHECK (
        (status = 'REQUESTED' AND active_order_id IS NOT NULL AND active_order_id = order_id)
        OR (status <> 'REQUESTED' AND active_order_id IS NULL)),
    CONSTRAINT ck_rejection_reason CHECK (status <> 'REJECTED' OR rejection_reason IS NOT NULL),
    CONSTRAINT ck_refund_reference CHECK (status <> 'REFUNDED' OR
        (refunded_by IS NOT NULL AND refunded_at IS NOT NULL AND refund_ref IS NOT NULL))
);
CREATE INDEX ix_cancel_order ON cancellation_requests(order_id,requested_at DESC);
CREATE INDEX ix_cancel_status ON cancellation_requests(status,requested_at DESC);
CREATE TABLE cancellation_mail (
    id uuid PRIMARY KEY,
    request_id uuid NOT NULL REFERENCES cancellation_requests(id),
    event varchar(24) NOT NULL,
    next_attempt timestamp with time zone NOT NULL,
    attempts integer NOT NULL DEFAULT 0,
    sent_at timestamp with time zone,
    UNIQUE(request_id,event)
);
CREATE INDEX ix_cancel_mail_due ON cancellation_mail(sent_at,next_attempt);
