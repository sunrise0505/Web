package edu.campus.venue;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name="volunteer_position")
class VolunteerPosition {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
    @org.hibernate.annotations.ColumnDefault("false")
    @Column(nullable=false) boolean deleted = false;
    protected VolunteerPosition() {}
    @ManyToOne(optional=false) @JoinColumn(name="venue_id") Venue venue;
    @ManyToOne(optional=false) @JoinColumn(name="organizer_id") AppUser organizer;
    @Column(length=80, nullable=false) String title;
    @Column(length=600, nullable=false) String description;
}
