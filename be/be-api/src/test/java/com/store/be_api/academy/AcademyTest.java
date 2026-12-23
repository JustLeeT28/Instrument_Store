package com.store.be_api.academy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.store.be_api.auth.JwtService;
import com.store.be_api.user.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:academy;MODE=PostgreSQL")
@AutoConfigureMockMvc
class AcademyTest {
    @org.junit.jupiter.api.BeforeAll
    static void directory(@Autowired org.springframework.jdbc.core.JdbcTemplate db) {
        db.update("INSERT INTO music_teachers(id,name) VALUES(101,'Linh'),(102,'An'),(103,'Mai'),(104,'Minh')");
        db.update("INSERT INTO music_rooms(id,name) VALUES(101,'Piano 1'),(102,'Violin 3'),(103,'A'),(104,'B')");
    }

    @Test
    void adminCanAddUnpublishedTeacherWithoutSpecialtyOrPhoto() throws Exception {
        var admin = token(UserRole.ADMIN);
        var input = new AcademyController.TeacherInput("Giáo viên mới","",1,"","","",true,false);
        mvc.perform(post("/admin/academy/teachers").header("Authorization",admin)
                .header("Origin","http://localhost:5173").contentType("application/json")
                .content(json.writeValueAsBytes(input)))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin","http://localhost:5173"));
        mvc.perform(get("/admin/academy").header("Authorization",admin))
                .andExpect(jsonPath("$.teachers[?(@.name == 'Giáo viên mới' && @.experience == 1 && @.published == false)]").isNotEmpty());
        postAs(admin,"/admin/academy/teachers",input,409);
    }

    @Test
    void onlyAdminManagesDirectoryAndPublishedProfilesAreOptIn() throws Exception {
        var admin = token(UserRole.ADMIN);
        var student = token(UserRole.STUDENT);
        var path = "/admin/academy/teachers";
        var teacher = new AcademyController.TeacherInput("Lan","Guitar",7,"","Nhạc viện","Đệm hát",true,true);
        var body = json.writeValueAsBytes(teacher);
        mvc.perform(post(path).header("Authorization",student).contentType("application/json").content(body))
                .andExpect(status().isForbidden());
        mvc.perform(post(path).header("Authorization",admin).contentType("application/json").content(body))
                .andExpect(status().isOk());
        var result = mvc.perform(get("/teachers")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].name").value("Lan"))
                .andReturn().getResponse();
        long teacherId = json.readTree(result.getContentAsByteArray()).get(0).get("id").asLong();
        String enrollment = enroll(student,"70000000-0000-4000-8000-000000000001");
        var slot = new AcademyController.Slot(UUID.fromString(enrollment),LocalDate.now().plusDays(15).atTime(9,0),
                45,teacherId,101,1);
        mvc.perform(post("/admin/academy/lessons").header("Authorization",admin).contentType("application/json")
                .content(json.writeValueAsBytes(slot))).andExpect(status().isOk());
        mvc.perform(put(path+"/"+teacherId).header("Authorization",admin).contentType("application/json")
                .content(json.writeValueAsBytes(new AcademyController.TeacherInput("Lan","Guitar",7,"","","",false,false))))
                .andExpect(status().isOk());
        mvc.perform(get("/teachers")).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/academy/me").header("Authorization",student))
                .andExpect(jsonPath("$.teachers.length()").value(0)).andExpect(jsonPath("$.lessons[0].teacher").value("Lan"));
        mvc.perform(post("/admin/academy/lessons").header("Authorization",admin).contentType("application/json")
                .content(json.writeValueAsBytes(new AcademyController.Slot(UUID.fromString(enrollment),
                        slot.start().plusDays(1),45,teacherId,101,1)))).andExpect(status().isConflict());
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;

    @Test
    void adminCanRegisterAnExistingStudentAndManageRooms() throws Exception {
        var admin = token(UserRole.ADMIN);
        var user = users.saveAndFlush(User.builder().email(UUID.randomUUID()+"@example.com")
                .passwordHash("unused").role(UserRole.STUDENT).build());
        String student = "Bearer "+jwt.generateToken(user);
        var registration = new AcademyController.AdminRegistration(user.getEmail(),
                UUID.fromString("70000000-0000-4000-8000-000000000003"),"Thứ tư");
        String path = "/admin/academy/enrollments";
        mvc.perform(post(path).header("Authorization",student).contentType("application/json")
                .content(json.writeValueAsBytes(registration))).andExpect(status().isForbidden());
        mvc.perform(post(path).header("Authorization",admin).contentType("application/json")
                .content(json.writeValueAsBytes(registration))).andExpect(status().isOk());
        var data = mvc.perform(get("/academy/me").header("Authorization",student)).andReturn().getResponse();
        String id = json.readTree(data.getContentAsByteArray()).at("/enrollments/0/id").asText();
        mvc.perform(put(path+"/"+id+"/availability").header("Authorization",admin).contentType("application/json")
                .content(json.writeValueAsBytes(new AcademyController.Availability("Thứ năm","Thứ tư"))))
                .andExpect(status().isOk());
        mvc.perform(get("/academy/me").header("Authorization",student))
                .andExpect(jsonPath("$.enrollments[0].availability").value("Thứ năm"));
        var room = new AcademyController.RoomInput("Studio",5,true);
        String rooms = "/admin/academy/rooms";
        mvc.perform(post(rooms).header("Authorization",student).contentType("application/json")
                .content(json.writeValueAsBytes(room))).andExpect(status().isForbidden());
        mvc.perform(post(rooms).header("Authorization",admin).contentType("application/json")
                .content(json.writeValueAsBytes(room))).andExpect(status().isOk());
        mvc.perform(post(rooms).header("Authorization",admin).contentType("application/json")
                .content(json.writeValueAsBytes(new AcademyController.RoomInput("studio",2,true))))
                .andExpect(status().isConflict());
    }

    @Autowired org.springframework.jdbc.core.JdbcTemplate db;

    @Test
    void onlyAdminCanReplaceAnOriginalLessonOnce() throws Exception {
        String admin = token(UserRole.ADMIN), owner = token(UserRole.STUDENT), other = token(UserRole.CUSTOMER);
        UUID enrollment = UUID.fromString(enroll(owner, "70000000-0000-4000-8000-000000000001"));
        UUID id = UUID.randomUUID();
        var start = LocalDate.now().minusDays(2).atTime(11,0);
        db.update("""
                INSERT INTO music_lessons(id,enrollment_id,teacher_id,room_id,teacher,room,starts_at,ends_at)
                VALUES(?,?,104,104,'Minh','B',?,?)
                """,id,enrollment,start,start.plusHours(1));
        String path = "/admin/academy/lessons/"+id;
        var next = LocalDate.now().plusDays(45).atTime(18,0);
        var slot = json.writeValueAsBytes(new AcademyController.Slot(enrollment,next,60,104,104,1));
        mvc.perform(post(path+"/makeup").header("Authorization",admin).contentType("application/json")
                .content(json.writeValueAsBytes(new AcademyController.Slot(enrollment,next,60,104,104,2))))
                .andExpect(status().isConflict());
        mvc.perform(post(path+"/makeup").header("Authorization",owner).contentType("application/json").content(slot))
                .andExpect(status().isForbidden());
        mvc.perform(post(path+"/makeup").header("Authorization",admin).contentType("application/json").content(slot))
                .andExpect(status().isOk());
        mvc.perform(post(path+"/makeup").header("Authorization",admin).contentType("application/json")
                .content(json.writeValueAsBytes(new AcademyController.Slot(enrollment,next.plusDays(2),60,104,104,1))))
                .andExpect(status().isConflict());
        var mine = mvc.perform(get("/academy/me").header("Authorization",owner))
                .andExpect(jsonPath("$.lessons[1].makeupFor").value(id.toString())).andReturn().getResponse();
        mvc.perform(get("/academy/me").header("Authorization",other))
                .andExpect(jsonPath("$.lessons.length()").value(0));
        String makeup = "/admin/academy/lessons/"+json.readTree(mine.getContentAsByteArray()).at("/lessons/1/id").asText();
        mvc.perform(post(makeup+"/makeup").header("Authorization",admin).contentType("application/json").content(slot))
                .andExpect(status().isConflict());
        mvc.perform(delete(makeup).header("Authorization",admin)).andExpect(status().isOk());
        mvc.perform(post(path+"/makeup").header("Authorization",admin).contentType("application/json").content(slot))
                .andExpect(status().isOk());
    }

    @Autowired AcademyMail mail;

    @Test
    void inboxAndRemindersRespectVisibilityOwnershipAndRescheduling() throws Exception {
        String owner = token(UserRole.STUDENT), other = token(UserRole.CUSTOMER), admin = token(UserRole.ADMIN);
        UUID enrollment = UUID.fromString(enroll(owner,"70000000-0000-4000-8000-000000000002"));
        var start = LocalDate.now().plusDays(80).atTime(13,0);
        String lessons = "/admin/academy/lessons", inbox = "/academy/notifications";
        mvc.perform(get(inbox)).andExpect(status().isUnauthorized());
        mvc.perform(get(inbox).header("Authorization",admin)).andExpect(jsonPath("$.unread").value(1));
        postAs(admin,lessons,new AcademyController.Slot(enrollment,start,60,104,104,2),200);
        var data = mvc.perform(get(inbox).header("Authorization",owner))
                .andExpect(jsonPath("$.unread").value(1)).andExpect(jsonPath("$.items.length()").value(1))
                .andReturn().getResponse();
        long notice = json.readTree(data.getContentAsByteArray()).at("/items/0/id").asLong();
        mvc.perform(put(inbox+"/"+notice+"/read").header("Authorization",other)).andExpect(status().isNotFound());
        mvc.perform(get(inbox).header("Authorization",other)).andExpect(jsonPath("$.unread").value(0));
        mvc.perform(put(inbox+"/"+notice+"/read").header("Authorization",owner)).andExpect(status().isOk());
        mvc.perform(get(inbox).header("Authorization",owner)).andExpect(jsonPath("$.unread").value(0));
        String id = planFor(owner).at("/lessons/0/id").asText();
        mvc.perform(put(lessons+"/"+id).header("Authorization",admin).contentType("application/json")
                .content(json.writeValueAsBytes(new AcademyController.Slot(enrollment,start.plusHours(2),60,104,104,1))))
                .andExpect(status().isOk());
        UUID key = UUID.fromString(id);
        org.junit.jupiter.api.Assertions.assertEquals(1,db.update("""
                UPDATE academy_notifications SET visible_at=?,next_attempt=? WHERE lesson_id=?
                AND kind='REMINDER' AND NOT retired
                """,OffsetDateTime.now().minusMinutes(1),OffsetDateTime.now().minusMinutes(1),key));
        mvc.perform(get(inbox).header("Authorization",owner)).andExpect(jsonPath("$.unread").value(2));
        var outbox = new ArrayList<org.springframework.mail.SimpleMailMessage>();
        org.springframework.mail.MailSender fake = messages -> Collections.addAll(outbox,messages);
        mail.dispatch(fake,"test@example.org");
        mail.dispatch(fake,"test@example.org");
        var reminders = outbox.stream().filter(m->m.getSubject().contains("Nhắc lịch")).toList();
        org.junit.jupiter.api.Assertions.assertEquals(1,reminders.size());
        org.junit.jupiter.api.Assertions.assertTrue(reminders.get(0).getText().contains("15:00"));
        mvc.perform(delete(lessons+"/"+id).header("Authorization",admin)).andExpect(status().isOk());
        mvc.perform(get(inbox).header("Authorization",admin))
                .andExpect(jsonPath("$.items[0].path").value("/admin/academy?view=makeup"));
        mvc.perform(put(inbox+"/read-all").header("Authorization",owner)).andExpect(status().isOk());
        mvc.perform(get(inbox).header("Authorization",owner)).andExpect(jsonPath("$.unread").value(0));
        mvc.perform(get(inbox).header("Authorization",admin)).andExpect(jsonPath("$.unread").value(2));
    }

    String token(UserRole role) {
        var user = users.saveAndFlush(User.builder().email(UUID.randomUUID()+"@example.com")
                .passwordHash("unused").role(role).build());
        return "Bearer " + jwt.generateToken(user);
    }

    String enroll(String token, String course) throws Exception {
        var body = json.writeValueAsBytes(Map.of("courseId",course,"availability","Tối thứ ba"));
        mvc.perform(post("/academy/enrollments").header("Authorization",token).contentType("application/json").content(body))
                .andExpect(status().isOk());
        mvc.perform(post("/academy/enrollments").header("Authorization",token).contentType("application/json").content(body))
                .andExpect(status().isConflict());
        var data = mvc.perform(get("/academy/me").header("Authorization",token)).andReturn().getResponse();
        return json.readTree(data.getContentAsByteArray()).at("/enrollments/0/id").asText();
    }

    @Test
    void extendCatalogAndCloseRegistration() throws Exception {
        var admin = token(UserRole.ADMIN);
        var student = token(UserRole.CUSTOMER);
        var path = "/admin/academy/courses";
        var input = new AcademyController.CourseInput("Ukulele","Hợp âm cơ bản",true);
        mvc.perform(post(path).header("Authorization",admin).contentType("application/json").content(json.writeValueAsBytes(input)))
                .andExpect(status().isOk());
        var catalog = mvc.perform(get("/courses")).andReturn().getResponse();
        var course = json.readTree(catalog.getContentAsByteArray()).at("/3/id").asText();
        var closed = new AcademyController.CourseInput("Ukulele","Hợp âm cơ bản",false);
        mvc.perform(put(path+"/"+course).header("Authorization",admin).contentType("application/json").content(json.writeValueAsBytes(closed)))
                .andExpect(status().isOk());
        mvc.perform(post("/academy/enrollments").header("Authorization",student).contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("courseId",course,"availability","Sáng thứ bảy"))))
                .andExpect(status().isConflict());
        mvc.perform(get("/courses")).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void availabilityIsPrivateAndDoesNotMoveBookedLessons() throws Exception {
        var admin = token(UserRole.ADMIN);
        var student = token(UserRole.CUSTOMER);
        var other = token(UserRole.STUDENT);
        var id = enroll(student, "70000000-0000-4000-8000-000000000002");
        var path = "/academy/enrollments/" + id + "/availability";
        var slot = new AcademyController.Slot(UUID.fromString(id), LocalDate.now().plusDays(6).atTime(10,0),
                45, 101, 101, 1);
        mvc.perform(post("/admin/academy/lessons").header("Authorization",admin).contentType("application/json")
                .content(json.writeValueAsBytes(slot))).andExpect(status().isOk());
        var body = json.writeValueAsBytes(new AcademyController.Availability("  Tối   thứ tư ", "Tối thứ ba"));
        mvc.perform(put(path).contentType("application/json").content(body)).andExpect(status().isUnauthorized());
        mvc.perform(put(path).header("Authorization",other).contentType("application/json").content(body))
                .andExpect(status().isConflict());
        for (String invalid : List.of("  ", "a".repeat(401))) {
            mvc.perform(put(path).header("Authorization",student).contentType("application/json")
                    .content(json.writeValueAsBytes(new AcademyController.Availability(invalid, "Tối thứ ba"))))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(put(path).header("Authorization",student).contentType("application/json").content(body))
                .andExpect(status().isOk());
        mvc.perform(put(path).header("Authorization",student).contentType("application/json").content(body))
                .andExpect(status().isConflict());
        mvc.perform(get("/academy/me").header("Authorization",student))
                .andExpect(jsonPath("$.enrollments[0].availability").value("Tối thứ tư"))
                .andExpect(jsonPath("$.lessons.length()").value(1))
                .andExpect(jsonPath("$.lessons[0].start").value(slot.start().toString()+":00"));
    }

    @Test
    void changeRequestsRespectOwnershipAndRecheckAvailability() throws Exception {
        String owner = token(UserRole.STUDENT), other = token(UserRole.CUSTOMER), admin = token(UserRole.ADMIN);
        var enrollment = UUID.fromString(enroll(owner,"70000000-0000-4000-8000-000000000003"));
        var start = LocalDate.now().plusDays(14).atTime(11,0);
        String lessons = "/admin/academy/lessons";
        var slot = new AcademyController.Slot(enrollment,start,45,102,102,2);
        mvc.perform(post(lessons).header("Authorization",admin).contentType("application/json")
                .content(json.writeValueAsBytes(slot))).andExpect(status().isOk());
        var data = planFor(owner);
        String lesson = data.at("/lessons/0/id").asText();
        String path = "/academy/lessons/"+lesson+"/changes";
        var request = new AcademyController.Proposal(start,start.plusWeeks(1),"Thi học kỳ");
        postAs(other,path,request,409);
        postAs(owner,path,new AcademyController.Proposal(start,start,"Lỗi"),400);
        postAs(owner,path,request,200);
        postAs(owner,path,request,409);
        var change = planFor(owner).at("/changes/0/id").asText();
        org.junit.jupiter.api.Assertions.assertEquals(0,planFor(other).get("changes").size());
        String review = "/admin/academy/changes/"+change+"/review";
        String withdraw = "/academy/changes/"+change+"/withdraw";
        var approve = Map.of("approve",true);
        postAs(owner,review,approve,403);
        postAs(other,withdraw,Map.of(),409);
        postAs(admin,review,approve,409);
        org.junit.jupiter.api.Assertions.assertEquals("PENDING",planFor(owner).at("/changes/0/status").asText());
        postAs(owner,withdraw,Map.of(),200);
        postAs(admin,review,approve,409);

        var available = new AcademyController.Proposal(start,start.plusHours(2),"Bận học");
        postAs(owner,path,available,200);
        review = "/admin/academy/changes/"+planFor(owner).at("/changes/0/id").asText()+"/review";
        postAs(admin,review,Map.of("approve",false),400);
        postAs(admin,review,Map.of("approve",false,"response","Giáo viên bận"),200);
        org.junit.jupiter.api.Assertions.assertEquals("Giáo viên bận",planFor(owner).at("/changes/0/response").asText());
        postAs(owner,path,available,200);
        review = "/admin/academy/changes/"+planFor(owner).at("/changes/0/id").asText()+"/review";
        postAs(admin,review,approve,200);
        postAs(admin,review,approve,409);
        mvc.perform(get("/academy/me").header("Authorization",owner))
                .andExpect(jsonPath("$.lessons[0].start").value(start.plusHours(2)+":00"))
                .andExpect(jsonPath("$.lessons[0].end").value(start.plusHours(2).plusMinutes(45)+":00"))
                .andExpect(jsonPath("$.changes[0].status").value("APPROVED"));
        postAs(owner,path,request,409);
        postAs(owner,path,new AcademyController.Proposal(start.plusHours(2),start,"Xin đổi lại"),200);
        mvc.perform(delete(lessons+"/"+lesson).header("Authorization",admin)).andExpect(status().isOk());
        org.junit.jupiter.api.Assertions.assertEquals("SUPERSEDED",planFor(owner).at("/changes/0/status").asText());
    }

    private com.fasterxml.jackson.databind.JsonNode planFor(String token) throws Exception {
        return json.readTree(mvc.perform(get("/academy/me").header("Authorization",token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
    }

    private void postAs(String token, String path, Object body, int code) throws Exception {
        mvc.perform(post(path).header("Authorization",token).contentType("application/json")
                .content(json.writeValueAsBytes(body))).andExpect(status().is(code));
    }

    @Test
    void calendar() throws Exception {
        var admin = token(UserRole.ADMIN);
        var student = token(UserRole.CUSTOMER);
        var other = token(UserRole.STUDENT);
        var catalog = mvc.perform(get("/courses")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andReturn().getResponse();
        var guitar = json.readTree(catalog.getContentAsByteArray()).at("/0/id").asText();
        mvc.perform(get("/academy/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/admin/academy").header("Authorization",student)).andExpect(status().isForbidden());
        var a = enroll(student,guitar);
        var b = enroll(other,guitar);
        var start = LocalDate.now().plusDays(10).atTime(15,0);
        String path = "/admin/academy/lessons";
        var first = new AcademyController.Slot(UUID.fromString(a),start,60,103,103,2);
        mvc.perform(post(path).header("Authorization",student).contentType("application/json").content(json.writeValueAsBytes(first)))
                .andExpect(status().isForbidden());
        mvc.perform(post(path).header("Authorization",admin).contentType("application/json").content(json.writeValueAsBytes(first)))
                .andExpect(status().isOk());
        for (var slot : List.of(
                new AcademyController.Slot(UUID.fromString(b),start.minusWeeks(1),60,103,104,2),
                new AcademyController.Slot(UUID.fromString(b),start.plusMinutes(15),30,104,103,1),
                new AcademyController.Slot(UUID.fromString(a),start.minusMinutes(15),30,104,104,1))) {
            mvc.perform(post(path).header("Authorization",admin).contentType("application/json").content(json.writeValueAsBytes(slot)))
                    .andExpect(status().isConflict());
        }
        mvc.perform(get("/academy/me").header("Authorization",other)).andExpect(jsonPath("$.lessons.length()").value(0));
        var mine = mvc.perform(get("/academy/me").header("Authorization",student))
                .andExpect(jsonPath("$.lessons.length()").value(2)).andReturn().getResponse();
        var id = json.readTree(mine.getContentAsByteArray()).at("/lessons/0/id").asText();
        var moved = new AcademyController.Slot(UUID.fromString(a),start.plusHours(1),60,103,103,1);
        mvc.perform(put(path+"/"+id).header("Authorization",admin).contentType("application/json").content(json.writeValueAsBytes(moved)))
                .andExpect(status().isOk());
        mvc.perform(delete(path+"/"+id).header("Authorization",admin)).andExpect(status().isOk());
        mvc.perform(get("/academy/me").header("Authorization",student)).andExpect(jsonPath("$.lessons[0].cancelled").value(true));
    }
}
