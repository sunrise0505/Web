package edu.campus.venue;

import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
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
    private final NotificationService notifications;

    VolunteerController(EntityManager db, UserRepository users, BookingService accounts, VenueRepository venues, Clock clock, NotificationService notifications) {
        this.db = db;
        this.users = users;
        this.accounts = accounts;
        this.venues = venues;
        this.clock = clock;
        this.notifications = notifications;
    }

    record PositionForm(@NotNull Long venueId, @NotBlank @Size(max=80) String title,
                        @NotBlank @Size(max=600) String description,
                        @NotEmpty List<@NotNull @Valid ShiftForm> shifts) {}
    record ShiftForm(@NotNull LocalDateTime startsAt, @NotNull LocalDateTime endsAt,
                     @NotNull @Digits(integer=3, fraction=0) @Min(1) @Max(200) BigDecimal capacity,
                     @NotNull @Digits(integer=4, fraction=0) @Min(1) @Max(1440) BigDecimal creditMinutes) {}
    record AttendanceForm(@NotNull @Min(0) Integer minutes) {}
    record ShiftView(Long id, LocalDateTime startsAt, LocalDateTime endsAt, int capacity, long enrolled,
                     VolunteerSignup.State myStatus, int myMinutes, boolean canEnroll, boolean canCancel,
                     boolean canConfirm, long plannedMinutes, int creditMinutes, boolean deleted) {}
    record PositionView(Long id, String title, String description, String venueName, String campus, List<ShiftView> shifts, boolean deleted) {}
    record RosterEntry(Long id, String studentName, VolunteerSignup.State status, int serviceMinutes,
                       String confirmedBy, LocalDateTime confirmedAt) {}
    record Portal(List<PositionView> positions, long totalMinutes) {}

    @GetMapping("/api/volunteering")
    Portal portal(Principal principal, @RequestParam(defaultValue="false") boolean includeDeleted,
                  @RequestParam(defaultValue="false") boolean mineOnly) {
        AppUser actor = accounts.currentUser(principal.getName());
        boolean admin = "ADMIN".equals(actor.role);
        boolean showDeleted = admin && includeDeleted;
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
            boolean hidden = shift.deleted || shift.position.deleted;
            if (!admin && mineOnly) {
                if (entry == null) continue;
            } else if (hidden && !showDeleted) continue;
            long enrolled = counts.getOrDefault(shift.id, 0L);
            boolean active = entry != null && entry.state == VolunteerSignup.State.ENROLLED;
            boolean future = now.isBefore(shift.startsAt);
            boolean canEnroll = !hidden && "STUDENT".equals(actor.role) && future && !shift.position.venue.isDeleted()
                    && !active && enrolled < shift.capacity;
            shiftsByPosition.computeIfAbsent(shift.position.id, key -> new java.util.ArrayList<>())
                    .add(new ShiftView(shift.id, shift.startsAt, shift.endsAt, shift.capacity, enrolled,
                            entry == null ? null : entry.state, entry == null ? 0 : entry.serviceMinutes,
                            canEnroll, active && future, !now.isBefore(shift.endsAt), plannedMinutes(shift), shift.creditMinutes, shift.deleted));
        }
        var positions = db.createQuery("from VolunteerPosition order by id desc", VolunteerPosition.class).getResultList()
                .stream().filter(p -> admin ? showDeleted || !p.deleted : shiftsByPosition.containsKey(p.id))
                .map(p -> new PositionView(p.id, p.title, p.description, p.venue.getName(), p.venue.getCampus(),
                        shiftsByPosition.getOrDefault(p.id, List.of()), p.deleted)).toList();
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
        var now = LocalDateTime.now(clock);
        var windows = new java.util.HashSet<List<LocalDateTime>>();
        for (int index = 0; index < form.shifts().size(); index++) {
            var shift = form.shifts().get(index);
            String label = "班次 " + (index + 1) + "：";
            validateShift(shift, now, label);
            if (!windows.add(List.of(shift.startsAt(), shift.endsAt()))) {
                throw new ResponseStatusException(BAD_REQUEST, label + "与前面的班次时间完全相同");
            }
        }
        db.persist(position);
        for (var shift : form.shifts()) persistShift(position, shift);
        return position.id;
    }

    @PostMapping("/api/admin/volunteering/positions/{id}/shifts") @ResponseStatus(CREATED) @Transactional
    Long addShift(@PathVariable Long id, @Valid @RequestBody ShiftForm form) {
        var position = lockedPosition(id);
        if (position.deleted || position.venue.isDeleted()) throw new ResponseStatusException(CONFLICT, "请先恢复岗位和场馆");
        validateShift(form, LocalDateTime.now(clock), "");
        ensureDistinct(id, form.startsAt(), form.endsAt());
        return persistShift(position, form);
    }

    private void ensureDistinct(Long id, LocalDateTime start, LocalDateTime end) {
        boolean duplicate = !db.createQuery("""
                select s.id from VolunteerShift s where s.position.id = :id and s.deleted = false
                and s.startsAt = :start and s.endsAt = :end
                """, Long.class).setParameter("id", id).setParameter("start", start)
                .setParameter("end", end).setMaxResults(1).getResultList().isEmpty();
        if (duplicate) throw new ResponseStatusException(CONFLICT, "该岗位已有相同时间的班次");
    }

    private VolunteerPosition lockedPosition(Long id) {
        var position = db.find(VolunteerPosition.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (position == null) throw new ResponseStatusException(NOT_FOUND, "志愿岗位不存在");
        return position;
    }

    // 报名和删除均先锁岗位，避免检查完报名后又有新报名写入。
    private VolunteerShift lockedShift(Long id) {
        Long positionId = db.createQuery("select s.position.id from VolunteerShift s where s.id = :id", Long.class)
                .setParameter("id", id).getResultList().stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "班次不存在"));
        lockedPosition(positionId);
        return shift(id, LockModeType.PESSIMISTIC_WRITE);
    }

    private void requireSettled(Long positionId, Long shiftId) {
        var pending = db.createQuery("""
                select s.id from VolunteerSignup s where s.shift.position.id = :position
                and (:shift is null or s.shift.id = :shift) and s.state = :active
                """, Long.class).setParameter("position", positionId).setParameter("shift", shiftId)
                .setParameter("active", VolunteerSignup.State.ENROLLED).setMaxResults(1).getResultList();
        if (!pending.isEmpty()) throw new ResponseStatusException(CONFLICT,
                "仍有未处理的报名。班次开始前可由学生取消，结束后请在报名名单中确认到岗或未到岗。");
    }

    @DeleteMapping("/api/admin/volunteering/positions/{id}") @ResponseStatus(NO_CONTENT)
    @Transactional(isolation=Isolation.READ_COMMITTED)
    void deletePosition(@PathVariable Long id) {
        var position = lockedPosition(id);
        requireSettled(id, null);
        position.deleted = true;
    }

    @PostMapping("/api/admin/volunteering/positions/{id}/restore") @ResponseStatus(NO_CONTENT)
    @Transactional(isolation=Isolation.READ_COMMITTED)
    void restorePosition(@PathVariable Long id) {
        var position = lockedPosition(id);
        if (position.venue.isDeleted()) throw new ResponseStatusException(CONFLICT, "请先恢复所属场馆");
        position.deleted = false;
    }

    @DeleteMapping("/api/admin/volunteering/shifts/{id}") @ResponseStatus(NO_CONTENT)
    @Transactional(isolation=Isolation.READ_COMMITTED)
    void deleteShift(@PathVariable Long id) {
        var shift = lockedShift(id);
        if (shift.position.deleted) throw new ResponseStatusException(CONFLICT, "请先恢复所属岗位");
        requireSettled(shift.position.id, id);
        shift.deleted = true;
    }

    @PostMapping("/api/admin/volunteering/shifts/{id}/restore") @ResponseStatus(NO_CONTENT)
    @Transactional(isolation=Isolation.READ_COMMITTED)
    void restoreShift(@PathVariable Long id) {
        var shift = lockedShift(id);
        if (shift.position.deleted || shift.position.venue.isDeleted()) {
            throw new ResponseStatusException(CONFLICT, "请先恢复场馆和岗位");
        }
        if (shift.deleted) ensureDistinct(shift.position.id, shift.startsAt, shift.endsAt);
        shift.deleted = false;
    }

    private static void validateShift(ShiftForm form, LocalDateTime now, String label) {
        if (!form.startsAt().isAfter(now)) {
            throw new ResponseStatusException(BAD_REQUEST, label + "开始时间须晚于当前时间");
        }
        Duration duration = Duration.between(form.startsAt(), form.endsAt());
        if (duration.toMinutes() < 1 || duration.compareTo(Duration.ofDays(1)) > 0) {
            throw new ResponseStatusException(BAD_REQUEST, label + "结束时间须晚于开始时间，班次须为 1 分钟至 24 小时");
        }
        if (form.creditMinutes().intValueExact() > duration.toMinutes()) {
            throw new ResponseStatusException(BAD_REQUEST, label + "可获志愿时长不能超过班次时长");
        }
    }

    private Long persistShift(VolunteerPosition position, ShiftForm form) {
        var shift = new VolunteerShift();
        shift.position = position;
        shift.startsAt = form.startsAt();
        shift.endsAt = form.endsAt();
        shift.capacity = form.capacity().intValueExact();
        shift.creditMinutes = form.creditMinutes().intValueExact();
        db.persist(shift);
        return shift.id;
    }

    @PostMapping("/api/volunteering/shifts/{id}/signup") @ResponseStatus(NO_CONTENT)
    @Transactional(isolation=Isolation.READ_COMMITTED)
    void enroll(Principal principal, @PathVariable Long id) {
        AppUser actor = lockedStudent(principal);
        VolunteerShift shift = lockedShift(id);
        LocalDateTime now = LocalDateTime.now(clock);
        if (shift.deleted || shift.position.deleted || !now.isBefore(shift.startsAt) || shift.position.venue.isDeleted()) {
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
        notifications.volunteerEnrolled(actor, shift);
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
        if (minutes > shift.creditMinutes) throw new ResponseStatusException(BAD_REQUEST, "确认时长不能超过该班次可获志愿时长");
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
