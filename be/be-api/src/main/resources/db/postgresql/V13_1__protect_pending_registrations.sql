ALTER TABLE pending_registrations ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON pending_registrations FROM PUBLIC;
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='anon') THEN
        REVOKE ALL ON pending_registrations FROM anon;
    END IF;
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='authenticated') THEN
        REVOKE ALL ON pending_registrations FROM authenticated;
    END IF;
END $$;
