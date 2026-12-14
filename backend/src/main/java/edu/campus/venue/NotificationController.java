package edu.campus.venue;

import java.security.Principal;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationService notifications;
    public NotificationController(NotificationService notifications) { this.notifications = notifications; }

    @GetMapping
    NotificationService.Inbox list(Principal principal, @RequestParam(defaultValue = "0") int page,
                                   @RequestParam(defaultValue = "false") boolean unreadOnly) {
        return notifications.list(principal.getName(), page, unreadOnly);
    }

    @GetMapping("/unread-count")
    Map<String, Long> unreadCount(Principal principal) {
        return Map.of("count", notifications.unreadCount(principal.getName()),
                "latestLostId", notifications.latestLostId(principal.getName()));
    }

    @PostMapping("/{id}/read") @ResponseStatus(HttpStatus.NO_CONTENT)
    void markRead(Principal principal, @PathVariable Long id) { notifications.markRead(principal.getName(), id); }

    @PostMapping("/read-all") @ResponseStatus(HttpStatus.NO_CONTENT)
    void markAllRead(Principal principal) { notifications.markAllRead(principal.getName()); }
}
