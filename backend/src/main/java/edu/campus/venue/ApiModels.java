package edu.campus.venue;

import java.time.*;
import java.util.List;
import jakarta.validation.constraints.*;

public final class ApiModels {
    private ApiModels() {}
    public record UserView(Long id, String username, String displayName, String role, boolean hasAvatar) {
        static UserView from(AppUser u, boolean hasAvatar) {
            return new UserView(u.id, u.username, u.displayName, u.role, hasAvatar);
        }
    }
    public record BookingRequest(@NotNull Long venueId, @NotNull LocalDate date,
            @Min(0) @Max(23) int startHour, @Min(1) @Max(2) int durationHours, @Min(1) int participants,
            @NotBlank @Size(max = 200) String purpose, @Positive Long courtId) {
        public BookingRequest(Long venueId, LocalDate date, int startHour, int durationHours, int participants, String purpose) {
            this(venueId, date, startHour, durationHours, participants, purpose, null);
        }
    }
    public record BookingView(Long id, Long venueId, String venueName, String location, String userName,
            LocalDate date, int startHour, int durationHours, int participants, String purpose, String status,
            LocalDateTime createdAt, List<String> availableActions, Long courtId, String courtName, String venueCategory) {
        static BookingView from(Booking b, String status, List<String> availableActions) {
            return new BookingView(b.id, b.venue.id, b.venue.name, b.venue.location.startsWith(b.venue.campus) ? b.venue.location : b.venue.campus + " · " + b.venue.location, b.user.displayName,
                    b.date, b.startHour, b.durationHours, b.participants, b.purpose, status, b.createdAt, availableActions,
                    b.court == null ? null : b.court.getId(), b.court == null ? Court.DEFAULT_NAME : b.court.getName(), b.venue.category);
        }
    }
    public record Slot(int hour, String status) {}
    public record CourtView(Long id, String name, boolean enabled, boolean deleted) {
        static CourtView from(Court court) { return new CourtView(court.id, court.name, court.enabled, court.deleted); }
    }
    public record CourtRequest(@NotBlank @Size(max = 40) String name) {}
    public record CourtStatusRequest(@NotNull Boolean enabled) {}
    public record LegacyBookingEventView(Long id, String actorName, String actorRole, String status, LocalDateTime occurredAt) {}
    public record BookingEventView(Long id, String actorName, String action, Booking.Status fromStatus,
                                   Booking.Status toStatus, LocalDateTime createdAt) {
        static BookingEventView from(BookingEvent event) {
            return new BookingEventView(event.id, event.actor.displayName, event.action, event.fromStatus,
                    event.toStatus, event.createdAt);
        }
    }
    public record VenueRequest(@NotBlank @Pattern(regexp = "中心校区|洪家楼校区|趵突泉校区|千佛山校区|兴隆山校区|软件园校区|威海校区|青岛校区") String campus,
            @NotBlank @Size(max = 60) String name,
            @NotBlank @Pattern(regexp = "篮球|羽毛球|游泳|健身|足球|网球") String category,
            @NotBlank @Size(max = 100) String location, @NotBlank @Size(max = 500) String description,
            @Min(1) @Max(1000) int capacity, @Min(0) @Max(23) int openHour, @Min(1) @Max(24) int closeHour,
            boolean enabled, @NotBlank @Pattern(regexp = "court|pool|studio|field") String theme) {}
}
