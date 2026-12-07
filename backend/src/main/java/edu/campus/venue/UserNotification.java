package edu.campus.venue;

import java.time.LocalDateTime;
import jakarta.persistence.*;

/** Persistent inbox events keep link IDs, so old messages are not tied to live entity lifecycles. */
@Entity
@Table(name = "user_notification",
        uniqueConstraints = @UniqueConstraint(name = "uk_notification_recipient_event", columnNames = {"recipient_id", "event_key"}),
        indexes = {
            @Index(name = "idx_notification_recipient_created", columnList = "recipient_id,created_at,id"),
            @Index(name = "idx_notification_recipient_read", columnList = "recipient_id,read_at")
        })
public class UserNotification {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(nullable = false) public Long recipientId;
    @Column(nullable = false, length = 120) public String eventKey;
    @Column(nullable = false, length = 40) public String type;
    @Column(nullable = false, length = 120) public String title;
    @Column(nullable = false, length = 1000) public String message;
    public Long bookingId;
    public Long reviewId;
    @Column(nullable = false) public LocalDateTime createdAt;
    public LocalDateTime readAt;
    protected UserNotification() {}
}
