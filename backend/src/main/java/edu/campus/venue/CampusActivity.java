package edu.campus.venue;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "campus_activity")
class CampusActivity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false)
    Venue venue;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organizer_id", nullable = false)
    AppUser organizer;

    @Column(nullable = false, length = 80) String name;
    @Column(nullable = false, length = 800) String description;
    @Column(nullable = false) int capacity;
    @Column(nullable = false) LocalDateTime startsAt;
    @Column(nullable = false) LocalDateTime endsAt;
    @Column(nullable = false) LocalDateTime signupDeadline;
    @Column(nullable = false) boolean published;

    @org.hibernate.annotations.ColumnDefault("false")
    @Column(nullable = false) boolean deleted = false;

    public Long getId() { return id; }
}
