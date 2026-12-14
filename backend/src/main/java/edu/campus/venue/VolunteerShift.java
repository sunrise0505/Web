package edu.campus.venue;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name="volunteer_shift")
class VolunteerShift {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
    @org.hibernate.annotations.ColumnDefault("false")
    @Column(nullable=false) boolean deleted = false;
    protected VolunteerShift() {}
    @ManyToOne(optional=false) @JoinColumn(name="position_id") VolunteerPosition position;
    @Column(nullable=false) LocalDateTime startsAt;
    @Column(nullable=false) LocalDateTime endsAt;
    @Column(nullable=false) int capacity;
    @Column(nullable=false) int creditMinutes;
}
