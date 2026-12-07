package edu.campus.venue;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "activity_enrollment", uniqueConstraints = @UniqueConstraint(columnNames = {"activity_id", "student_id"}))
class ActivityEnrollment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "activity_id", nullable = false)
    CampusActivity activity;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    AppUser student;

    @Column(nullable = false) boolean active;
    @Column(nullable = false) LocalDateTime registeredAt;
    LocalDateTime cancelledAt;
}
