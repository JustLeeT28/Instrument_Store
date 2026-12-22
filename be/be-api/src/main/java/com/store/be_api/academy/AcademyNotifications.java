package com.store.be_api.academy;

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
public class AcademyNotifications {
    private final JdbcTemplate db;
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");
    private static final String VISIBLE = """
            recipient=? AND NOT retired AND visible_at<=CURRENT_TIMESTAMP
            AND (expires_at IS NULL OR expires_at>CURRENT_TIMESTAMP)
            AND (NOT admin_only OR EXISTS (SELECT 1 FROM users u WHERE u.id=recipient AND lower(u.role)='admin' AND u.status))
            """;

    public record Notice(long id, String title, String message, String path, OffsetDateTime time, boolean read) {}
    public record Inbox(List<Notice> items, int unread, boolean more) {}

    static String path(String kind, boolean admin) {
        if (!admin) return "/schedule";
        return switch (kind) {
            case "REQUEST" -> "/admin/academy?view=changes";
            case "MAKEUP_DUE" -> "/admin/academy?view=makeup";
            default -> "/admin/academy";
        };
    }

    @Transactional(readOnly=true)
    public Inbox inbox(UUID user, int offset) {
        if (offset<0) throw new ResponseStatusException(BAD_REQUEST);
        var items = db.query("SELECT * FROM academy_notifications WHERE " + VISIBLE +
                " ORDER BY visible_at DESC,id DESC LIMIT 16 OFFSET ?", (r,i) ->
                new Notice(r.getLong("id"),r.getString("title"),r.getString("message"),
                        path(r.getString("kind"),r.getBoolean("admin_only")),
                        r.getObject("visible_at",OffsetDateTime.class),r.getObject("read_at")!=null),user,offset);
        int unread = db.queryForObject("SELECT count(*) FROM academy_notifications WHERE read_at IS NULL AND "+VISIBLE,
                Integer.class,user);
        return new Inbox(items.stream().limit(15).toList(),unread,items.size()>15);
    }

    public void read(UUID user, Long id) {
        String sql = "UPDATE academy_notifications SET read_at=CURRENT_TIMESTAMP WHERE " + VISIBLE;
        if (id==null) db.update(sql+" AND read_at IS NULL",user);
        else if (db.update(sql+" AND id=?",user,id)==0) throw new ResponseStatusException(NOT_FOUND);
    }

    private void queue(UUID user, boolean admin, String kind, UUID lesson, String title, String message,
                       OffsetDateTime when, OffsetDateTime until) {
        db.update("""
                INSERT INTO academy_notifications(recipient,admin_only,kind,lesson_id,title,message,visible_at,expires_at,next_attempt)
                VALUES(?,?,?,?,?,?,?,?,?)
                """,user,admin,kind,lesson,title,message,when,until,when);
    }

    private void admins(String kind, UUID lesson, String title, String message, OffsetDateTime until) {
        var now = OffsetDateTime.now();
        for (var id : db.queryForList("SELECT id FROM users WHERE status AND lower(role)='admin'",UUID.class))
            queue(id,true,kind,lesson,title,message,now,until);
    }

    void enrolled(UUID course) {
        admins("ENROLLED",null,"Có đăng ký khóa học mới",
                db.queryForObject("SELECT title FROM music_courses WHERE id=?",String.class,course)
                        +" · Xem giờ rảnh của học viên để xếp lịch.",null);
    }

    private record Booking(UUID owner, String course, LocalDateTime start, UUID original) {
        String summary() { return course+" · "+start.format(TIME)+" (giờ Việt Nam)"; }
        OffsetDateTime at() { return start.atZone(VN).toOffsetDateTime(); }
    }

    private Booking booking(UUID id) {
        return db.queryForObject("""
                SELECT e.student_id,c.title,l.starts_at,l.makeup_for FROM music_lessons l
                JOIN music_enrollments e ON e.id=l.enrollment_id JOIN music_courses c ON c.id=e.course_id
                WHERE l.id=?
                """,(r,i)->new Booking(r.getObject(1,UUID.class),r.getString(2),
                        r.getObject(3,LocalDateTime.class),r.getObject(4,UUID.class)),id);
    }

    void requested(UUID id, LocalDateTime proposed) {
        var b = booking(id);
        admins("REQUEST",id,"Học viên xin đổi lịch",b.summary()+" → "+proposed.format(TIME),
                proposed.isBefore(b.start()) ? proposed.atZone(VN).toOffsetDateTime() : b.at());
    }

    void retire(UUID lesson, String kind) {
        db.update("UPDATE academy_notifications SET retired=true WHERE lesson_id=? AND kind=? AND NOT retired",lesson,kind);
    }

    void rejected(UUID id) {
        retire(id,"REQUEST");
        var b = booking(id);
        queue(b.owner(),false,"REJECTED",id,"Yêu cầu đổi lịch bị từ chối",
                b.summary()+" · Xem phản hồi trong lịch học.",OffsetDateTime.now(),null);
    }

    private void invalidate(UUID lesson) {
        retire(lesson,"REMINDER");
        retire(lesson,"REQUEST");
        // Preserve history but never retry email for an obsolete schedule.
        db.update("UPDATE academy_notifications SET next_attempt=NULL WHERE lesson_id=? AND sent_at IS NULL",lesson);
    }

    void scheduled(UUID id, String kind, int weeks, int index) {
        var b = booking(id);
        if (kind.equals("MOVED") || kind.equals("APPROVED")) invalidate(id);
        if (b.original()!=null) retire(b.original(),"MAKEUP_DUE");
        var now = OffsetDateTime.now();
        if (index==0) {
            String title = switch (kind) {
                case "MOVED" -> "Lịch học đã thay đổi";
                case "APPROVED" -> "Yêu cầu đổi lịch đã được duyệt";
                case "MAKEUP" -> "Đã xếp lịch học bù";
                default -> "Có lịch học mới";
            };
            String message = weeks>1 ? b.course()+" · Đã xếp "+weeks+" buổi hằng tuần. Xem lịch chi tiết." : b.summary();
            queue(b.owner(),false,kind,weeks>1 ? null : id,title,message,now,null);
        }
        var due = b.at().minusHours(24);
        if (due.isAfter(now))
            queue(b.owner(),false,"REMINDER",id,"Nhắc lịch học",b.summary(),due,b.at());
    }

    void cancelled(UUID id) {
        invalidate(id);
        var b = booking(id);
        queue(b.owner(),false,"CANCELLED",id,"Buổi học đã hủy",b.summary(),OffsetDateTime.now(),null);
        UUID original = b.original()==null ? id : b.original();
        admins("MAKEUP_DUE",original,"Có buổi chờ xếp bù",b.original()==null ? b.summary() : booking(original).summary(),null);
    }
}
