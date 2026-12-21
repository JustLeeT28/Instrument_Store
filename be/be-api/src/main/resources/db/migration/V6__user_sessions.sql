-- Security changes revoke older tokens. Optimistic locking prevents stale profile writes.
ALTER TABLE users ADD COLUMN session_version bigint NOT NULL DEFAULT 0;
ALTER TABLE users ADD COLUMN row_version bigint NOT NULL DEFAULT 0;
