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
    private final AcademyNotifications notifications;
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    public record Course(UUID id, String title, String description, boolean accepting) {}
    public record Enrollment(UUID id, UUID courseId, String availability, String name, String email) {}
    public record Lesson(UUID id, UUID enrollmentId, LocalDateTime start, LocalDateTime end,
                         long teacherId, long roomId, String teacher, String room, boolean cancelled,
                         UUID makeupFor) {}
    public record Change(UUID id, UUID lessonId, LocalDateTime original, LocalDateTime proposed,
                         String reason, String status, String response) {}
    public record Plan(List<Course> courses, List<Enrollment> enrollments, List<Lesson> lessons, List<Change> changes,
                       List<Teacher> teachers, List<Room> rooms) {}

    public record Teacher(long id, String name, String specialty, int experience, String photo,
                          String credentials, String bio, boolean active, boolean published) {}
    public record Room(long id, String name, Integer capacity, boolean active) {}

    List<Teacher> teachers(boolean publicOnly) {
        String filter = publicOnly ? " WHERE active AND published" : "";
        return db.query("SELECT * FROM music_teachers" + filter + " ORDER BY name,id",
                (r,i) -> new Teacher(r.getLong("id"), r.getString("name"), r.getString("specialty"),
                        r.getInt("experience"), r.getString("photo"), r.getString("credentials"),
                        r.getString("bio"), r.getBoolean("active"), r.getBoolean("published")));
    }

    private List<Room> rooms() {
        return db.query("SELECT * FROM music_rooms ORDER BY name,id",
                (r,i) -> new Room(r.getLong("id"), r.getString("name"),
                        r.getObject("capacity",Integer.class), r.getBoolean("active")));
    }

    private String optional(String value, int max) {
        return value == null || value.isBlank() ? "" : text(value, max);
    }

    @Transactional
    public void saveTeacher(Long id, TeacherInput input) {
        String name = text(input.name(),100);
        String specialty = input.published() ? text(input.specialty(),160) : optional(input.specialty(),160);
        String photo = optional(input.photo(),1000);
        if (!photo.isEmpty()) {
            try {
                var uri = java.net.URI.create(photo);
                if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost()==null || uri.getUserInfo()!=null)
                    throw new IllegalArgumentException();
            } catch (IllegalArgumentException invalid) {
                throw new ResponseStatusException(BAD_REQUEST,"Hãy nhập đường dẫn ảnh HTTPS hợp lệ.");
            }
        }
        if (input.experience()<0 || input.experience()>100 || (input.published() && !input.active()))
            throw new ResponseStatusException(BAD_REQUEST,"Kiểm tra kinh nghiệm và trạng thái giảng dạy.");
        lock();
        if (db.queryForObject("SELECT count(*) FROM music_teachers WHERE lower(name)=lower(?) AND id<>?",
                Integer.class,name,id==null ? 0L : id)>0)
            throw new ResponseStatusException(CONFLICT,"Tên giáo viên đã tồn tại. Hãy thêm tên phân biệt.");
        String credentials = optional(input.credentials(),500);
        String bio = optional(input.bio(),1200);
        if (id == null) {
            db.update("""
                    INSERT INTO music_teachers(name,specialty,experience,photo,credentials,bio,active,published)
                    VALUES(?,?,?,?,?,?,?,?)
                    """,name,specialty,input.experience(),photo,credentials,bio,input.active(),input.published());
        } else if (db.update("""
                UPDATE music_teachers SET name=?,specialty=?,experience=?,photo=?,credentials=?,bio=?,active=?,published=?
                WHERE id=?
                """,name,specialty,input.experience(),photo,credentials,bio,input.active(),input.published(),id)==0)
            throw new ResponseStatusException(NOT_FOUND,"Không tìm thấy giáo viên.");
    }

    @Transactional
    public void saveRoom(Long id, RoomInput input) {
        String name = text(input.name(),100);
        if (input.capacity()<1) throw new ResponseStatusException(BAD_REQUEST,"Sức chứa phải từ 1 người.");
        lock();
        if (db.queryForObject("SELECT count(*) FROM music_rooms WHERE lower(name)=lower(?) AND id<>?",
                Integer.class,name,id==null ? 0L : id)>0)
            throw new ResponseStatusException(CONFLICT,"Tên phòng đã tồn tại.");
        if (id == null) {
            db.update("INSERT INTO music_rooms(name,capacity,active) VALUES(?,?,?)",name,input.capacity(),input.active());
        } else if (db.update("UPDATE music_rooms SET name=?,capacity=?,active=? WHERE id=?",
                name,input.capacity(),input.active(),id)==0)
            throw new ResponseStatusException(NOT_FOUND,"Không tìm thấy phòng.");
    }

    @Transactional
    public void register(AdminRegistration input) {
        var matches = users.findTop2ByEmailIgnoreCase(text(input.email(),254));
        if (matches.size()!=1 || matches.get(0).getRole()==com.store.be_api.user.UserRole.ADMIN)
            throw new ResponseStatusException(BAD_REQUEST,"Kiểm tra email tài khoản học viên.");
        enroll(matches.get(0).getId(),new Registration(input.courseId(),input.availability()));
    }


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
                SELECT l.*, t.name AS teacher_name, r.name AS room_name
                FROM music_lessons l JOIN music_enrollments e ON l.enrollment_id=e.id
                JOIN music_teachers t ON t.id=l.teacher_id JOIN music_rooms r ON r.id=l.room_id
                """ + filter + " ORDER BY l.starts_at, l.id",
                (r,i) -> new Lesson(r.getObject("id", UUID.class), r.getObject("enrollment_id", UUID.class),
                        r.getObject("starts_at", LocalDateTime.class), r.getObject("ends_at", LocalDateTime.class),
                        r.getLong("teacher_id"), r.getLong("room_id"),
                        r.getString("teacher_name"), r.getString("room_name"), r.getBoolean("cancelled"),
                        r.getObject("makeup_for", UUID.class)), params);
        var now = LocalDateTime.now(VN);
        var changes = db.query("""
                SELECT c.* FROM music_lesson_changes c JOIN music_lessons l ON c.lesson_id=l.id
                JOIN music_enrollments e ON e.id=l.enrollment_id
                """ + filter + " ORDER BY c.requested_at DESC, c.id", (r,i) -> {
            var original = r.getObject("original_start", LocalDateTime.class);
            var proposed = r.getObject("proposed_start", LocalDateTime.class);
            String status = r.getString("status");
            if (status.equals("PENDING") && (!original.isAfter(now) || !proposed.isAfter(now))) status = "EXPIRED";
            return new Change(r.getObject("id", UUID.class), r.getObject("lesson_id", UUID.class),
                    original, proposed, r.getString("reason"), status, r.getString("response"));
        }, params);
        return new Plan(courses(false), enrollments, lessons, changes,
                admin ? teachers(false) : List.of(), admin ? rooms() : List.of());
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
        notifications.enrolled(input.courseId());
    }

    @Transactional
    public void updateAvailability(UUID studentId, UUID enrollmentId, Availability input) {
        String value = text(input.availability(), 400);
        if (studentId == null) {
            var owners = db.queryForList("SELECT student_id FROM music_enrollments WHERE id=?", UUID.class, enrollmentId);
            if (owners.isEmpty()) throw new ResponseStatusException(NOT_FOUND,"Không tìm thấy đăng ký.");
            studentId = owners.get(0);
        }
        if (db.update("""
                UPDATE music_enrollments SET availability=?
                WHERE id=? AND student_id=? AND availability=?
                """, value, enrollmentId, studentId, input.previous()) == 0) {
            throw new ResponseStatusException(CONFLICT, "Đăng ký không còn khớp. Tải lại lịch trước khi sửa.");
        }
    }

    @Transactional
    public void propose(UUID studentId, UUID lessonId, Proposal input) {
        lock();
        var now = LocalDateTime.now(VN);
        var start = input.proposed();
        if (start == null || !start.isAfter(now) || start.getYear() > 9998 || start.getSecond() != 0
                || start.getNano() != 0 || start.equals(input.original()))
            throw new ResponseStatusException(BAD_REQUEST, "Chọn giờ mới trong tương lai và khác giờ hiện tại.");
        var matches = db.queryForList("""
                SELECT l.starts_at FROM music_lessons l JOIN music_enrollments e ON e.id=l.enrollment_id
                WHERE l.id=? AND e.student_id=? AND NOT l.cancelled AND l.starts_at=? AND l.starts_at>?
                """, LocalDateTime.class, lessonId, studentId, input.original(), now);
        if (matches.isEmpty()) throw immutable();
        db.update("""
                UPDATE music_lesson_changes SET status='EXPIRED', resolved_at=CURRENT_TIMESTAMP
                WHERE lesson_id=? AND status='PENDING' AND proposed_start<=?
                """, lessonId, now);
        if (db.queryForObject("SELECT count(*) FROM music_lesson_changes WHERE lesson_id=? AND status='PENDING'",
                Integer.class, lessonId) > 0)
            throw new ResponseStatusException(CONFLICT, "Buổi này đã có yêu cầu chờ duyệt.");
        db.update("""
                INSERT INTO music_lesson_changes(id,lesson_id,original_start,proposed_start,reason,status)
                VALUES(?,?,?,?,?,'PENDING')
                """, UUID.randomUUID(),lessonId,input.original(),start,text(input.reason(),400));
        notifications.requested(lessonId,start);
    }

    private ResponseStatusException stale() {
        return new ResponseStatusException(CONFLICT, "Yêu cầu không còn hiệu lực. Vui lòng tải lại lịch.");
    }

    @Transactional
    public void withdraw(UUID studentId, UUID id) {
        lock();
        var now = LocalDateTime.now(VN);
        if (db.update("""
                UPDATE music_lesson_changes SET status='WITHDRAWN',resolved_at=CURRENT_TIMESTAMP
                WHERE id=? AND status='PENDING' AND original_start>? AND proposed_start>?
                AND lesson_id IN (SELECT l.id FROM music_lessons l JOIN music_enrollments e
                ON l.enrollment_id=e.id WHERE e.student_id=?)
                """,id,now,now,studentId) != 1) throw stale();
        notifications.retire(db.queryForObject("SELECT lesson_id FROM music_lesson_changes WHERE id=?",UUID.class,id),"REQUEST");
    }

    @Transactional
    public void review(UUID admin, UUID id, Decision input) {
        if (input.approve() == null) throw new ResponseStatusException(BAD_REQUEST,"Chọn duyệt hoặc từ chối.");
        lock();
        var now = LocalDateTime.now(VN);
        var slots = db.query("""
                SELECT l.*, c.proposed_start FROM music_lesson_changes c JOIN music_lessons l ON l.id=c.lesson_id
                WHERE c.id=? AND c.status='PENDING' AND NOT l.cancelled AND c.original_start=l.starts_at
                AND l.starts_at>? AND c.proposed_start>?
                """, (r,i) -> new AbstractMap.SimpleEntry<>(r.getObject("id",UUID.class),
                    new Slot(r.getObject("enrollment_id",UUID.class),r.getObject("proposed_start",LocalDateTime.class),
                        (int)Duration.between(r.getObject("starts_at",LocalDateTime.class),
                                r.getObject("ends_at",LocalDateTime.class)).toMinutes(),
                        r.getLong("teacher_id"),r.getLong("room_id"),1)), id,now,now);
        if (slots.isEmpty()) throw stale();
        db.update("""
                UPDATE music_lesson_changes SET status=?,response=?,reviewed_by=?,resolved_at=CURRENT_TIMESTAMP
                WHERE id=?
                """,input.approve() ? "APPROVED" : "REJECTED",
                input.approve() ? null : text(input.response(),400),admin,id);
        // Any scheduling conflict rolls back the decision in this same transaction.
        var change = slots.get(0);
        if (input.approve()) saveSlot(change.getKey(),change.getValue(),null,"APPROVED");
        else notifications.rejected(change.getKey());
    }

    private void supersede(UUID lesson) {
        db.update("""
                UPDATE music_lesson_changes SET status='SUPERSEDED',resolved_at=CURRENT_TIMESTAMP
                WHERE lesson_id=? AND status='PENDING'
                """, lesson);
    }

    private boolean hasMakeup(UUID id) {
        return Boolean.TRUE.equals(db.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM music_lessons WHERE makeup_for=? AND NOT cancelled)", Boolean.class, id));
    }

    @Transactional
    public void makeup(UUID original, Slot slot) {
        lock();
        if (slot.weeks()!=1 || hasMakeup(original) || db.queryForList("""
                SELECT id FROM music_lessons WHERE id=? AND enrollment_id=? AND makeup_for IS NULL
                AND (cancelled OR ends_at<=?)
                """, UUID.class, original, slot.enrollmentId(), LocalDateTime.now(VN)).isEmpty())
            throw new ResponseStatusException(CONFLICT,
                    "Chỉ xếp một lịch bù cho buổi gốc đã kết thúc hoặc đã hủy.");
        saveSlot(null, slot, original, "MAKEUP");
    }

    @Transactional
    public void schedule(UUID id, Slot slot) {
        saveSlot(id, slot, null, id==null ? "SCHEDULED" : "MOVED");
    }

    private void saveSlot(UUID id, Slot slot, UUID makeupFor, String kind) {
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
        var teachers = db.queryForList("SELECT name FROM music_teachers WHERE id=? AND active",String.class,slot.teacherId());
        var rooms = db.queryForList("SELECT name FROM music_rooms WHERE id=? AND active",String.class,slot.roomId());
        if (teachers.isEmpty() || rooms.isEmpty())
            throw new ResponseStatusException(CONFLICT,"Chọn giáo viên và phòng học đang hoạt động.");
        for (int week = 0; week < slot.weeks(); week++) {
            var start = slot.start().plusWeeks(week);
            var end = start.plusMinutes(slot.minutes());
            UUID key = id == null ? UUID.randomUUID() : id;
            var conflict = db.queryForList("""
                    SELECT CASE WHEN e.student_id=? THEN 'học viên'
                                WHEN l.teacher_id=? THEN 'giáo viên' ELSE 'phòng học' END
                    FROM music_lessons l JOIN music_enrollments e ON e.id=l.enrollment_id
                    WHERE NOT l.cancelled AND l.id<>? AND l.starts_at<? AND l.ends_at>?
                    AND (e.student_id=? OR l.teacher_id=? OR l.room_id=?)
                    """, String.class, students.get(0), slot.teacherId(), key, end, start, students.get(0), slot.teacherId(), slot.roomId());
            if (!conflict.isEmpty()) throw new ResponseStatusException(CONFLICT,
                    "Trùng lịch " + conflict.get(0) + " lúc " + start.format(DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy"))
                    + ". Chưa lưu thay đổi nào.");
            if (id == null) {
                db.update("""
                        INSERT INTO music_lessons(id,enrollment_id,teacher_id,room_id,teacher,room,starts_at,ends_at,makeup_for)
                        VALUES(?,?,?,?,?,?,?,?,?)
                        """,key,slot.enrollmentId(),slot.teacherId(),slot.roomId(),teachers.get(0),rooms.get(0),start,end,makeupFor);
            } else if (db.update("""
                    UPDATE music_lessons SET teacher_id=?,room_id=?,teacher=?,room=?,starts_at=?,ends_at=?
                    WHERE id=? AND enrollment_id=? AND NOT cancelled AND starts_at>?
                    """, slot.teacherId(),slot.roomId(),teachers.get(0),rooms.get(0),start,end,id,slot.enrollmentId(),now) == 0) throw immutable();
            if (id != null) supersede(id);
            notifications.scheduled(key,kind,slot.weeks(),week);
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
        supersede(id);
        notifications.cancelled(id);
    }
}
