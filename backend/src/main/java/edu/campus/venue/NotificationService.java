package edu.campus.venue;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@Transactional(readOnly = true)
public class NotificationService {
    private static final int PAGE_SIZE = 20;
    private final NotificationRepository notifications;
    private final BookingRepository bookings;
    private final VenueRepository venues;
    private final UserRepository users;
    private final Clock clock;

    public NotificationService(NotificationRepository notifications, BookingRepository bookings,
                               VenueRepository venues, UserRepository users, Clock clock) {
        this.notifications = notifications; this.bookings = bookings; this.venues = venues;
        this.users = users; this.clock = clock;
    }

    public record NotificationView(Long id, String type, String title, String message, Long bookingId,
                                   Long reviewId, Long loanId, Long lostItemId, Long volunteerShiftId,
                                   LocalDateTime createdAt, LocalDateTime readAt) {
        static NotificationView from(UserNotification n) {
            // 事件键为 类型:业务记录ID[:事件标识]，消息不保存核验说明。
            Long loanId = null, lostItemId = null, volunteerShiftId = null;
            if (n.eventKey.startsWith(n.type + ":")) {
                if (n.type.equals("VOLUNTEER_SIGNUP")) volunteerShiftId = Long.valueOf(n.eventKey.split(":")[1]);
                if (n.type.startsWith("LOAN_")) loanId = Long.valueOf(n.eventKey.split(":")[1]);
                if (n.type.startsWith("LOST_")) lostItemId = Long.valueOf(n.eventKey.split(":")[1]);
            }
            return new NotificationView(n.id, n.type, n.title, n.message, n.bookingId, n.reviewId,
                    loanId, lostItemId, volunteerShiftId, n.createdAt, n.readAt);
        }
    }
    public record Inbox(List<NotificationView> items, long totalElements, int totalPages, int page, long unreadCount) {}

    public Inbox list(String username, int page, boolean unreadOnly) {
        if (page < 0 || page > 100000) throw new ResponseStatusException(BAD_REQUEST, "消息页码无效");
        Long recipientId = currentUser(username).id;
        Pageable pageable = PageRequest.of(page, PAGE_SIZE, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        Page<UserNotification> result = unreadOnly
                ? notifications.findByRecipientIdAndReadAtIsNull(recipientId, pageable)
                : notifications.findByRecipientId(recipientId, pageable);
        return new Inbox(result.getContent().stream().map(NotificationView::from).toList(),
                result.getTotalElements(), result.getTotalPages(), page, notifications.countByRecipientIdAndReadAtIsNull(recipientId));
    }

    public long latestLostId(String username) {
        return notifications.latestLostId(currentUser(username).id, LostItem.State.OPEN);
    }

    public long unreadCount(String username) {
        return notifications.countByRecipientIdAndReadAtIsNull(currentUser(username).id);
    }

    @Transactional
    public void markRead(String username, Long id) {
        Long recipientId = currentUser(username).id;
        if (!notifications.existsByIdAndRecipientId(id, recipientId)) {
            throw new ResponseStatusException(NOT_FOUND, "消息不存在");
        }
        notifications.markRead(id, recipientId, LocalDateTime.now(clock));
    }

    @Transactional
    public void markAllRead(String username) {
        notifications.markAllRead(currentUser(username).id, LocalDateTime.now(clock));
    }

    /** Called within the booking transaction, after its user/venue locks are held. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void bookingCreated(Booking booking) {
        for (AppUser admin : notifications.administrators()) {
            emit(admin.id, "BOOKING_PENDING:" + booking.id, "BOOKING_PENDING", "有新的预约待审核",
                    booking.user.displayName + " 提交了 " + description(booking) + " 的预约，请及时审核。", booking.id, null);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void bookingChanged(Booking booking, String action) {
        switch (action) {
            case "approve" -> emit(booking.user.id, "BOOKING_APPROVED:" + booking.id, "BOOKING_APPROVED", "预约审核通过",
                    description(booking) + " 的预约已通过，请在开始前 15 分钟至结束前完成签到。", booking.id, null);
            case "reject" -> emit(booking.user.id, "BOOKING_REJECTED:" + booking.id, "BOOKING_REJECTED", "预约审核未通过",
                    description(booking) + " 的预约未通过审核，你可以重新选择场馆或时段。", booking.id, null);
            case "cancel" -> emit(booking.user.id, "BOOKING_CANCELLED:" + booking.id, "BOOKING_CANCELLED", "预约已取消",
                    description(booking) + " 的预约已取消，原预约时段已释放。", booking.id, null);
            default -> { /* Check-in does not need another result message. */ }
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void reviewReplied(Booking booking, Long reviewId) {
        emit(booking.user.id, "REVIEW_REPLY:" + reviewId, "REVIEW_REPLIED", "你的场馆评价收到回复",
                "管理员回复了你对「" + booking.venue.name + "」的评价，点击查看回复。", booking.id, reviewId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void loanChanged(EquipmentLoan loan) {
        String type = "LOAN_" + loan.status.name();
        String key = type + ":" + loan.id;
        String title = switch (loan.status) {
            case PENDING -> "有新的器材借用申请";
            case CANCELLED -> "器材借用申请已撤回";
            case RETURN_REQUESTED -> "有器材待确认归还";
            case APPROVED -> "器材借用审核通过";
            case REJECTED -> "器材借用申请未通过";
            case ISSUED -> "器材已发放";
            case RETURNED -> "器材已确认归还";
        };
        String items = loan.items.stream()
                .map(line -> line.equipment.getName() + " × " + line.quantity)
                .collect(java.util.stream.Collectors.joining("、"));
        String detail = "借用单 #" + loan.id + " · " + loan.venue.getName() + " · " + items + "。";
        switch (loan.status) {
            case PENDING, CANCELLED, RETURN_REQUESTED -> {
                for (AppUser admin : notifications.administrators()) {
                    emit(admin.getId(), key, type, title, loan.borrower.getDisplayName() + " 的" + detail, null, null);
                }
            }
            default -> {
                String hint = switch (loan.status) {
                    case APPROVED -> "请到领用场馆领取器材。";
                    case ISSUED -> "请于 " + loan.dueDate + " 前归还（含当天）。";
                    default -> "";
                };
                emit(loan.borrower.getId(), key, type, title, detail + hint, null, null);
            }
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lostClaimSubmitted(LostClaim claim) {
        LostItem item = claim.item;
        String type = "LOST_CLAIM";
        String title = item.kind == LostItem.Kind.FOUND ? "收到新的认领申请" : "收到新的寻物线索";
        String key = type + ":" + item.id + ":" + claim.id;
        String message = "「" + item.title + "」有新信息，请查看并核验。";
        emit(item.publisher.getId(), key, type, title, message, null, null);
        for (AppUser admin : notifications.administrators()) {
            if (!admin.getId().equals(item.publisher.getId())) {
                emit(admin.getId(), key, type, title, message, null, null);
            }
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lostClaimResolved(LostClaim claim) {
        String type = "LOST_" + claim.state;
        String result = claim.state == LostClaim.State.ACCEPTED ? "已确认找回" : "未通过核验";
        String subject = claim.item.kind == LostItem.Kind.FOUND ? "认领申请" : "寻物线索";
        emit(claim.student.getId(), type + ":" + claim.item.id + ":" + claim.id, type, subject + "处理结果",
                "你对「" + claim.item.title + "」提交的" + subject + result + "。", null, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void volunteerEnrolled(AppUser student, VolunteerShift shift) {
        String type = "VOLUNTEER_SIGNUP";
        // 取消后重新报名会复用同一条报名记录。每次成功报名对应一个独立事件。
        String key = type + ":" + shift.id + ":" + java.util.UUID.randomUUID();
        var start = DateTimeFormatter.ofPattern("M月d日 HH:mm");
        var end = shift.startsAt.toLocalDate().equals(shift.endsAt.toLocalDate())
                ? DateTimeFormatter.ofPattern("HH:mm") : start;
        String message = student.getDisplayName() + " 报名了「" + shift.position.title + "」"
                + shift.startsAt.format(start) + "—" + shift.endsAt.format(end) + " 的班次。";
        for (AppUser admin : notifications.administrators()) {
            emit(admin.getId(), key, type, "志愿服务有新报名", message, null, null);
        }
    }

    public List<Long> reminderCandidateIds() {
        LocalDateTime now = LocalDateTime.now(clock), horizon = now.plusMinutes(15);
        return notifications.reminderCandidates(Booking.Status.APPROVED, now.toLocalDate(), horizon.toLocalDate(),
                now.getHour(), horizon.getHour(), PageRequest.of(0, 200));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
    public void sendCheckInReminder(Long bookingId) {
        Long venueId = bookings.findVenueId(bookingId).orElse(null);
        if (venueId == null || venues.lockById(venueId).isEmpty()) return;
        Booking booking = bookings.findById(bookingId).orElse(null);
        if (booking == null || booking.status != Booking.Status.APPROVED) return;
        LocalDateTime now = LocalDateTime.now(clock), start = booking.date.atTime(booking.startHour, 0);
        if (now.isBefore(start.minusMinutes(15)) || !now.isBefore(start.plusHours(booking.durationHours))) return;
        emit(booking.user.id, "CHECK_IN_REMINDER:" + booking.id, "CHECK_IN_REMINDER", "你的预约可以签到啦",
                description(booking) + " 已进入签到时间，请在预约结束前完成签到。", booking.id, null);
    }

    private AppUser currentUser(String username) {
        return users.findByUsername(username).orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED, "请先登录"));
    }

    private String description(Booking booking) {
        LocalDateTime start = booking.date.atTime(booking.startHour, 0);
        return "「" + booking.venue.name + "」" + start.format(DateTimeFormatter.ofPattern("M月d日 HH:mm"))
                + "—" + start.plusHours(booking.durationHours).format(DateTimeFormatter.ofPattern("HH:mm"));
    }

    // State changes are serialized under the venue or loan lock.
    // Recipient and link IDs intentionally have no database foreign keys: adding a user-row
    // FK lock here would invert BookingService's user -> venue lock order.
    private void emit(Long recipientId, String eventKey, String type, String title, String message, Long bookingId, Long reviewId) {
        if (notifications.existsByRecipientIdAndEventKey(recipientId, eventKey)) return;
        UserNotification notification = new UserNotification();
        notification.recipientId = recipientId; notification.eventKey = eventKey; notification.type = type;
        notification.title = title; notification.message = message; notification.bookingId = bookingId;
        notification.reviewId = reviewId; notification.createdAt = LocalDateTime.now(clock);
        notifications.save(notification);
    }
}
