-- A replacement keeps the enrollment and month of the original booking.
ALTER TABLE music_lessons ADD COLUMN makeup_for uuid REFERENCES music_lessons(id);
ALTER TABLE music_lessons ADD CONSTRAINT lesson_makeup_check CHECK (id <> makeup_for);
CREATE INDEX music_makeup_history ON music_lessons(makeup_for);
