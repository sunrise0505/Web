package edu.campus.venue;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name="lost_item")
class LostItem {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
    protected LostItem() {}
    enum Kind { LOST, FOUND }
    enum State { OPEN, RETURNED, CLOSED }
    @ManyToOne(optional=false) @JoinColumn(name="venue_id") Venue venue;
    @ManyToOne(optional=false) @JoinColumn(name="publisher_id") AppUser publisher;
    @Enumerated(EnumType.STRING) @Column(length=12, nullable=false) Kind kind;
    @Enumerated(EnumType.STRING) @Column(length=12, nullable=false) State state = State.OPEN;
    @Column(length=80, nullable=false) String title;
    @Column(length=600, nullable=false) String description;
    @Column(nullable=false) LocalDate occurrenceDate;
    @Column(nullable=false) LocalDateTime createdAt;
}
