package edu.campus.venue;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Locale;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

/**
 * 自助重置密码。验证码只保存 BCrypt 摘要，并带过期时间与错误次数上限。
 * 对外接口一律不区分「账号不存在」和「验证码错误」，避免被用来枚举账号。
 */
@Service
@Transactional(readOnly = true)
class PasswordRecoveryService {
    static final int CODE_TTL_MINUTES = 10;
    static final int RESEND_SECONDS = 60;
    static final int MAX_ATTEMPTS = 5;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Logger log = LoggerFactory.getLogger(PasswordRecoveryService.class);

    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final PasswordRecoveryCodeRepository codes;
    private final PasswordResetRequestRepository resetRequests;
    private final PasswordEncoder encoder;
    private final Clock clock;
    private final ObjectProvider<JavaMailSender> mail;
    private final boolean mailEnabled;
    private final boolean demoEcho;

    PasswordRecoveryService(UserRepository users, UserProfileRepository profiles, PasswordRecoveryCodeRepository codes,
                            PasswordResetRequestRepository resetRequests, PasswordEncoder encoder, Clock clock,
                            ObjectProvider<JavaMailSender> mail,
                            @Value("${app.recovery.mail-enabled:false}") boolean mailEnabled,
                            @Value("${app.recovery.demo-echo:true}") boolean demoEcho) {
        this.users = users; this.profiles = profiles; this.codes = codes; this.resetRequests = resetRequests;
        this.encoder = encoder; this.clock = clock; this.mail = mail;
        this.mailEnabled = mailEnabled; this.demoEcho = demoEcho;
    }

    /** 生成的验证码只用于本次投递，调用方负责送达后丢弃明文。 */
    record Issued(String email, String code, LocalDateTime expiresAt) {}

    record SendCodeForm(@NotBlank @Pattern(regexp = "[a-zA-Z0-9_.-]{3,40}") String username) {}

    record ResetForm(@NotBlank @Pattern(regexp = "[a-zA-Z0-9_.-]{3,40}") String username,
                     @NotBlank @Pattern(regexp = "\\d{6}") String code,
                     @NotBlank @Size(min = 8, max = 64) String newPassword) {}

    boolean demoEcho() { return demoEcho; }

    /**
     * 为学生账号生成一次性验证码。账号不存在、不是学生或未绑定邮箱时返回 null，
     * 由调用方返回统一的成功文案，不向客户端暴露差异。
     */
    @Transactional
    Issued issue(String username) {
        AppUser user = users.lockByUsername(normalized(username)).orElse(null);
        if (user == null || !user.role.equals("STUDENT")) return null;
        UserProfile profile = profiles.findById(user.id).orElse(null);
        if (profile == null || profile.email == null || profile.email.isBlank()) return null;
        LocalDateTime now = LocalDateTime.now(clock);
        PasswordRecoveryCode record = codes.lockByUserId(user.id).orElseGet(() -> new PasswordRecoveryCode(user));
        if (record.codeHash != null && record.createdAt != null
                && now.isBefore(record.createdAt.plusSeconds(RESEND_SECONDS))) {
            return null;
        }
        String code = "%06d".formatted(RANDOM.nextInt(1_000_000));
        record.codeHash = encoder.encode(code);
        record.expiresAt = now.plusMinutes(CODE_TTL_MINUTES);
        record.attempts = 0;
        record.createdAt = now;
        codes.save(record);
        return new Issued(profile.email, code, record.expiresAt);
    }

    /**
     * 校验验证码并更新密码，成功时返回账号名供调用方注销已有会话。
     * 失败返回 null 而不是抛异常，这样错误次数才能随事务一起提交。
     */
    @Transactional
    String reset(String username, String code, String newPassword) {
        if (newPassword.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(BAD_REQUEST, "密码的 UTF-8 编码不得超过 72 字节");
        }
        AppUser user = users.lockByUsername(normalized(username)).orElse(null);
        if (user == null || !user.role.equals("STUDENT")) return null;
        PasswordRecoveryCode record = codes.lockByUserId(user.id).orElse(null);
        if (record == null) return null;
        LocalDateTime now = LocalDateTime.now(clock);
        if (record.attempts >= MAX_ATTEMPTS || !now.isBefore(record.expiresAt)) {
            codes.delete(record);
            return null;
        }
        record.attempts++;
        if (code.getBytes(StandardCharsets.UTF_8).length > 72 || !encoder.matches(code, record.codeHash)) {
            codes.save(record);
            return null;
        }
        user.passwordHash = encoder.encode(newPassword);
        codes.delete(record);
        resetRequests.deleteById(user.id);
        profiles.findById(user.id).ifPresent(profile -> profile.recoveryHash = null);
        return user.username;
    }

    /** 邮件投递失败不应影响验证码本身，记录日志后由用户重新申请。 */
    void deliver(Issued issued) {
        if (!mailEnabled) return;
        JavaMailSender sender = mail.getIfAvailable();
        if (sender == null) {
            log.warn("app.recovery.mail-enabled=true 但没有可用的 JavaMailSender，验证码未发送");
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(issued.email());
        message.setSubject("校园体育服务平台 · 密码重置验证码");
        message.setText("你的密码重置验证码是 " + issued.code() + "，" + CODE_TTL_MINUTES
                + " 分钟内有效，连续输错 " + MAX_ATTEMPTS + " 次后失效。如非本人操作请忽略本邮件。");
        try {
            sender.send(message);
        } catch (RuntimeException exception) {
            log.warn("验证码邮件发送失败，账号 {}", issued.email(), exception);
        }
    }

    private static String normalized(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }
}
