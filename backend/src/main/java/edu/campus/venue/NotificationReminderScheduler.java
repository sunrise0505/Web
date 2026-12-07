package edu.campus.venue;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "app.notifications.reminders-enabled", havingValue = "true", matchIfMissing = true)
public class NotificationReminderScheduler {
    private static final Logger log = LoggerFactory.getLogger(NotificationReminderScheduler.class);
    private final NotificationService notifications;
    public NotificationReminderScheduler(NotificationService notifications) { this.notifications = notifications; }

    @Scheduled(fixedDelayString = "${app.notifications.reminder-interval-ms:60000}",
               initialDelayString = "${app.notifications.reminder-initial-delay-ms:10000}")
    public void remind() {
        for (Long bookingId : notifications.reminderCandidateIds()) {
            try {
                notifications.sendCheckInReminder(bookingId);
            } catch (RuntimeException exception) {
                // A failed item is retried next run; other bookings still receive their reminders.
                log.warn("Unable to create check-in reminder for booking {}", bookingId, exception);
            }
        }
    }
}
