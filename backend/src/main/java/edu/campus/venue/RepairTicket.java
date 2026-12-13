package edu.campus.venue;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "repair_ticket")
class RepairTicket {
    public enum Status { SUBMITTED, PROCESSING, RESOLVED, CANCELLED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false)
    Venue venue;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reporter_id", nullable = false)
    AppUser reporter;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "handler_id")
    AppUser handler;

    @Column(nullable = false, length = 80) String title;
    @Column(nullable = false, length = 24) String category;
    @Column(nullable = false, length = 600) String description;
    @Column(length = 500) String result;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) Status status;
    @Column(nullable = false) LocalDateTime createdAt;
    @Column(nullable = false) LocalDateTime updatedAt;
}
