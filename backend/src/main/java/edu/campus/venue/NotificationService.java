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
                                   Long reviewId, LocalDateTime createdAt, LocalDateTime readAt) {
        static NotificationView from(UserNotification n) {
            return new NotificationView(n.id, n.type, n.title, n.message, n.bookingId, n.reviewId, n.createdAt, n.readAt);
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

    // Callers serialize a booking/review event under the existing venue lock.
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
