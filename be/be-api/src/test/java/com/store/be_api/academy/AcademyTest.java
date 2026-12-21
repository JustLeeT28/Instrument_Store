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
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;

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
                45, "Linh", "Piano 1", 1);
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
        var first = new AcademyController.Slot(UUID.fromString(a),start,60,"Mai","A",2);
        mvc.perform(post(path).header("Authorization",student).contentType("application/json").content(json.writeValueAsBytes(first)))
                .andExpect(status().isForbidden());
        mvc.perform(post(path).header("Authorization",admin).contentType("application/json").content(json.writeValueAsBytes(first)))
                .andExpect(status().isOk());
        for (var slot : List.of(
                new AcademyController.Slot(UUID.fromString(b),start.minusWeeks(1),60,"mai","B",2),
                new AcademyController.Slot(UUID.fromString(b),start.plusMinutes(15),30,"Minh","a",1),
                new AcademyController.Slot(UUID.fromString(a),start.minusMinutes(15),30,"Minh","B",1))) {
            mvc.perform(post(path).header("Authorization",admin).contentType("application/json").content(json.writeValueAsBytes(slot)))
                    .andExpect(status().isConflict());
        }
        mvc.perform(get("/academy/me").header("Authorization",other)).andExpect(jsonPath("$.lessons.length()").value(0));
        var mine = mvc.perform(get("/academy/me").header("Authorization",student))
                .andExpect(jsonPath("$.lessons.length()").value(2)).andReturn().getResponse();
        var id = json.readTree(mine.getContentAsByteArray()).at("/lessons/0/id").asText();
        var moved = new AcademyController.Slot(UUID.fromString(a),start.plusHours(1),60,"Mai","A",1);
        mvc.perform(put(path+"/"+id).header("Authorization",admin).contentType("application/json").content(json.writeValueAsBytes(moved)))
                .andExpect(status().isOk());
        mvc.perform(delete(path+"/"+id).header("Authorization",admin)).andExpect(status().isOk());
        mvc.perform(get("/academy/me").header("Authorization",student)).andExpect(jsonPath("$.lessons[0].cancelled").value(true));
    }
}
