CREATE UNIQUE INDEX music_one_active_makeup ON music_lessons(makeup_for)
    WHERE makeup_for IS NOT NULL AND NOT cancelled;
