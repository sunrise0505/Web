package edu.campus.venue;

import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import static org.springframework.http.HttpStatus.*;

@RestController
class AccountController {
    private final AccountService accounts;
    private final SessionRegistry sessions;

    AccountController(AccountService accounts, SessionRegistry sessions) {
        this.accounts = accounts;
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
    void changePassword(Principal principal, @Valid @RequestBody AccountService.PasswordChange form) {
        accounts.changePassword(principal.getName(), form);
        expire(principal.getName());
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
