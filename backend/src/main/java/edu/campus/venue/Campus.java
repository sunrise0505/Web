package edu.campus.venue;

import jakarta.persistence.*;

@Entity
public class Campus {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(nullable = false, unique = true, length = 20) public String name;

    protected Campus() {}
    Campus(String name) { this.name = name; }
    public Long getId() { return id; }
}
