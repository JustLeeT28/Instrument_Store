package com.store.be_api.academy;

import com.store.be_api.user.UserRepository;
import static com.store.be_api.academy.AcademyController.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
public class AcademyService {
    private final JdbcTemplate db;
    private final UserRepository users;
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    public record Course(UUID id, String title, String description, boolean accepting) {}
    public record Enrollment(UUID id, UUID courseId, String availability, String name, String email) {}
    public record Lesson(UUID id, UUID enrollmentId, LocalDateTime start, LocalDateTime end,
                         String teacher, String room, boolean cancelled) {}
    public record Plan(List<Course> courses, List<Enrollment> enrollments, List<Lesson> lessons) {}

    UUID student(String email) {
        return users.findByEmail(email).orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED)).getId();
    }

    List<Course> courses(boolean openOnly) {
        return db.query("SELECT * FROM music_courses " + (openOnly ? "WHERE accepting " : "") + "ORDER BY created_at,id",
                (r,i) -> new Course(r.getObject("id", UUID.class), r.getString("title"),
                        r.getString("description"), r.getBoolean("accepting")));
    }

    @Transactional(readOnly = true)
    public Plan plan(UUID studentId) {
        boolean admin = studentId == null;
        Object[] params = admin ? new Object[0] : new Object[]{studentId};
        String filter = admin ? "" : " WHERE e.student_id = ? ";
        var enrollments = db.query("""
                SELECT e.*, u.full_name, u.email FROM music_enrollments e JOIN users u ON u.id=e.student_id
                """ + filter + " ORDER BY e.created_at DESC, e.id",
                (r,i) -> new Enrollment(r.getObject("id", UUID.class), r.getObject("course_id", UUID.class),
                        r.getString("availability"), admin ? r.getString("full_name") : null,
                        admin ? r.getString("email") : null), params);
        var lessons = db.query("""
                SELECT l.* FROM music_lessons l JOIN music_enrollments e ON l.enrollment_id=e.id
                """ + filter + " ORDER BY l.starts_at, l.id",
                (r,i) -> new Lesson(r.getObject("id", UUID.class), r.getObject("enrollment_id", UUID.class),
                        r.getObject("starts_at", LocalDateTime.class), r.getObject("ends_at", LocalDateTime.class),
                        r.getString("teacher"), r.getString("room"), r.getBoolean("cancelled")), params);
        return new Plan(courses(false), enrollments, lessons);
    }

    private String text(String value, int max) {
        String result = value == null ? "" : value.strip().replaceAll("(?U)\\s+", " ");
        if (result.isBlank() || result.length() > max)
            throw new ResponseStatusException(BAD_REQUEST, "Hãy điền đầy đủ thông tin trong giới hạn ký tự.");
        return result;
    }

    private void lock() {
        db.queryForObject("SELECT id FROM music_schedule_lock WHERE id=1 FOR UPDATE", Integer.class);
    }

    @Transactional
    public void saveCourse(UUID id, CourseInput input) {
        String title = text(input.title(), 100);
        String description = text(input.description(), 800);
        lock();
        UUID key = id == null ? UUID.randomUUID() : id;
        if (db.queryForObject("SELECT count(*) FROM music_courses WHERE lower(title)=lower(?) AND id<>?",
                Integer.class, title, key) > 0)
            throw new ResponseStatusException(CONFLICT, "Tên khóa học đã tồn tại.");
        if (id == null) {
            db.update("INSERT INTO music_courses(title,description,accepting,id) VALUES(?,?,?,?)",
                    title, description, input.accepting(), key);
        } else if (db.update("UPDATE music_courses SET title=?,description=?,accepting=? WHERE id=?",
                title, description, input.accepting(), id) == 0)
            throw new ResponseStatusException(NOT_FOUND, "Không tìm thấy khóa học.");
    }

    @Transactional
    public void enroll(UUID studentId, Registration input) {
        String availability = text(input.availability(), 400);
        var open = db.queryForList("SELECT accepting FROM music_courses WHERE id=? FOR UPDATE", Boolean.class, input.courseId());
        if (open.isEmpty() || !open.get(0)) throw new ResponseStatusException(CONFLICT, "Khóa học không nhận đăng ký.");
        if (db.queryForObject("SELECT count(*) FROM music_enrollments WHERE course_id=? AND student_id=?",
                Integer.class, input.courseId(), studentId) > 0)
            throw new ResponseStatusException(CONFLICT, "Bạn đã đăng ký khóa này.");
        db.update("INSERT INTO music_enrollments(id,course_id,student_id,availability) VALUES(?,?,?,?)",
                UUID.randomUUID(), input.courseId(), studentId, availability);
    }

    @Transactional
    public void updateAvailability(UUID studentId, UUID enrollmentId, Availability input) {
        String value = text(input.availability(), 400);
        if (db.update("""
                UPDATE music_enrollments SET availability=?
                WHERE id=? AND student_id=? AND availability=?
                """, value, enrollmentId, studentId, input.previous()) == 0) {
            throw new ResponseStatusException(CONFLICT, "Đăng ký không còn khớp. Tải lại lịch trước khi sửa.");
        }
    }

    @Transactional
    public void schedule(UUID id, Slot slot) {
        String teacher = text(slot.teacher(), 100);
        String room = text(slot.room(), 100);
        if (slot.start() == null || slot.start().getSecond() != 0 || slot.start().getNano() != 0
                || slot.minutes() < 15 || slot.minutes() > 240 || slot.weeks() < 1 || slot.weeks() > 52
                || (id != null && slot.weeks() != 1))
            throw new ResponseStatusException(BAD_REQUEST, "Kiểm tra giờ học, thời lượng (15–240 phút) và số tuần (1–52).");
        lock();
        var now = LocalDateTime.now(VN);
        if (!slot.start().isAfter(now) || slot.start().getYear() > 9999)
            throw new ResponseStatusException(BAD_REQUEST, "Chọn thời điểm học trong tương lai.");
        var students = db.queryForList("SELECT student_id FROM music_enrollments WHERE id=?", UUID.class, slot.enrollmentId());
        if (students.isEmpty()) throw new ResponseStatusException(NOT_FOUND, "Không tìm thấy đăng ký.");
        for (int week = 0; week < slot.weeks(); week++) {
            var start = slot.start().plusWeeks(week);
            var end = start.plusMinutes(slot.minutes());
            UUID key = id == null ? UUID.randomUUID() : id;
            var conflict = db.queryForList("""
                    SELECT CASE WHEN e.student_id=? THEN 'học viên'
                                WHEN lower(l.teacher)=lower(?) THEN 'giáo viên' ELSE 'phòng học' END
                    FROM music_lessons l JOIN music_enrollments e ON e.id=l.enrollment_id
                    WHERE NOT l.cancelled AND l.id<>? AND l.starts_at<? AND l.ends_at>?
                    AND (e.student_id=? OR lower(l.teacher)=lower(?) OR lower(l.room)=lower(?))
                    """, String.class, students.get(0), teacher, key, end, start, students.get(0), teacher, room);
            if (!conflict.isEmpty()) throw new ResponseStatusException(CONFLICT,
                    "Trùng lịch " + conflict.get(0) + " lúc " + start.format(DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy"))
                    + ". Chưa lưu thay đổi nào.");
            if (id == null) {
                db.update("INSERT INTO music_lessons(id,enrollment_id,teacher,room,starts_at,ends_at) VALUES(?,?,?,?,?,?)",
                        key, slot.enrollmentId(), teacher, room, start, end);
            } else if (db.update("""
                    UPDATE music_lessons SET teacher=?,room=?,starts_at=?,ends_at=?
                    WHERE id=? AND enrollment_id=? AND NOT cancelled AND starts_at>?
                    """, teacher, room, start, end, id, slot.enrollmentId(), now) == 0) throw immutable();
        }
    }

    private ResponseStatusException immutable() {
        return new ResponseStatusException(CONFLICT, "Chỉ chỉnh sửa được buổi học sắp tới còn hiệu lực.");
    }

    @Transactional
    public void cancel(UUID id) {
        lock();
        if (db.update("UPDATE music_lessons SET cancelled=true WHERE id=? AND NOT cancelled AND starts_at>?",
                id, LocalDateTime.now(VN)) == 0) throw immutable();
    }
}
