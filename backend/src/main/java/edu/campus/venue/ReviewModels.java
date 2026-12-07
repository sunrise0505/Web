package edu.campus.venue;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import jakarta.validation.constraints.*;

public final class ReviewModels {
    private ReviewModels() {}
    public record CreateRequest(@NotNull @DecimalMin("1") @DecimalMax("5") @Digits(integer = 1, fraction = 0) BigDecimal rating,
                                @NotBlank @Size(max = 1000) String comment) {}
    public record ReplyRequest(@NotBlank @Size(max = 1000) String reply) {}
    public record ReviewView(Long id, Long bookingId, Long venueId, String venueName, String authorName,
                             int rating, String comment, LocalDateTime createdAt, String reply, LocalDateTime repliedAt) {
        static ReviewView from(VenueReview r) {
            return from(r, r.booking.id);
        }
        static ReviewView publicView(VenueReview r) {
            return from(r, null);
        }
        private static ReviewView from(VenueReview r, Long bookingId) {
            // 场馆评价对其他已登录学生可见，不公开评价者真实姓名或学号。
            return new ReviewView(r.id, bookingId, r.booking.venue.id, r.booking.venue.name,
                    "预约用户", r.rating, r.comment, r.createdAt, r.reply, r.repliedAt);
        }
    }
    public record ReviewPage(List<ReviewView> items, long totalElements, int totalPages, int page, Double averageRating) {}
}
