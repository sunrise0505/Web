package edu.campus.venue;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import org.hibernate.Hibernate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static edu.campus.venue.EquipmentLoan.Status.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@Transactional(readOnly = true)
class EquipmentController {
    private final EquipmentRepository equipment;
    private final EquipmentLoanRepository loans;
    private final VenueRepository venues;
    private final BookingService accounts;
    private final Clock clock;
    private final NotificationService notifications;

    EquipmentController(EquipmentRepository equipment, EquipmentLoanRepository loans, VenueRepository venues,
                        BookingService accounts, Clock clock, NotificationService notifications) {
        this.equipment = equipment;
        this.loans = loans;
        this.venues = venues;
        this.accounts = accounts;
        this.clock = clock;
        this.notifications = notifications;
    }

    @GetMapping("/api/equipment")
    List<ItemView> catalog() {
        return equipment.findAllByOrderByNameAscIdAsc().stream().filter(e -> !e.deleted && !e.venue.isDeleted()).map(ItemView::from).toList();
    }

    @GetMapping("/api/admin/equipment")
    List<ItemView> inventory(@RequestParam(defaultValue = "false") boolean includeDeleted) {
        return equipment.findAllByOrderByNameAscIdAsc().stream()
                .filter(e -> includeDeleted || (!e.deleted && !e.venue.isDeleted()))
                .map(ItemView::from).toList();
    }

    @PostMapping("/api/admin/equipment")
    @ResponseStatus(CREATED)
    @Transactional
    ItemView add(@Valid @RequestBody ItemForm form) {
        Equipment item = new Equipment();
        item.venue = venues.findById(form.venueId())
                .filter(v -> !v.deleted).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "领用场馆不存在"));
        apply(item, form);
        return ItemView.from(equipment.save(item));
    }

    @PutMapping("/api/admin/equipment/{id}")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    ItemView update(@PathVariable Long id, @Valid @RequestBody ItemForm form) {
        Equipment item = lockedItem(id);
        if (item.deleted) throw new ResponseStatusException(CONFLICT, "请先恢复器材");
        if (item.venue.isDeleted()) throw new ResponseStatusException(CONFLICT, "请先恢复所属场馆");
        if (!item.venue.getId().equals(form.venueId())) {
            throw new ResponseStatusException(BAD_REQUEST, "请在新场馆新建器材");
        }
        apply(item, form);
        return ItemView.from(item);
    }

    @DeleteMapping("/api/admin/equipment/{id}") @ResponseStatus(NO_CONTENT)
    @Transactional(isolation = Isolation.READ_COMMITTED)
    void deleteItem(@PathVariable Long id) {
        Equipment item = lockedItem(id);
        if (loans.hasActiveForItem(id, List.of(PENDING, APPROVED, ISSUED, RETURN_REQUESTED)))
            throw new ResponseStatusException(CONFLICT, "请先处理未完成的借用单并归还器材");
        item.deleted = true;
    }
    @PostMapping("/api/admin/equipment/{id}/restore") @ResponseStatus(NO_CONTENT)
    @Transactional(isolation = Isolation.READ_COMMITTED)
    void restoreItem(@PathVariable Long id) {
        Equipment item = lockedItem(id);
        if (item.venue.isDeleted()) throw new ResponseStatusException(CONFLICT, "请先恢复所属场馆");
        item.deleted = false;
    }

    @GetMapping("/api/equipment-loans")
    List<LoanView> mine(Principal principal) {
        AppUser user = accounts.currentUser(principal.getName());
        return views(loans.findByBorrowerIdOrderByCreatedAtDescIdDesc(user.id));
    }

    @GetMapping("/api/admin/equipment-loans")
    List<LoanView> all() {
        return views(loans.findAllByOrderByCreatedAtDescIdDesc());
    }

    @PostMapping("/api/equipment-loans")
    @ResponseStatus(CREATED)
    @Transactional(isolation = Isolation.READ_COMMITTED)
    LoanView submit(Principal principal, @Valid @RequestBody LoanForm form) {
        AppUser borrower = accounts.currentUser(principal.getName());
        if (!borrower.role.equals("STUDENT")) throw new ResponseStatusException(FORBIDDEN, "请用学生账号提交借用申请");
        LocalDateTime now = LocalDateTime.now(clock);
        if (form.dueDate().isBefore(now.toLocalDate()) || form.dueDate().isAfter(now.toLocalDate().plusDays(30))) {
            throw new ResponseStatusException(BAD_REQUEST, "预计归还日期须为今天起 30 天内");
        }
        TreeMap<Long, Integer> quantities = new TreeMap<>();
        for (LineForm line : form.items()) {
            if (quantities.putIfAbsent(line.equipmentId(), line.quantity()) != null) {
                throw new ResponseStatusException(BAD_REQUEST, "同一器材请合并数量");
            }
        }
        EquipmentLoan loan = new EquipmentLoan();
        loan.borrower = borrower;
        loan.status = PENDING;
        loan.createdAt = now;
        loan.dueDate = form.dueDate();
        loan.purpose = form.purpose().trim();
        for (var entry : quantities.entrySet()) {
            Equipment item = lockedItem(entry.getKey());
            if (loan.venue == null) loan.venue = item.venue;
            if (!loan.venue.getId().equals(item.venue.getId())) {
                throw new ResponseStatusException(BAD_REQUEST, "每张借用单请选择同一领用场馆的器材");
            }
            checkAvailable(item, entry.getValue());
            loan.items.add(new EquipmentLoanItem(loan, item, entry.getValue()));
        }
        loans.save(loan);
        notifications.loanChanged(loan);
        return LoanView.from(loan, now.toLocalDate());
    }

    @PostMapping("/api/equipment-loans/{id}/cancel")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    LoanView cancel(Principal principal, @PathVariable Long id) {
        AppUser user = accounts.currentUser(principal.getName());
        EquipmentLoan loan = lockedLoan(id);
        if (!loan.borrower.getId().equals(user.id)) throw new ResponseStatusException(FORBIDDEN, "只能撤回自己的借用申请");
        if (loan.status != PENDING && loan.status != APPROVED) {
            throw new ResponseStatusException(CONFLICT, "只能撤回尚未发放的申请");
        }
        loan.status = CANCELLED;
        notifications.loanChanged(loan);
        return LoanView.from(loan, LocalDate.now(clock));
    }

    @PostMapping("/api/equipment-loans/{id}/request-return")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    LoanView requestReturn(Principal principal, @PathVariable Long id) {
        AppUser user = accounts.currentUser(principal.getName());
        EquipmentLoan loan = lockedLoan(id);
        if (!"STUDENT".equals(user.role) || !loan.borrower.getId().equals(user.id)) {
            throw new ResponseStatusException(FORBIDDEN, "只能申请归还自己借用的器材");
        }
        expect(loan, ISSUED);
        loan.status = RETURN_REQUESTED;
        notifications.loanChanged(loan);
        return LoanView.from(loan, LocalDate.now(clock));
    }

    @PostMapping("/api/admin/equipment-loans/{id}/{action}")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    LoanView process(@PathVariable Long id, @PathVariable String action) {
        EquipmentLoan loan = lockedLoan(id);
        LocalDateTime now = LocalDateTime.now(clock);
        switch (action) {
            case "approve" -> { expect(loan, PENDING); loan.status = APPROVED; }
            case "reject" -> {
                if (loan.status != PENDING && loan.status != APPROVED) {
                    throw new ResponseStatusException(CONFLICT, "只能拒绝尚未发放的申请");
                }
                loan.status = REJECTED;
            }
            case "issue" -> {
                expect(loan, APPROVED);
                if (loan.dueDate.isBefore(now.toLocalDate())) {
                    throw new ResponseStatusException(CONFLICT, "预计归还日期已过，请重新申请");
                }
                adjustStock(loan, true);
                loan.status = ISSUED;
                loan.issuedAt = now;
            }
            case "return" -> {
                // 线下直接交还和学生先申请归还都需要管理员清点入库。
                if (loan.status != ISSUED && loan.status != RETURN_REQUESTED) {
                    throw new ResponseStatusException(CONFLICT, "只能确认已发放且尚未归还的借用单");
                }
                adjustStock(loan, false);
                loan.status = RETURNED;
                loan.returnedAt = now;
            }
            default -> throw new ResponseStatusException(BAD_REQUEST, "不支持的器材操作");
        }
        notifications.loanChanged(loan);
        return LoanView.from(loan, now.toLocalDate());
    }

    private void adjustStock(EquipmentLoan loan, boolean issuing) {
        // Use a stable lock order for loans that contain some of the same equipment.
        for (EquipmentLoanItem line : loan.items.stream()
                .sorted(Comparator.comparing(item -> item.equipment.getId())).toList()) {
            Equipment item = lockedItem(line.equipment.getId());
            if (issuing) {
                checkAvailable(item, line.quantity);
                item.available -= line.quantity;
            } else {
                item.available += line.quantity;
            }
        }
    }

    private static void checkAvailable(Equipment item, int quantity) {
        if (item.deleted || item.venue.isDeleted()) throw new ResponseStatusException(CONFLICT, "器材或所属场馆已删除");
        if (!item.enabled) throw new ResponseStatusException(CONFLICT, item.name + " 已停用");
        if (item.available < quantity) throw new ResponseStatusException(CONFLICT, item.name + " 可借库存不足");
    }

    private static void apply(Equipment item, ItemForm form) {
        int outstanding = item.stock - item.available;
        if (form.stock() < outstanding) throw new ResponseStatusException(CONFLICT, "总库存不能少于已借出数量");
        item.name = form.name().trim();
        item.description = form.description() == null ? "" : form.description().trim();
        item.stock = form.stock();
        item.available = form.stock() - outstanding;
        item.enabled = form.enabled();
    }

    private static void expect(EquipmentLoan loan, EquipmentLoan.Status expected) {
        if (loan.status != expected) throw new ResponseStatusException(CONFLICT, "借用单状态已变化，请刷新后重试");
    }

    private List<LoanView> views(List<EquipmentLoan> records) {
        LocalDate today = LocalDate.now(clock);
        return records.stream().map(loan -> LoanView.from(loan, today)).toList();
    }

    private Equipment lockedItem(Long id) {
        Equipment item = equipment.lockById(id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "器材不存在"));
        return Hibernate.unproxy(item, Equipment.class);
    }

    private EquipmentLoan lockedLoan(Long id) {
        return loans.lockById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "借用单不存在"));
    }

    record ItemForm(@NotNull Long venueId, @NotBlank @Size(max = 60) String name,
                    @Size(max = 240) String description, @Min(0) @Max(1000) int stock, boolean enabled) {}
    record LineForm(@NotNull Long equipmentId, @Min(1) @Max(1000) int quantity) {}
    record LoanForm(@NotNull LocalDate dueDate, @NotBlank @Size(max = 200) String purpose,
                    @NotEmpty @Size(max = 10) List<@NotNull @Valid LineForm> items) {}

    record ItemView(Long id, Long venueId, String venueName, String campus, String name, String description,
                    int stock, int available, boolean enabled, boolean deleted) {
        static ItemView from(Equipment item) {
            return new ItemView(item.id, item.venue.getId(), item.venue.getName(), item.venue.getCampus(), item.name, item.description,
                    item.stock, item.available, item.enabled, item.deleted);
        }
    }

    record LineView(Long id, String name, int quantity) {}

    record LoanView(Long id, String borrower, String venueName, String campus, String purpose, LocalDate dueDate,
                    EquipmentLoan.Status status, boolean overdue, LocalDateTime createdAt,
                    LocalDateTime issuedAt, LocalDateTime returnedAt, List<LineView> items) {
        static LoanView from(EquipmentLoan loan, LocalDate today) {
            List<LineView> items = loan.items.stream()
                    .map(item -> new LineView(item.equipment.getId(), item.equipment.getName(), item.quantity)).toList();
            return new LoanView(loan.id, loan.borrower.getDisplayName(), loan.venue.getName(), loan.venue.getCampus(), loan.purpose,
                    loan.dueDate, loan.status, (loan.status == ISSUED || loan.status == RETURN_REQUESTED) && loan.dueDate.isBefore(today), loan.createdAt,
                    loan.issuedAt, loan.returnedAt, items);
        }
    }
}
