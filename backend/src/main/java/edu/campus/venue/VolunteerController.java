package edu.campus.venue;

import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.time.*;
import java.util.List;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@Transactional(readOnly=true)
class VolunteerController {
    private final EntityManager db;
    private final UserRepository users;
    private final BookingService accounts;
    private final VenueRepository venues;
    private final Clock clock;

    VolunteerController(EntityManager db, UserRepository users, BookingService accounts, VenueRepository venues, Clock clock) {
        this.db = db;
        this.users = users;
        this.accounts = accounts;
        this.venues = venues;
        this.clock = clock;
    }

    record PositionForm(@NotNull Long venueId, @NotBlank @Size(max=80) String title,
                        @NotBlank @Size(max=600) String description) {}
    record ShiftForm(@NotNull LocalDateTime startsAt, @NotNull LocalDateTime endsAt, @Min(1) @Max(200) int capacity) {}
    record AttendanceForm(@NotNull @Min(0) Integer minutes) {}
    record ShiftView(Long id, LocalDateTime startsAt, LocalDateTime endsAt, int capacity, long enrolled,
                     VolunteerSignup.State myStatus, int myMinutes, boolean canEnroll, boolean canCancel,
                     boolean canConfirm, long plannedMinutes) {}
    record PositionView(Long id, String title, String description, String venueName, String campus, List<ShiftView> shifts) {}
    record RosterEntry(Long id, String studentName, VolunteerSignup.State status, int serviceMinutes,
                       String confirmedBy, LocalDateTime confirmedAt) {}
    record Portal(List<PositionView> positions, long totalMinutes) {}

    @GetMapping("/api/volunteering")
    Portal portal(Principal principal) {
        AppUser actor = accounts.currentUser(principal.getName());
        var mine = db.createQuery("from VolunteerSignup s where s.student.id = :id", VolunteerSignup.class)
                .setParameter("id", actor.id).getResultList();
        var mineByShift = new java.util.HashMap<Long, VolunteerSignup>();
        mine.forEach(entry -> mineByShift.put(entry.shift.id, entry));
        var counts = new java.util.HashMap<Long, Long>();
        db.createQuery("""
                select s.shift.id, count(s) from VolunteerSignup s where s.state <> :cancelled group by s.shift.id
                """, Object[].class).setParameter("cancelled", VolunteerSignup.State.CANCELLED).getResultList()
                .forEach(row -> counts.put((Long) row[0], (Long) row[1]));
        var shiftsByPosition = new java.util.HashMap<Long, List<ShiftView>>();
        LocalDateTime now = LocalDateTime.now(clock);
        for (VolunteerShift shift : db.createQuery("from VolunteerShift order by startsAt, id", VolunteerShift.class).getResultList()) {
            var entry = mineByShift.get(shift.id);
            long enrolled = counts.getOrDefault(shift.id, 0L);
            boolean active = entry != null && entry.state == VolunteerSignup.State.ENROLLED;
            boolean future = now.isBefore(shift.startsAt);
            boolean canEnroll = "STUDENT".equals(actor.role) && future && !shift.position.venue.isDeleted()
                    && !active && enrolled < shift.capacity;
            shiftsByPosition.computeIfAbsent(shift.position.id, key -> new java.util.ArrayList<>())
                    .add(new ShiftView(shift.id, shift.startsAt, shift.endsAt, shift.capacity, enrolled,
                            entry == null ? null : entry.state, entry == null ? 0 : entry.serviceMinutes,
                            canEnroll, active && future, !now.isBefore(shift.endsAt), plannedMinutes(shift)));
        }
        var positions = db.createQuery("from VolunteerPosition order by id desc", VolunteerPosition.class).getResultList()
                .stream().map(p -> new PositionView(p.id, p.title, p.description, p.venue.getName(), p.venue.getCampus(),
                        shiftsByPosition.getOrDefault(p.id, List.of()))).toList();
        return new Portal(positions, mine.stream().mapToLong(entry -> entry.serviceMinutes).sum());
    }

    @PostMapping("/api/admin/volunteering/positions") @ResponseStatus(CREATED) @Transactional
    Long addPosition(Principal principal, @Valid @RequestBody PositionForm form) {
        VolunteerPosition position = new VolunteerPosition();
        position.venue = venues.findById(form.venueId()).filter(v -> !v.deleted)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场馆不存在"));
        position.organizer = accounts.currentUser(principal.getName());
        position.title = form.title().strip();
        position.description = form.description().strip();
        db.persist(position);
        return position.id;
    }

    @PostMapping("/api/admin/volunteering/positions/{id}/shifts") @ResponseStatus(CREATED) @Transactional
    Long addShift(@PathVariable Long id, @Valid @RequestBody ShiftForm form) {
        var position = db.find(VolunteerPosition.class, id);
        if (position == null || position.venue.isDeleted()) throw new ResponseStatusException(NOT_FOUND, "岗位场馆不存在");
        long minutes = Duration.between(form.startsAt(), form.endsAt()).toMinutes();
        if (!form.startsAt().isAfter(LocalDateTime.now(clock)) || minutes < 1 || minutes > 24 * 60) {
            throw new ResponseStatusException(BAD_REQUEST, "请选择尚未开始且时长为 1 分钟至 24 小时的班次");
        }
        var shift = new VolunteerShift();
        shift.position = position;
        shift.startsAt = form.startsAt();
        shift.endsAt = form.endsAt();
        shift.capacity = form.capacity();
        db.persist(shift);
        return shift.id;
    }

    @PostMapping("/api/volunteering/shifts/{id}/signup") @ResponseStatus(NO_CONTENT)
    @Transactional(isolation=Isolation.READ_COMMITTED)
    void enroll(Principal principal, @PathVariable Long id) {
        AppUser actor = lockedStudent(principal);
        VolunteerShift shift = shift(id, LockModeType.PESSIMISTIC_WRITE);
        LocalDateTime now = LocalDateTime.now(clock);
        if (!now.isBefore(shift.startsAt) || shift.position.venue.isDeleted()) {
            throw new ResponseStatusException(CONFLICT, "班次未开放报名");
        }
        VolunteerSignup entry = findSignup(id, actor.id);
        if (entry != null && entry.state == VolunteerSignup.State.ENROLLED) {
            throw new ResponseStatusException(CONFLICT, "你已报名该班次");
        }
        long count = db.createQuery("select count(s) from VolunteerSignup s where s.shift.id = :id and s.state = :active", Long.class)
                .setParameter("id", id).setParameter("active", VolunteerSignup.State.ENROLLED).getSingleResult();
        if (count >= shift.capacity) throw new ResponseStatusException(CONFLICT, "班次名额已满");
        boolean conflict = !db.createQuery("""
                select s.id from VolunteerSignup s where s.student.id = :student and s.state = :active
                and s.shift.startsAt < :end and s.shift.endsAt > :start
                """, Long.class).setParameter("student", actor.id).setParameter("active", VolunteerSignup.State.ENROLLED)
                .setParameter("start", shift.startsAt).setParameter("end", shift.endsAt).setMaxResults(1).getResultList().isEmpty();
        if (conflict) throw new ResponseStatusException(CONFLICT, "与已报名的班次时间重叠");
        if (entry == null) {
            entry = new VolunteerSignup();
            entry.shift = shift;
            entry.student = actor;
            entry.createdAt = now;
            db.persist(entry);
        } else {
            entry.state = VolunteerSignup.State.ENROLLED;
            entry.createdAt = now;
        }
    }

    @DeleteMapping("/api/volunteering/shifts/{id}/signup") @ResponseStatus(NO_CONTENT)
    @Transactional(isolation=Isolation.READ_COMMITTED)
    void cancel(Principal principal, @PathVariable Long id) {
        AppUser actor = lockedStudent(principal);
        VolunteerShift shift = shift(id, LockModeType.PESSIMISTIC_WRITE);
        if (!LocalDateTime.now(clock).isBefore(shift.startsAt)) throw new ResponseStatusException(CONFLICT, "班次开始后不能取消");
        var entry = findSignup(id, actor.id);
        if (entry == null || entry.state != VolunteerSignup.State.ENROLLED) throw new ResponseStatusException(NOT_FOUND, "未报名该班次");
        entry.state = VolunteerSignup.State.CANCELLED;
    }

    @GetMapping("/api/admin/volunteering/shifts/{id}/roster")
    List<RosterEntry> roster(@PathVariable Long id) {
        shift(id, LockModeType.NONE);
        return db.createQuery("from VolunteerSignup s where s.shift.id = :id order by s.id", VolunteerSignup.class)
                .setParameter("id", id).getResultList().stream().map(VolunteerController::view).toList();
    }

    @PostMapping("/api/admin/volunteering/shifts/{id}/roster/{entryId}") @ResponseStatus(NO_CONTENT)
    @Transactional(isolation=Isolation.READ_COMMITTED)
    void confirm(Principal principal, @PathVariable Long id, @PathVariable Long entryId,
                 @Valid @RequestBody AttendanceForm form) {
        AppUser admin = users.lockByUsername(principal.getName())
                .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED, "请先登录"));
        VolunteerShift shift = shift(id, LockModeType.PESSIMISTIC_WRITE);
        LocalDateTime now = LocalDateTime.now(clock);
        if (now.isBefore(shift.endsAt)) throw new ResponseStatusException(CONFLICT, "班次结束后才能确认服务时长");
        var entry = db.find(VolunteerSignup.class, entryId);
        if (entry == null || !id.equals(entry.shift.id)) throw new ResponseStatusException(NOT_FOUND, "报名记录不存在");
        if (entry.state != VolunteerSignup.State.ENROLLED) throw new ResponseStatusException(CONFLICT, "该报名已处理");
        int minutes = form.minutes();
        if (minutes > plannedMinutes(shift)) throw new ResponseStatusException(BAD_REQUEST, "服务时长不能超过班次时长");
        entry.state = minutes == 0 ? VolunteerSignup.State.ABSENT : VolunteerSignup.State.COMPLETED;
        entry.serviceMinutes = minutes;
        entry.confirmedBy = admin;
        entry.confirmedAt = now;
    }

    private AppUser lockedStudent(Principal principal) {
        AppUser actor = users.lockByUsername(principal.getName())
                .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED, "请先登录"));
        if (!"STUDENT".equals(actor.role)) throw new ResponseStatusException(FORBIDDEN, "仅学生可以报名");
        return actor;
    }
    private VolunteerShift shift(Long id, LockModeType lock) {
        var shift = db.find(VolunteerShift.class, id, lock);
        if (shift == null) throw new ResponseStatusException(NOT_FOUND, "班次不存在");
        return shift;
    }
    private VolunteerSignup findSignup(Long shift, Long actor) {
        return db.createQuery("from VolunteerSignup s where s.shift.id = :id and s.student.id = :student", VolunteerSignup.class)
                .setParameter("id", shift).setParameter("student", actor).getResultList().stream().findFirst().orElse(null);
    }
    private static long plannedMinutes(VolunteerShift shift) {
        return Duration.between(shift.startsAt, shift.endsAt).toMinutes();
    }
    private static RosterEntry view(VolunteerSignup entry) {
        return new RosterEntry(entry.id, entry.student.getDisplayName(), entry.state, entry.serviceMinutes,
                entry.confirmedBy == null ? null : entry.confirmedBy.getDisplayName(), entry.confirmedAt);
    }
}
