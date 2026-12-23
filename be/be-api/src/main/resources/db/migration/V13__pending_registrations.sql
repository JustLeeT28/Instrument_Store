CREATE TABLE pending_registrations (
    email varchar(254) PRIMARY KEY,
    token_hash varchar(64) NOT NULL UNIQUE,
    password_hash varchar(255) NOT NULL,
    full_name varchar(100),
    phone varchar(30),
    sent_at timestamp with time zone NOT NULL,
    expires_at timestamp with time zone NOT NULL
);
CREATE INDEX pending_registration_expiry ON pending_registrations (expires_at);
