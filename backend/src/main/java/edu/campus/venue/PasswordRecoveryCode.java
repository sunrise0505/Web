package edu.campus.venue;

import java.time.LocalDateTime;
import jakarta.persistence.*;

/**
 * 自助重置密码的一次性验证码。只保存 BCrypt 摘要，不保存明文验证码；
 * 主键复用用户 ID，因此每个账号同一时刻最多只有一个有效验证码。
 */
@Entity
@Table(name = "password_recovery_code")
class PasswordRecoveryCode {
    @Id @Column(name = "user_id")
    Long userId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    AppUser user;

    @Column(name = "code_hash", nullable = false, length = 100)
    String codeHash;

    @Column(nullable = false)
    LocalDateTime expiresAt;

    @Column(nullable = false)
    int attempts;

    @Column(nullable = false)
    LocalDateTime createdAt;

    protected PasswordRecoveryCode() {}

    PasswordRecoveryCode(AppUser user) {
        this.user = user;
    }
}
