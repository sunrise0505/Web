package edu.campus.venue;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "slot_occupancy", uniqueConstraints = @UniqueConstraint(
        name = "uk_court_slot", columnNames = {"court_id", "slot_date", "slot_hour"}))
public class SlotOccupancy {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "booking_id", nullable = false) Booking booking;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "court_id", nullable = false) Court court;
    @Column(nullable = false) LocalDate slotDate;
    @Column(nullable = false) int slotHour;

    protected SlotOccupancy() {}

    SlotOccupancy(Booking booking, int hour) {
        this.booking = booking;
        this.court = booking.court;
        this.slotDate = booking.date;
        this.slotHour = hour;
    }
}
