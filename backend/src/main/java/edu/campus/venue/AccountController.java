package edu.campus.venue;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
class AccountController {
    private final AccountService accounts;
    private final PasswordRecoveryService recovery;
    private final SessionRegistry sessions;

    AccountController(AccountService accounts, PasswordRecoveryService recovery, SessionRegistry sessions) {
        this.accounts = accounts;
        this.recovery = recovery;
        this.sessions = sessions;
    }

    @PostMapping("/auth/register")
    @ResponseStatus(CREATED)
    void register(@Valid @RequestBody AccountService.Registration form) { accounts.register(form); }

    @PostMapping("/auth/password-reset-request")
    @ResponseStatus(NO_CONTENT)
    void requestPasswordReset(@Valid @RequestBody AccountService.ResetRequestForm form) {
        accounts.requestPasswordReset(form.username());
    }

    /**
     * 申请自助重置验证码。无论账号是否存在都返回相同文案，只有演示回显开启时才附带验证码。
     */
    @PostMapping("/auth/recovery/send-code")
    Map<String, Object> sendRecoveryCode(@Valid @RequestBody PasswordRecoveryService.SendCodeForm form) {
        PasswordRecoveryService.Issued issued = recovery.issue(form.username());
        if (issued != null) recovery.deliver(issued);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", "如果账号存在且已绑定邮箱，验证码已发送，"
                + PasswordRecoveryService.CODE_TTL_MINUTES + " 分钟内有效。");
        if (issued != null && recovery.demoEcho()) {
            body.put("demoCode", issued.code());
            body.put("maskedEmail", maskEmail(issued.email()));
            body.put("expiresAt", issued.expiresAt());
        }
        return body;
    }

    @PostMapping("/auth/recovery/reset")
    @ResponseStatus(NO_CONTENT)
    void resetWithCode(@Valid @RequestBody PasswordRecoveryService.ResetForm form) {
        String changed = recovery.reset(form.username(), form.code(), form.newPassword());
        if (changed == null) {
            throw new ResponseStatusException(BAD_REQUEST, "验证码不正确或已失效，请重新申请");
        }
        expire(changed);
    }

    private static String maskEmail(String email) {
        int at = email.indexOf('@');
        if (at <= 1) return "*" + email;
        return email.charAt(0) + "***" + email.substring(at);
    }

    @GetMapping("/api/profile/password-reset-status")
    Map<String, String> resetStatus(Principal principal) {
        return Map.of("status", accounts.resetStatus(principal.getName()));
    }

    @GetMapping("/api/profile")
    AccountService.Profile profile(Principal principal) { return accounts.profile(principal.getName()); }

    @PutMapping("/api/profile")
    AccountService.Profile update(Principal principal, @Valid @RequestBody AccountService.ProfileForm form) {
        return accounts.updateProfile(principal.getName(), form);
    }

    @PostMapping("/api/profile/password")
    @ResponseStatus(NO_CONTENT)
    void changePassword(Principal principal, HttpSession session, @Valid @RequestBody AccountService.PasswordChange form) {
        accounts.changePassword(principal.getName(), form);
        expire(principal.getName());
        // 立即清理当前会话，避免下一次登录获取 CSRF 令牌时才触发过期响应。
        session.invalidate();
    }

    @GetMapping("/api/admin/users")
    List<AccountService.AccountRow> users() { return accounts.accounts(); }

    @PutMapping("/api/admin/users/{id}/role")
    @ResponseStatus(NO_CONTENT)
    void changeRole(Principal principal, @PathVariable Long id, @Valid @RequestBody AccountService.RoleForm form) {
        String changed = accounts.changeRole(principal.getName(), id, form);
        if (changed != null) expire(changed);
    }

    @PostMapping("/api/admin/users/{id}/reset-password")
    @ResponseStatus(NO_CONTENT)
    void resetPassword(@PathVariable Long id) {
        expire(accounts.resetStudentPassword(id));
    }

    private void expire(String username) {
        for (Object principal : sessions.getAllPrincipals()) {
            if (principal instanceof UserDetails user && user.getUsername().equals(username)) {
                sessions.getAllSessions(principal, false).forEach(session -> session.expireNow());
            }
        }
    }
}
