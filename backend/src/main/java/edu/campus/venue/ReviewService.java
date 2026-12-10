package edu.campus.venue;

import java.time.*;
import java.util.List;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@Transactional(readOnly = true)
public class ReviewService {
    private final VenueReviewRepository reviews;
    private final BookingRepository bookings;
    private final VenueRepository venues;
    private final UserRepository users;
    private final NotificationService notifications;
    private final Clock clock;

    public ReviewService(VenueReviewRepository reviews, BookingRepository bookings, VenueRepository venues,
                         UserRepository users, NotificationService notifications, Clock clock) {
        this.reviews = reviews; this.bookings = bookings; this.venues = venues;
        this.users = users; this.notifications = notifications; this.clock = clock;
    }

    public ReviewModels.ReviewPage forVenue(Long venueId, int page) {
        Pageable pageable = pageRequest(page);
        if (venues.findById(venueId).filter(v -> !v.deleted).isEmpty()) {
            throw new ResponseStatusException(NOT_FOUND, "场馆不存在");
        }
        var result = reviews.findByBookingVenueIdOrderByCreatedAtDescIdDesc(venueId, pageable);
        return new ReviewModels.ReviewPage(result.getContent().stream().map(ReviewModels.ReviewView::publicView).toList(),
                result.getTotalElements(), result.getTotalPages(), result.getNumber(), reviews.averageRating(venueId));
    }

    public ReviewModels.ReviewPage mine(String username, int page) {
        AppUser user = student(username);
        return page(reviews.findByBookingUserIdOrderByCreatedAtDescIdDesc(user.id, pageRequest(page)), null);
    }

    public ReviewModels.ReviewPage forManagement(String username, int page, boolean unrepliedOnly) {
        admin(username);
        return page(reviews.findForManagement(unrepliedOnly, pageRequest(page)), null);
    }

    public ReviewModels.ReviewView get(String username, Long id) {
        AppUser user = currentUser(username);
        VenueReview review = reviews.findById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "评价不存在"));
        if (!user.role.equals("ADMIN") && !review.booking.user.id.equals(user.id)) {
            throw new ResponseStatusException(NOT_FOUND, "评价不存在");
        }
        return ReviewModels.ReviewView.from(review);
    }

    public List<ApiModels.BookingView> eligibleBookings(String username) {
        AppUser user = student(username);
        LocalDateTime now = LocalDateTime.now(clock);
        return reviews.findEligibleBookings(user.id, Booking.Status.CHECKED_IN, now.toLocalDate(), now.getHour(), PageRequest.of(0, 100))
                .stream().map(b -> ApiModels.BookingView.from(b, b.status.name(), List.of())).toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReviewModels.ReviewView create(String username, Long bookingId, int rating, String comment) {
        AppUser user = student(username);
        if (rating < 1 || rating > 5) throw new ResponseStatusException(BAD_REQUEST, "评分须为 1 至 5 星");
        String text = validText(comment);
        Long venueId = bookings.findVenueId(bookingId).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "预约不存在"));
        // 与预约写操作使用同一场馆锁；获取锁后再读预约和检查唯一性，防止并发重复评价。
        venues.lockById(venueId).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场馆不存在"));
        Booking booking = bookings.findById(bookingId).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "预约不存在"));
        if (!booking.user.id.equals(user.id)) throw new ResponseStatusException(FORBIDDEN, "只能评价自己的预约");
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime end = booking.date.atTime(booking.startHour, 0).plusHours(booking.durationHours);
        if (booking.status != Booking.Status.CHECKED_IN || now.isBefore(end)) {
            throw new ResponseStatusException(CONFLICT, "仅已签到且使用结束的预约可以评价");
        }
        if (reviews.existsByBookingId(bookingId)) throw new ResponseStatusException(CONFLICT, "这条预约已经评价过了");
        VenueReview review = new VenueReview();
        review.booking = booking; review.rating = rating; review.comment = text; review.createdAt = now;
        return ReviewModels.ReviewView.from(reviews.saveAndFlush(review));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReviewModels.ReviewView reply(String username, Long id, String reply) {
        admin(username);
        String text = validText(reply);
        Long venueId = reviews.findVenueId(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "评价不存在"));
        venues.lockById(venueId).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "场馆不存在"));
        VenueReview review = reviews.findById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "评价不存在"));
        if (review.reply != null) {
            if (review.reply.equals(text)) return ReviewModels.ReviewView.from(review);
            throw new ResponseStatusException(CONFLICT, "该评价已有回复，不能重复回复");
        }
        review.reply = text; review.repliedAt = LocalDateTime.now(clock);
        reviews.saveAndFlush(review);
        notifications.reviewReplied(review.booking, review.id);
        return ReviewModels.ReviewView.from(review);
    }

    private AppUser currentUser(String username) {
        return users.findByUsername(username).orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED, "请先登录"));
    }
    private AppUser student(String username) {
        AppUser user = currentUser(username);
        if (!user.role.equals("STUDENT")) throw new ResponseStatusException(FORBIDDEN, "仅学生可以提交或查看个人评价");
        return user;
    }
    private void admin(String username) {
        if (!currentUser(username).role.equals("ADMIN")) throw new ResponseStatusException(FORBIDDEN, "需要管理员权限");
    }
    private static String validText(String text) {
        if (text == null || text.isBlank() || text.length() > 1000) throw new ResponseStatusException(BAD_REQUEST, "请填写 1 至 1000 字的内容");
        return text.strip();
    }
    private static Pageable pageRequest(int page) {
        if (page < 0 || page > 100000) throw new ResponseStatusException(BAD_REQUEST, "分页参数不正确");
        return PageRequest.of(page, 20);
    }
    private static ReviewModels.ReviewPage page(Page<VenueReview> result, Double averageRating) {
        return new ReviewModels.ReviewPage(result.getContent().stream().map(ReviewModels.ReviewView::from).toList(),
                result.getTotalElements(), result.getTotalPages(), result.getNumber(), averageRating);
    }
}
