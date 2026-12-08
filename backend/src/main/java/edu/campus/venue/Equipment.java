package edu.campus.venue;

import jakarta.persistence.*;

@Entity
@Table(name = "equipment")
class Equipment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false)
    Venue venue;

    @Column(nullable = false, length = 60) String name;
    @Column(nullable = false, length = 240) String description;
    @Column(nullable = false) int stock;
    @Column(nullable = false) int available;
    @Column(nullable = false) boolean enabled;

    @org.hibernate.annotations.ColumnDefault("false")
    @Column(nullable = false) boolean deleted = false;

    public Long getId() { return id; }
    public String getName() { return name; }
}
