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
@RequestMapping("/api/lost-found")
@Transactional(readOnly=true)
class LostFoundController {
    private final EntityManager db;
    private final BookingService accounts;
    private final VenueRepository venues;
    private final Clock clock;
    private final NotificationService notifications;

    LostFoundController(EntityManager db, BookingService accounts, VenueRepository venues, Clock clock, NotificationService notifications) {
        this.db = db;
        this.accounts = accounts;
        this.venues = venues;
        this.clock = clock;
        this.notifications = notifications;
    }

    record ItemForm(@NotNull Long venueId, @NotNull LostItem.Kind kind,
                    @NotBlank @Size(max=80) String title, @NotBlank @Size(max=600) String description,
                    @NotNull LocalDate occurrenceDate) {}
    record ClaimForm(@NotBlank @Size(max=600) String proof) {}
    record Decision(@NotNull Boolean accept) {}
    record ItemView(Long id, Long venueId, String venueName, String campus, LostItem.Kind kind,
                    LostItem.State state, String title, String description, LocalDate occurrenceDate,
                    boolean mine, boolean manage, boolean canApply) {}
    record ClaimView(Long id, String studentName, String proof, LostClaim.State state, LocalDateTime createdAt) {}

    @GetMapping
    List<ItemView> list(Principal principal) {
        AppUser actor = accounts.currentUser(principal.getName());
        return db.createQuery("from LostItem order by createdAt desc, id desc", LostItem.class)
                .getResultList().stream().map(item -> view(item, actor)).toList();
    }

    @PostMapping @ResponseStatus(CREATED) @Transactional
    ItemView publish(Principal principal, @Valid @RequestBody ItemForm form) {
        AppUser actor = student(principal);
        if (form.occurrenceDate().isAfter(LocalDate.now(clock))) {
            throw new ResponseStatusException(BAD_REQUEST, "失物发生日期不能晚于今天");
        }
        LostItem item = new LostItem();
        item.venue = venues.findById(form.venueId()).filter(venue -> !venue.deleted)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场馆不存在"));
        item.publisher = actor;
        item.kind = form.kind();
        item.title = form.title().strip();
        item.description = form.description().strip();
        item.occurrenceDate = form.occurrenceDate();
        item.createdAt = LocalDateTime.now(clock);
        db.persist(item);
        return view(item, actor);
    }

    @GetMapping("/{id}/claims")
    List<ClaimView> claims(Principal principal, @PathVariable Long id) {
        AppUser actor = accounts.currentUser(principal.getName());
        LostItem item = item(id, LockModeType.NONE);
        var rows = canManage(item, actor)
                ? db.createQuery("from LostClaim c where c.item.id = :id order by c.id", LostClaim.class)
                    .setParameter("id", id)
                : db.createQuery("from LostClaim c where c.item.id = :id and c.student.id = :student order by c.id", LostClaim.class)
                    .setParameter("id", id).setParameter("student", actor.id);
        return rows.getResultList().stream().map(LostFoundController::view).toList();
    }

    @PostMapping("/{id}/claims") @ResponseStatus(CREATED) @Transactional(isolation=Isolation.READ_COMMITTED)
    ClaimView submit(Principal principal, @PathVariable Long id, @Valid @RequestBody ClaimForm form) {
        AppUser actor = student(principal);
        LostItem item = item(id, LockModeType.PESSIMISTIC_WRITE);
        if (item.publisher.getId().equals(actor.id)) throw new ResponseStatusException(FORBIDDEN, "不能申请自己的失物记录");
        requireOpen(item);
        if (!db.createQuery("select c.id from LostClaim c where c.item.id = :id and c.student.id = :student", Long.class)
                .setParameter("id", id).setParameter("student", actor.id).getResultList().isEmpty()) {
            throw new ResponseStatusException(CONFLICT, "你已提交过申请或线索");
        }
        LostClaim claim = new LostClaim();
        claim.item = item;
        claim.student = actor;
        claim.proof = form.proof().strip();
        claim.createdAt = LocalDateTime.now(clock);
        db.persist(claim);
        notifications.lostClaimSubmitted(claim);
        return view(claim);
    }

    @PostMapping("/{id}/claims/{claimId}/decision") @ResponseStatus(NO_CONTENT)
    @Transactional(isolation=Isolation.READ_COMMITTED)
    void decide(Principal principal, @PathVariable Long id, @PathVariable Long claimId,
                @Valid @RequestBody Decision decision) {
        LostItem item = item(id, LockModeType.PESSIMISTIC_WRITE);
        requireManager(item, principal);
        requireOpen(item);
        LostClaim claim = db.find(LostClaim.class, claimId);
        if (claim == null || !id.equals(claim.item.id)) throw new ResponseStatusException(NOT_FOUND, "申请不存在");
        if (claim.state != LostClaim.State.PENDING) throw new ResponseStatusException(CONFLICT, "申请已处理");
        claim.state = decision.accept() ? LostClaim.State.ACCEPTED : LostClaim.State.REJECTED;
        notifications.lostClaimResolved(claim);
        if (decision.accept()) {
            item.state = LostItem.State.RETURNED;
            rejectRemaining(id);
        }
    }

    @PostMapping("/{id}/close") @ResponseStatus(NO_CONTENT) @Transactional(isolation=Isolation.READ_COMMITTED)
    void close(Principal principal, @PathVariable Long id) {
        LostItem item = item(id, LockModeType.PESSIMISTIC_WRITE);
        requireManager(item, principal);
        requireOpen(item);
        item.state = LostItem.State.CLOSED;
        rejectRemaining(id);
    }

    private void rejectRemaining(Long id) {
        var pending = db.createQuery("from LostClaim c where c.item.id = :id and c.state = :pending", LostClaim.class)
                .setParameter("id", id).setParameter("pending", LostClaim.State.PENDING).getResultList();
        for (var claim : pending) {
            claim.state = LostClaim.State.REJECTED;
            notifications.lostClaimResolved(claim);
        }
    }
    private LostItem item(Long id, LockModeType lock) {
        LostItem item = db.find(LostItem.class, id, lock);
        if (item == null) throw new ResponseStatusException(NOT_FOUND, "失物记录不存在");
        return item;
    }
    private AppUser student(Principal principal) {
        AppUser actor = accounts.currentUser(principal.getName());
        if (!"STUDENT".equals(actor.role)) throw new ResponseStatusException(FORBIDDEN, "仅学生可以提交");
        return actor;
    }
    private void requireManager(LostItem item, Principal principal) {
        if (!canManage(item, accounts.currentUser(principal.getName()))) {
            throw new ResponseStatusException(FORBIDDEN, "只有发布者或管理员可以处理");
        }
    }
    private static boolean canManage(LostItem item, AppUser actor) {
        return item.publisher.getId().equals(actor.id) || "ADMIN".equals(actor.role);
    }
    private static void requireOpen(LostItem item) {
        if (item.state != LostItem.State.OPEN) throw new ResponseStatusException(CONFLICT, "该失物记录已结束");
    }
    private static ItemView view(LostItem item, AppUser actor) {
        boolean mine = item.publisher.getId().equals(actor.id);
        return new ItemView(item.id, item.venue.getId(), item.venue.getName(), item.venue.getCampus(), item.kind,
                item.state, item.title, item.description, item.occurrenceDate, mine, canManage(item, actor),
                !mine && "STUDENT".equals(actor.role) && item.state == LostItem.State.OPEN);
    }
    private static ClaimView view(LostClaim claim) {
        return new ClaimView(claim.id, claim.student.getDisplayName(), claim.proof, claim.state, claim.createdAt);
    }
}
