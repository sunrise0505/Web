package edu.campus.venue;

import jakarta.persistence.*;

@Entity
@Table(uniqueConstraints = @UniqueConstraint(name = "uk_court_venue_name", columnNames = {"venue_id", "name"}))
public class Court {
    static final String DEFAULT_NAME = "默认场地";
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "venue_id", nullable = false) Venue venue;
    @Column(nullable = false, length = 40) public String name;
    @Column(nullable = false) public boolean enabled;

    @org.hibernate.annotations.ColumnDefault("false")
    @Column(nullable = false) boolean deleted = false;

    protected Court() {}

    Court(Venue venue, String name) {
        this.venue = venue;
        this.name = name;
        this.enabled = true;
    }

    String getName() { return name; }
    Long getId() { return id; }
}
