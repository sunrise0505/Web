package edu.campus.venue;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.hibernate.Hibernate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@Transactional(readOnly = true)
class AccountService {
    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final PasswordEncoder encoder;
    private final PasswordResetRequestRepository resetRequests;
    private final PasswordRecoveryCodeRepository recoveryCodes;

    AccountService(UserRepository users, UserProfileRepository profiles, PasswordEncoder encoder,
                   PasswordResetRequestRepository resetRequests, PasswordRecoveryCodeRepository recoveryCodes) {
        this.users = users;
        this.profiles = profiles;
        this.encoder = encoder;
        this.resetRequests = resetRequests;
        this.recoveryCodes = recoveryCodes;
    }

    @Transactional
    void register(Registration form) {
        String username = normalizedUsername(form.username());
        if (users.findByUsername(username).isPresent()) throw duplicateUsername();
        AppUser user = new AppUser(username, encodePassword(form.password()), form.displayName().trim(), "STUDENT");
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw duplicateUsername();
        }
        if (form.email() != null && !form.email().isBlank()) {
            UserProfile profile = new UserProfile(user);
            profile.email = form.email().trim();
            profiles.save(profile);
        }
    }

    Profile profile(String username) {
        AppUser user = users.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED, "请重新登录"));
        return profileView(user, profiles.findById(user.id).orElse(null));
    }

    @Transactional
    Profile updateProfile(String username, ProfileForm form) {
        AppUser user = lockedUser(username);
        user.displayName = form.displayName().trim();
        UserProfile profile = profileForWrite(user);
        String email = form.email() == null || form.email().isBlank() ? null : form.email().trim();
        if (!java.util.Objects.equals(profile.email, email)) recoveryCodes.deleteById(user.id);
        profile.email = email;
        return profileView(user, profiles.save(profile));
    }

    @Transactional
    void changePassword(String username, PasswordChange form) {
        AppUser user = lockedUser(username);
        if (!matchesPassword(form.currentPassword(), user.passwordHash)) {
            throw new ResponseStatusException(BAD_REQUEST, "当前密码不正确");
        }
        user.passwordHash = encodePassword(form.newPassword());
        resetRequests.deleteById(user.id);
        recoveryCodes.deleteById(user.id);
        profiles.findById(user.id).ifPresent(profile -> profile.recoveryHash = null);
    }

    @Transactional
    void requestPasswordReset(String username) {
        users.lockByUsername(normalizedUsername(username.trim())).filter(user -> user.role.equals("STUDENT")).ifPresent(user -> {
            PasswordResetRequest request = resetRequests.findById(user.id).orElseGet(() -> new PasswordResetRequest(user.id));
            if (!"PENDING".equals(request.status)) {
                request.status = "PENDING";
                request.requestedAt = LocalDateTime.now();
                request.resolvedAt = null;
                resetRequests.save(request);
            }
        });
    }

    String resetStatus(String username) {
        AppUser user = users.findByUsername(username).orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED, "请重新登录"));
        return resetRequests.findById(user.id).map(request -> request.status).orElse("NONE");
    }

    List<AccountRow> accounts() {
        Map<Long, String> emails = new HashMap<>();
        for (UserProfile profile : profiles.findAll()) emails.put(profile.userId, profile.email);
        var resetStatuses = new HashMap<Long, String>();
        resetRequests.findAll().forEach(request -> resetStatuses.put(request.userId, request.status));
        return users.findAllByOrderByIdAsc().stream()
                .map(user -> Hibernate.unproxy(user, AppUser.class))
                .map(user -> new AccountRow(user.id, user.username, user.displayName, user.role, emails.get(user.id), resetStatuses.getOrDefault(user.id, "NONE")))
                .toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    String changeRole(String actorName, Long id, RoleForm form) {
        // Serialize administrator changes and recheck the actor in the locked set.
        var administrators = users.lockAdministrators();
        AppUser actor = administrators.stream().filter(user -> user.username.equals(actorName)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(FORBIDDEN, "需要管理员权限"));
        if (actor.id.equals(id)) {
            throw new ResponseStatusException(BAD_REQUEST, "不能修改自己的管理员权限");
        }
        AppUser target = users.lockById(id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "账号不存在"));
        if (target.role.equals(form.role())) return null;
        target.role = form.role();
        return target.username;
    }

    @Transactional
    String resetStudentPassword(Long id) {
        AppUser target = users.lockById(id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "账号不存在"));
        if (!target.role.equals("STUDENT")) {
            throw new ResponseStatusException(BAD_REQUEST, "只能重置学生账号密码");
        }
        target.passwordHash = encodePassword("123456");
        recoveryCodes.deleteById(target.id);
        resetRequests.findById(target.id).ifPresent(request -> {
            request.status = "RESOLVED";
            request.resolvedAt = LocalDateTime.now();
        });
        profiles.findById(target.id).ifPresent(profile -> profile.recoveryHash = null);
        return target.username;
    }

    private AppUser lockedUser(String username) {
        return users.lockByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED, "请重新登录"));
    }

    private UserProfile profileForWrite(AppUser user) {
        return profiles.findById(user.id).orElseGet(() -> new UserProfile(user));
    }

    private static Profile profileView(AppUser user, UserProfile profile) {
        String email = profile == null ? null : profile.email;
        // recoveryReady 表示账号已绑定邮箱，满足自助重置密码的前提。
        return new Profile(user.displayName, email, email != null && !email.isBlank());
    }

    private boolean matchesPassword(String password, String hash) {
        return password.getBytes(StandardCharsets.UTF_8).length <= 72 && encoder.matches(password, hash);
    }

    private String encodePassword(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(BAD_REQUEST, "密码的 UTF-8 编码不得超过 72 字节");
        }
        return encoder.encode(password);
    }

    private static String normalizedUsername(String name) { return name.toLowerCase(Locale.ROOT); }

    private static ResponseStatusException duplicateUsername() {
        return new ResponseStatusException(CONFLICT, "该账号已注册");
    }

    record Registration(
            @NotBlank @Pattern(regexp = "[a-zA-Z0-9_.-]{3,40}") String username,
            @NotBlank @Size(max = 40) String displayName,
            @NotBlank @Size(min = 8, max = 64) String password,
            @Email @Size(max = 254) String email) {}
    record Profile(String displayName, String email, boolean recoveryReady) {}
    record ProfileForm(@NotBlank @Size(max = 40) String displayName, @Email @Size(max = 254) String email) {}
    record PasswordChange(
            @NotBlank @Size(max = 100) String currentPassword,
            @NotBlank @Size(min = 8, max = 64) String newPassword) {}
    record AccountRow(Long id, String username, String displayName, String role, String email, String resetStatus) {}
    record ResetRequestForm(@NotBlank @Pattern(regexp = "[a-zA-Z0-9_.-]{3,40}") String username) {}
    record RoleForm(@NotBlank @Pattern(regexp = "ADMIN|STUDENT") String role) {}
}
