CREATE TABLE music_courses (
    id uuid PRIMARY KEY,
    title varchar(100) NOT NULL,
    description varchar(800) NOT NULL,
    accepting boolean NOT NULL DEFAULT true,
    created_at timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO music_courses (id,title,description) VALUES
('70000000-0000-4000-8000-000000000001','Guitar','Tập lên dây, bấm hợp âm, giữ nhịp và đệm hát một ca khúc bạn yêu thích.'),
('70000000-0000-4000-8000-000000000002','Piano','Làm quen với bàn phím, đọc nốt và phối hợp hai tay qua những giai điệu ngắn.'),
('70000000-0000-4000-8000-000000000003','Violin','Học tư thế cầm đàn, cách kéo vĩ, đặt ngón và luyện cao độ từ những nốt đầu tiên.');

CREATE TABLE music_enrollments (
    id uuid PRIMARY KEY,
    course_id uuid NOT NULL REFERENCES music_courses(id),
    student_id uuid NOT NULL REFERENCES users(id),
    availability varchar(400) NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (student_id, course_id)
);

CREATE TABLE music_lessons (
    id uuid PRIMARY KEY,
    enrollment_id uuid NOT NULL REFERENCES music_enrollments(id),
    teacher varchar(100) NOT NULL,
    room varchar(100) NOT NULL,
    starts_at timestamp NOT NULL,
    ends_at timestamp NOT NULL,
    cancelled boolean NOT NULL DEFAULT false,
    CHECK (ends_at > starts_at)
);
CREATE INDEX music_lesson_times ON music_lessons(starts_at, ends_at);
CREATE INDEX music_lesson_student ON music_lessons(enrollment_id, starts_at);

-- Serialize timetable writes across application instances, including the first booking.
CREATE TABLE music_schedule_lock (id integer PRIMARY KEY);
INSERT INTO music_schedule_lock VALUES (1);
