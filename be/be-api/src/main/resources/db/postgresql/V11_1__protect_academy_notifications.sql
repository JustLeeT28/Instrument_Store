ALTER TABLE academy_notifications ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON academy_notifications FROM PUBLIC;
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='anon') THEN
        REVOKE ALL ON academy_notifications FROM anon;
    END IF;
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='authenticated') THEN
        REVOKE ALL ON academy_notifications FROM authenticated;
    END IF;
END $$;

CREATE UNIQUE INDEX academy_one_reminder ON academy_notifications(lesson_id)
    WHERE kind='REMINDER' AND NOT retired;

-- Seed reminders for lessons booked before this release.
INSERT INTO academy_notifications(recipient,admin_only,kind,lesson_id,title,message,visible_at,expires_at,next_attempt)
SELECT e.student_id,false,'REMINDER',l.id,'Nhắc lịch học',
       c.title || ' · ' || to_char(l.starts_at,'HH24:MI DD/MM/YYYY') || ' (giờ Việt Nam)',
       stamp - interval '24 hours',stamp,stamp - interval '24 hours'
FROM music_lessons l JOIN music_enrollments e ON e.id=l.enrollment_id
JOIN music_courses c ON c.id=e.course_id
CROSS JOIN LATERAL (SELECT l.starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh' AS stamp) timeslot
WHERE NOT l.cancelled AND stamp > CURRENT_TIMESTAMP;
