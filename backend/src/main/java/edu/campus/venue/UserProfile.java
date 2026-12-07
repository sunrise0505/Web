package edu.campus.venue;

import jakarta.persistence.*;

@Entity
@Table(name = "user_profile")
class UserProfile {
    @Id @Column(name = "user_id")
    Long userId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    AppUser user;

    @Column(length = 254)
    String email;

    @Column(name = "recovery_hash", length = 100)
    String recoveryHash;

    protected UserProfile() {}

    UserProfile(AppUser user) { this.user = user; }
}
