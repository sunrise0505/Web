package edu.campus.venue;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "password_reset_request")
class PasswordResetRequest {
    @Id @Column(name = "user_id") Long userId;
    @Column(nullable = false, length = 16) String status;
    @Column(name = "requested_at", nullable = false) LocalDateTime requestedAt;
    @Column(name = "resolved_at") LocalDateTime resolvedAt;
    protected PasswordResetRequest() {}
    PasswordResetRequest(Long userId) { this.userId = userId; }
}
