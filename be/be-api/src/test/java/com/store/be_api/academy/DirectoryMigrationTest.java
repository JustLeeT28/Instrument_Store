package com.store.be_api.academy;

import java.sql.DriverManager;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DirectoryMigrationTest {
    @Test
    void mapsExistingLessonsToPrivateProfilesWithoutSplittingNamesByCase() throws Exception {
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL";
        try (var connection = DriverManager.getConnection(url,"sa","");
             var sql = connection.createStatement()) {
            var config = Flyway.configure().dataSource(url,"sa","").placeholders(Map.of("snapshotType","clob"));
            config.target("8").load().migrate();
            sql.execute("""
                    INSERT INTO users(id,email,password_hash,role,status,created_at,updated_at)
                    VALUES(random_uuid(),'s@example.org','unused','CUSTOMER',true,current_timestamp,current_timestamp)
                    """);
            sql.execute("""
                    INSERT INTO music_enrollments(id,course_id,student_id,availability)
                    SELECT random_uuid(),c.id,u.id,'Monday' FROM music_courses c CROSS JOIN users u WHERE c.title='Piano'
                    """);
            sql.execute("""
                    INSERT INTO music_lessons(id,enrollment_id,teacher,room,starts_at,ends_at)
                    SELECT random_uuid(),id,'Mai','A',timestamp '2030-01-01 09:00:00',timestamp '2030-01-01 10:00:00'
                    FROM music_enrollments
                    UNION ALL
                    SELECT random_uuid(),id,'mai','a',timestamp '2030-01-02 09:00:00',timestamp '2030-01-02 10:00:00'
                    FROM music_enrollments
                    """);
            config.target("9").load().migrate();
            try (var rows = sql.executeQuery("""
                    SELECT count(*),count(distinct teacher_id),count(distinct room_id)
                    FROM music_lessons l JOIN music_teachers t ON l.teacher_id=t.id
                    JOIN music_rooms r ON l.room_id=r.id
                    WHERE NOT t.published AND t.active AND r.active AND r.capacity IS NULL
                    """)) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getInt(1)).isEqualTo(2);
                assertThat(rows.getInt(2)).isOne();
                assertThat(rows.getInt(3)).isOne();
            }
        }
    }
}
