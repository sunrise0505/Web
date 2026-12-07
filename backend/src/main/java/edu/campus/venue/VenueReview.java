package edu.campus.venue;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "venue_review", uniqueConstraints = @UniqueConstraint(name = "uk_venue_review_booking", columnNames = "booking_id"),
        indexes = @Index(name = "idx_venue_review_created", columnList = "created_at,id"))
@org.hibernate.annotations.Check(constraints = "rating between 1 and 5")
public class VenueReview {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @OneToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "booking_id", nullable = false) public Booking booking;
    @Column(nullable = false) public int rating;
    @Column(nullable = false, length = 1000) public String comment;
    @Column(nullable = false) public LocalDateTime createdAt;
    @Column(length = 1000) public String reply;
    public LocalDateTime repliedAt;
    protected VenueReview() {}
}
