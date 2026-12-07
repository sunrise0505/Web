package edu.campus.venue;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "booking_event", indexes = @Index(name = "idx_booking_event_history", columnList = "booking_id,created_at,id"))
public class BookingEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "booking_id", nullable = false) Booking booking;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "actor_id", nullable = false) AppUser actor;
    @Column(nullable = false, length = 16) String action;
    @Enumerated(EnumType.STRING) @Column(length = 20) Booking.Status fromStatus;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) Booking.Status toStatus;
    @Column(nullable = false) LocalDateTime createdAt;

    protected BookingEvent() {}

    BookingEvent(Booking booking, AppUser actor, String action, Booking.Status fromStatus, LocalDateTime now) {
        this.booking = booking;
        this.actor = actor;
        this.action = action;
        this.fromStatus = fromStatus;
        this.toStatus = booking.status;
        this.createdAt = now;
    }
}
