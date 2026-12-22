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

    public record CourseInput(String title, String description, boolean accepting) {}
    public record Registration(UUID courseId, String availability) {}
    public record Slot(UUID enrollmentId, LocalDateTime start, int minutes, String teacher, String room, int weeks) {}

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

    @PutMapping("/admin/academy/lessons/{id}")
    public void move(@PathVariable UUID id, @RequestBody Slot slot) { service.schedule(id, slot); }

    @DeleteMapping("/admin/academy/lessons/{id}")
    public void cancel(@PathVariable UUID id) { service.cancel(id); }
}
