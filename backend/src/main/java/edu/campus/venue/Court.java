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

    // 库中的默认场地保留原名，编号时与手动输入的“1号场”共用同一编号。
    static String numberKey(String name) {
        if (DEFAULT_NAME.equals(name)) return "1号场";
        return name.replace(" ", "").replaceFirst("^([0-9]+号场)地$", "$1");
    }

    String getName() { return name; }
    Long getId() { return id; }
}
