package edu.campus.venue;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static edu.campus.venue.RepairTicket.Status.*;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.CREATED;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@RestController
@Transactional(readOnly = true)
class RepairController {
    private final RepairTicketRepository repairs;
    private final VenueRepository venues;
    private final BookingService accounts;
    private final Clock clock;

    RepairController(RepairTicketRepository repairs, VenueRepository venues, BookingService accounts, Clock clock) {
        this.repairs = repairs;
        this.venues = venues;
        this.accounts = accounts;
        this.clock = clock;
    }

    @GetMapping("/api/repairs")
    List<Ticket> list(Principal principal) {
        AppUser user = accounts.currentUser(principal.getName());
        return repairs.findByReporterIdOrderByCreatedAtDescIdDesc(user.id).stream().map(Ticket::from).toList();
    }

    @GetMapping("/api/admin/repairs")
    List<Ticket> all() {
        return repairs.findAllByOrderByCreatedAtDescIdDesc().stream().map(Ticket::from).toList();
    }

    @PostMapping("/api/repairs")
    @ResponseStatus(CREATED)
    @Transactional
    Ticket create(Principal principal, @Valid @RequestBody NewTicket form) {
        AppUser reporter = accounts.currentUser(principal.getName());
        if (!reporter.role.equals("STUDENT")) throw new ResponseStatusException(FORBIDDEN, "请用学生账号提交报修");
        RepairTicket ticket = new RepairTicket();
        ticket.venue = venues.findById(form.venueId())
                .filter(v -> !v.deleted).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场馆不存在"));
        ticket.reporter = reporter;
        ticket.title = form.title().trim();
        ticket.category = form.category();
        ticket.description = form.description().trim();
        ticket.status = SUBMITTED;
        ticket.createdAt = ticket.updatedAt = LocalDateTime.now(clock);
        return Ticket.from(repairs.save(ticket));
    }

    @PostMapping("/api/repairs/{id}/cancel")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    Ticket cancel(Principal principal, @PathVariable Long id) {
        AppUser user = accounts.currentUser(principal.getName());
        RepairTicket ticket = locked(id);
        if (!ticket.reporter.getId().equals(user.id)) throw new ResponseStatusException(FORBIDDEN, "只能撤回自己的工单");
        requireStatus(ticket, SUBMITTED, "只能撤回待受理工单");
        ticket.status = CANCELLED;
        ticket.updatedAt = LocalDateTime.now(clock);
        return Ticket.from(ticket);
    }

    @PostMapping("/api/admin/repairs/{id}/accept")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    Ticket accept(Principal principal, @PathVariable Long id) {
        RepairTicket ticket = locked(id);
        requireStatus(ticket, SUBMITTED, "只能受理待处理工单");
        ticket.handler = accounts.currentUser(principal.getName());
        ticket.status = PROCESSING;
        ticket.updatedAt = LocalDateTime.now(clock);
        return Ticket.from(ticket);
    }

    @PostMapping("/api/admin/repairs/{id}/resolve")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    Ticket resolve(Principal principal, @PathVariable Long id, @Valid @RequestBody Resolution form) {
        RepairTicket ticket = locked(id);
        requireStatus(ticket, PROCESSING, "工单受理后才能填写处理结果");
        ticket.handler = accounts.currentUser(principal.getName());
        ticket.result = form.result().trim();
        ticket.status = RESOLVED;
        ticket.updatedAt = LocalDateTime.now(clock);
        return Ticket.from(ticket);
    }

    private RepairTicket locked(Long id) {
        return repairs.lockById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "工单不存在"));
    }

    private static void requireStatus(RepairTicket ticket, RepairTicket.Status status, String message) {
        if (ticket.status != status) throw new ResponseStatusException(CONFLICT, message);
    }

    record NewTicket(@NotNull Long venueId, @NotBlank @Size(max = 80) String title,
                     @NotBlank @Pattern(regexp = "设施损坏|照明故障|场地卫生|其他问题") String category,
                     @NotBlank @Size(max = 600) String description) {}
    record Resolution(@NotBlank @Size(max = 500) String result) {}

    record Ticket(Long id, String venueName, String campus, String reporterName, String handlerName, String title,
                  String category, String description, String result, RepairTicket.Status status,
                  LocalDateTime createdAt, LocalDateTime updatedAt) {
        static Ticket from(RepairTicket ticket) {
            return new Ticket(ticket.id, ticket.venue.getName(), ticket.venue.getCampus(), ticket.reporter.getDisplayName(),
                    ticket.handler == null ? null : ticket.handler.getDisplayName(), ticket.title, ticket.category,
                    ticket.description, ticket.result, ticket.status, ticket.createdAt, ticket.updatedAt);
        }
    }
}
