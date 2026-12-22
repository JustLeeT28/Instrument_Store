ALTER TABLE music_teachers ENABLE ROW LEVEL SECURITY;
ALTER TABLE music_rooms ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON music_teachers, music_rooms FROM PUBLIC;
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE ALL ON music_teachers, music_rooms FROM anon;
    END IF;
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE ALL ON music_teachers, music_rooms FROM authenticated;
    END IF;
END $$;
