-- The public course catalog is served by Spring. Enrollment and schedule
-- access must always go through the authenticated backend.
ALTER TABLE music_courses ENABLE ROW LEVEL SECURITY;
ALTER TABLE music_enrollments ENABLE ROW LEVEL SECURITY;
ALTER TABLE music_lessons ENABLE ROW LEVEL SECURITY;
ALTER TABLE music_schedule_lock ENABLE ROW LEVEL SECURITY;

REVOKE ALL ON music_courses, music_enrollments, music_lessons, music_schedule_lock FROM PUBLIC;
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE ALL ON music_courses, music_enrollments, music_lessons, music_schedule_lock FROM anon;
    END IF;
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE ALL ON music_courses, music_enrollments, music_lessons, music_schedule_lock FROM authenticated;
    END IF;
END $$;
