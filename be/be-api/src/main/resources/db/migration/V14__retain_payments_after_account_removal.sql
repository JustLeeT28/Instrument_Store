-- Keep the FK for existing owners. Only sessions without a live hold may be detached.
ALTER TABLE payment_sessions ALTER COLUMN user_id DROP NOT NULL;
ALTER TABLE payment_sessions ADD CONSTRAINT ck_payment_hold_owner
    CHECK (user_id IS NOT NULL OR hold_key IS NULL);
