ALTER TABLE music_lesson_changes ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON music_lesson_changes FROM PUBLIC;
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE ALL ON music_lesson_changes FROM anon;
    END IF;
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE ALL ON music_lesson_changes FROM authenticated;
    END IF;
END $$;

CREATE UNIQUE INDEX music_changes_one_pending ON music_lesson_changes(lesson_id) WHERE status='PENDING';
