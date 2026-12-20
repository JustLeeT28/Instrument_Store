ALTER TABLE cancellation_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE cancellation_mail ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON cancellation_requests, cancellation_mail FROM PUBLIC;
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE ALL ON cancellation_requests, cancellation_mail FROM anon;
    END IF;
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE ALL ON cancellation_requests, cancellation_mail FROM authenticated;
    END IF;
END $$;
