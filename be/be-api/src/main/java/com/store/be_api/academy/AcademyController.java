package com.store.be_api.academy;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class AcademyController {
    private final AcademyService service;
    private final AcademyNotifications notifications;

    @GetMapping("/academy/notifications")
    public AcademyNotifications.Inbox inbox(Principal user, @RequestParam(defaultValue="0") int offset) {
        return notifications.inbox(service.student(user.getName()),offset);
    }

    @PutMapping("/academy/notifications/{id}/read")
    public void read(Principal user, @PathVariable long id) {
        notifications.read(service.student(user.getName()),id);
    }

    @PutMapping("/academy/notifications/read-all")
    public void readAll(Principal user) {
        notifications.read(service.student(user.getName()),null);
    }

    public record CourseInput(String title, String description, boolean accepting) {}
    public record Registration(UUID courseId, String availability) {}
    public record Slot(UUID enrollmentId, LocalDateTime start, int minutes, long teacherId, long roomId, int weeks) {}
    public record TeacherInput(String name, String specialty, int experience, String photo,
                               String credentials, String bio, boolean active, boolean published) {}
    public record RoomInput(String name, int capacity, boolean active) {}
    public record AdminRegistration(String email, UUID courseId, String availability) {}

    @GetMapping("/teachers")
    public List<AcademyService.Teacher> teachers() { return service.teachers(true); }

    @PostMapping("/admin/academy/teachers")
    public void createTeacher(@RequestBody TeacherInput input) { service.saveTeacher(null, input); }

    @PutMapping("/admin/academy/teachers/{id}")
    public void editTeacher(@PathVariable long id, @RequestBody TeacherInput input) { service.saveTeacher(id, input); }

    @PostMapping("/admin/academy/rooms")
    public void createRoom(@RequestBody RoomInput input) { service.saveRoom(null, input); }

    @PutMapping("/admin/academy/rooms/{id}")
    public void editRoom(@PathVariable long id, @RequestBody RoomInput input) { service.saveRoom(id, input); }

    @PostMapping("/admin/academy/enrollments")
    public void register(@RequestBody AdminRegistration input) { service.register(input); }

    @PutMapping("/admin/academy/enrollments/{id}/availability")
    public void availability(@PathVariable UUID id, @RequestBody Availability input) {
        service.updateAvailability(null, id, input);
    }

    @GetMapping("/courses")
    public List<AcademyService.Course> catalog() { return service.courses(true); }

    @GetMapping("/academy/me")
    public AcademyService.Plan mine(Principal user) { return service.plan(service.student(user.getName())); }

    @PostMapping("/academy/enrollments")
    public void enroll(Principal user, @RequestBody Registration input) {
        service.enroll(service.student(user.getName()), input);
    }

    public record Availability(String availability, String previous) {}

    @PutMapping("/academy/enrollments/{id}/availability")
    public void updateAvailability(Principal user, @PathVariable UUID id, @RequestBody Availability input) {
        service.updateAvailability(service.student(user.getName()), id, input);
    }

    public record Proposal(LocalDateTime original, LocalDateTime proposed, String reason) {}
    public record Decision(Boolean approve, String response) {}

    @PostMapping("/academy/lessons/{id}/changes")
    public void propose(Principal user, @PathVariable UUID id, @RequestBody Proposal input) {
        service.propose(service.student(user.getName()), id, input);
    }

    @PostMapping("/academy/changes/{id}/withdraw")
    public void withdraw(Principal user, @PathVariable UUID id) {
        service.withdraw(service.student(user.getName()), id);
    }

    @PostMapping("/admin/academy/changes/{id}/review")
    public void review(Principal user, @PathVariable UUID id, @RequestBody Decision input) {
        service.review(service.student(user.getName()), id, input);
    }

    @GetMapping("/admin/academy")
    public AcademyService.Plan overview() { return service.plan(null); }

    @PostMapping("/admin/academy/courses")
    public void add(@RequestBody CourseInput input) { service.saveCourse(null, input); }

    @PutMapping("/admin/academy/courses/{id}")
    public void update(@PathVariable UUID id, @RequestBody CourseInput input) { service.saveCourse(id, input); }

    @PostMapping("/admin/academy/lessons")
    public void schedule(@RequestBody Slot slot) { service.schedule(null, slot); }

    @PostMapping("/admin/academy/lessons/{id}/makeup")
    public void makeup(@PathVariable UUID id, @RequestBody Slot slot) { service.makeup(id, slot); }

    @PutMapping("/admin/academy/lessons/{id}")
    public void move(@PathVariable UUID id, @RequestBody Slot slot) { service.schedule(id, slot); }

    @DeleteMapping("/admin/academy/lessons/{id}")
    public void cancel(@PathVariable UUID id) { service.cancel(id); }
}
