package edu.campus.venue;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.hibernate.Hibernate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@Transactional(readOnly = true)
class ActivityController {
    private final CampusActivityRepository activities;
    private final ActivityEnrollmentRepository enrollments;
    private final VenueRepository venues;
    private final BookingService accounts;
    private final Clock clock;

    ActivityController(CampusActivityRepository activities, ActivityEnrollmentRepository enrollments,
                       VenueRepository venues, BookingService accounts, Clock clock) {
        this.activities = activities;
        this.enrollments = enrollments;
        this.venues = venues;
        this.accounts = accounts;
        this.clock = clock;
    }

    @GetMapping("/api/activities")
    List<ActivityView> studentList(Principal principal) {
        AppUser user = accounts.currentUser(principal.getName());
        Map<Long, ActivityEnrollment> mine = new HashMap<>();
        for (ActivityEnrollment enrollment : enrollments.findByStudentId(user.id)) {
            mine.put(enrollment.activity.getId(), enrollment);
        }
        return list(mine, false, false);
    }

    @GetMapping("/api/admin/activities")
    List<ActivityView> adminList(@RequestParam(defaultValue = "false") boolean includeDeleted) {
        return list(Map.of(), true, includeDeleted);
    }

    @PostMapping("/api/admin/activities")
    @ResponseStatus(CREATED)
    @Transactional
    ActivityView add(Principal principal, @Valid @RequestBody ActivityForm form) {
        CampusActivity activity = new CampusActivity();
        activity.organizer = accounts.currentUser(principal.getName());
        apply(activity, form);
        return ActivityView.from(activities.save(activity), 0, null, LocalDateTime.now(clock));
    }

    @PutMapping("/api/admin/activities/{id}")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    ActivityView update(@PathVariable Long id, @Valid @RequestBody ActivityForm form) {
        CampusActivity activity = locked(id);
        if (activity.deleted) throw new ResponseStatusException(CONFLICT, "请先恢复活动");
        long count = enrollments.countByActivityIdAndActiveTrue(id);
        if (form.capacity() < count) {
            throw new ResponseStatusException(CONFLICT, "名额不能少于已报名人数");
        }
        apply(activity, form);
        return ActivityView.from(activity, count, null, LocalDateTime.now(clock));
    }

    @DeleteMapping("/api/admin/activities/{id}") @ResponseStatus(NO_CONTENT)
    @Transactional(isolation = Isolation.READ_COMMITTED)
    void deleteActivity(@PathVariable Long id) {
        CampusActivity activity = locked(id);
        if (enrollments.countByActivityIdAndActiveTrue(id) > 0) throw new ResponseStatusException(CONFLICT, "请先取消有效报名后再删除活动");
        activity.deleted = true;
    }
    @PostMapping("/api/admin/activities/{id}/restore") @ResponseStatus(NO_CONTENT)
    @Transactional(isolation = Isolation.READ_COMMITTED)
    void restoreActivity(@PathVariable Long id) {
        CampusActivity activity = locked(id);
        if (activity.venue.isDeleted()) throw new ResponseStatusException(CONFLICT, "请先恢复所属场馆");
        activity.deleted = false;
    }
    @GetMapping("/api/admin/activities/{id}/enrollments")
    List<RosterEntry> roster(@PathVariable Long id) {
        if (!activities.existsById(id)) throw new ResponseStatusException(NOT_FOUND, "活动不存在");
        return enrollments.findByActivityIdOrderByRegisteredAtAscIdAsc(id).stream()
                .map(entry -> new RosterEntry(entry.id, entry.student.getDisplayName(), entry.active,
                        entry.registeredAt, entry.cancelledAt))
                .toList();
    }

    @DeleteMapping("/api/admin/activities/{id}/enrollments/{enrollmentId}")
    @ResponseStatus(NO_CONTENT)
    @Transactional(isolation = Isolation.READ_COMMITTED)
    void cancelEnrollment(@PathVariable Long id, @PathVariable Long enrollmentId) {
        locked(id);
        ActivityEnrollment entry = enrollments.findById(enrollmentId)
                .filter(e -> e.activity.getId().equals(id))
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "报名记录不存在"));
        if (entry.active) { entry.active = false; entry.cancelledAt = LocalDateTime.now(clock); }
    }

    @PostMapping("/api/activities/{id}/enroll")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    ActivityView enroll(Principal principal, @PathVariable Long id) {
        AppUser student = student(principal);
        CampusActivity activity = locked(id);
        LocalDateTime now = LocalDateTime.now(clock);
        if (activity.deleted || activity.venue.isDeleted() || !activity.published || !now.isBefore(activity.signupDeadline)) {
            throw new ResponseStatusException(CONFLICT, "活动未开放报名");
        }
        ActivityEnrollment entry = enrollments.findByActivityIdAndStudentId(id, student.id)
                .orElseGet(ActivityEnrollment::new);
        if (entry.active) throw new ResponseStatusException(CONFLICT, "你已经报名该活动");
        long count = enrollments.countByActivityIdAndActiveTrue(id);
        if (count >= activity.capacity) throw new ResponseStatusException(CONFLICT, "活动名额已满");
        entry.activity = activity;
        entry.student = student;
        entry.active = true;
        entry.registeredAt = now;
        entry.cancelledAt = null;
        enrollments.save(entry);
        return ActivityView.from(activity, count + 1, entry, now);
    }

    @DeleteMapping("/api/activities/{id}/enroll")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    ActivityView cancel(Principal principal, @PathVariable Long id) {
        AppUser student = student(principal);
        CampusActivity activity = locked(id);
        LocalDateTime now = LocalDateTime.now(clock);
        if (!now.isBefore(activity.startsAt)) throw new ResponseStatusException(CONFLICT, "活动开始后不能取消报名");
        ActivityEnrollment entry = enrollments.findByActivityIdAndStudentId(id, student.id)
                .filter(enrollment -> enrollment.active)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "未找到有效报名"));
        entry.active = false;
        entry.cancelledAt = now;
        return ActivityView.from(activity, enrollments.countByActivityIdAndActiveTrue(id), entry, now);
    }

    private List<ActivityView> list(Map<Long, ActivityEnrollment> mine, boolean admin, boolean includeDeleted) {
        LocalDateTime now = LocalDateTime.now(clock);
        Map<Long, Long> totals = enrollments.countActiveByActivity().stream()
                .collect(Collectors.toMap(ActivityEnrollmentRepository.ActivityCount::getActivityId,
                        ActivityEnrollmentRepository.ActivityCount::getTotal));
        return activities.findAllByOrderByStartsAtAscIdAsc().stream()
                .map(activity -> Hibernate.unproxy(activity, CampusActivity.class))
                .filter(activity -> (admin ? includeDeleted || !activity.deleted : !activity.deleted && !activity.venue.isDeleted()))
                .map(activity -> ActivityView.from(activity, totals.getOrDefault(activity.id, 0L), mine.get(activity.id), now))
                .toList();
    }

    private void apply(CampusActivity activity, ActivityForm form) {
        LocalDateTime now = LocalDateTime.now(clock);
        // 编辑旧活动时允许保留已过的原时间，但不能新设过去的时间。
        if (!form.startsAt().equals(activity.startsAt) && !form.startsAt().isAfter(now)) {
            throw new ResponseStatusException(BAD_REQUEST, "活动开始时间须晚于当前时间");
        }
        if (!form.endsAt().isAfter(form.startsAt())) {
            throw new ResponseStatusException(BAD_REQUEST, "活动结束时间必须晚于开始时间");
        }
        if (!form.endsAt().equals(activity.endsAt) && !form.endsAt().isAfter(now)) {
            throw new ResponseStatusException(BAD_REQUEST, "活动结束时间须晚于当前时间");
        }
        if (!form.signupDeadline().equals(activity.signupDeadline) && !form.signupDeadline().isAfter(now)) {
            throw new ResponseStatusException(BAD_REQUEST, "报名截止时间须晚于当前时间");
        }
        if (form.signupDeadline().isAfter(form.startsAt())) {
            throw new ResponseStatusException(BAD_REQUEST, "报名截止时间不能晚于活动开始时间");
        }
        activity.venue = venues.findById(form.venueId())
                .filter(v -> !v.deleted).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "活动场馆不存在"));
        activity.name = form.name().trim();
        activity.description = form.description().trim();
        activity.capacity = form.capacity();
        activity.startsAt = form.startsAt();
        activity.endsAt = form.endsAt();
        activity.signupDeadline = form.signupDeadline();
        activity.published = form.published();
    }

    private CampusActivity locked(Long id) {
        return activities.lockById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "活动不存在"));
    }

    private AppUser student(Principal principal) {
        AppUser user = accounts.currentUser(principal.getName());
        if (!user.role.equals("STUDENT")) throw new ResponseStatusException(FORBIDDEN, "请用学生账号报名");
        return user;
    }

    record ActivityForm(@NotNull Long venueId, @NotBlank @Size(max = 80) String name,
                        @NotBlank @Size(max = 800) String description, @Min(1) @Max(1000) int capacity,
                        @NotNull LocalDateTime startsAt, @NotNull LocalDateTime endsAt,
                        @NotNull LocalDateTime signupDeadline, boolean published) {}

    record RosterEntry(Long id, String studentName, boolean active, LocalDateTime registeredAt, LocalDateTime cancelledAt) {}

    record ActivityView(Long id, Long venueId, String venueName, String campus, String organizer, String name,
                        String description, int capacity, long enrolledCount, LocalDateTime startsAt, LocalDateTime endsAt,
                        LocalDateTime signupDeadline, boolean published, String status, String myEnrollment,
                        boolean canEnroll, boolean canCancel, boolean deleted) {
        static ActivityView from(CampusActivity a, long count, ActivityEnrollment mine, LocalDateTime now) {
            String status;
            if (!now.isBefore(a.endsAt)) status = "ENDED";
            else if (!now.isBefore(a.startsAt)) status = "ONGOING";
            else if (!a.published) status = "HIDDEN";
            else if (!now.isBefore(a.signupDeadline)) status = "CLOSED";
            else if (count >= a.capacity) status = "FULL";
            else status = "OPEN";
            String mineStatus = mine == null ? "NONE" : mine.active ? "ENROLLED" : "CANCELLED";
            return new ActivityView(a.id, a.venue.getId(), a.venue.getName(), a.venue.getCampus(), a.organizer.getDisplayName(),
                    a.name, a.description, a.capacity, count, a.startsAt, a.endsAt, a.signupDeadline, a.published,
                    status, mineStatus, status.equals("OPEN") && !mineStatus.equals("ENROLLED"),
                    mineStatus.equals("ENROLLED") && now.isBefore(a.startsAt), a.deleted);
        }
    }
}
