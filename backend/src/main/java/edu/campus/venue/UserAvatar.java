package edu.campus.venue;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "user_avatar")
class UserAvatar {
    @Id @Column(name = "user_id")
    Long userId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    AppUser user;

    @Lob
    @Column(nullable = false, columnDefinition = "LONGBLOB")
    byte[] image;

    protected UserAvatar() {}

    UserAvatar(AppUser user) {
        this.user = user;
    }
}
