CREATE TABLE music_lesson_changes (
    id uuid PRIMARY KEY,
    lesson_id uuid NOT NULL REFERENCES music_lessons(id),
    original_start timestamp NOT NULL,
    proposed_start timestamp NOT NULL,
    reason varchar(400) NOT NULL,
    status varchar(16) NOT NULL CHECK (status IN ('PENDING','APPROVED','REJECTED','WITHDRAWN','SUPERSEDED','EXPIRED')),
    response varchar(400),
    requested_at timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    resolved_at timestamp with time zone,
    reviewed_by uuid REFERENCES users(id),
    CHECK (original_start <> proposed_start),
    CHECK ((status = 'PENDING') = (resolved_at IS NULL))
);
CREATE INDEX music_changes_by_lesson ON music_lesson_changes(lesson_id, status);
