package edu.campus.venue;

import java.time.*;
import java.util.List;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<UserNotification, Long> {
    Page<UserNotification> findByRecipientId(Long recipientId, Pageable pageable);
    Page<UserNotification> findByRecipientIdAndReadAtIsNull(Long recipientId, Pageable pageable);
    long countByRecipientIdAndReadAtIsNull(Long recipientId);
    @Query("select coalesce(max(i.id), 0) from LostItem i where i.publisher.id <> :userId and i.state = :state")
    long latestLostId(@Param("userId") Long userId, @Param("state") LostItem.State state);

    boolean existsByIdAndRecipientId(Long id, Long recipientId);
    boolean existsByRecipientIdAndEventKey(Long recipientId, String eventKey);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update UserNotification n set n.readAt = :now where n.id = :id and n.recipientId = :recipientId and n.readAt is null")
    int markRead(@Param("id") Long id, @Param("recipientId") Long recipientId, @Param("now") LocalDateTime now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update UserNotification n set n.readAt = :now where n.recipientId = :recipientId and n.readAt is null")
    int markAllRead(@Param("recipientId") Long recipientId, @Param("now") LocalDateTime now);

    @Query("select u from AppUser u where u.role = 'ADMIN' order by u.id")
    List<AppUser> administrators();

    // IDs only: each candidate is rechecked under its venue lock in a separate transaction.
    @Query("""
            select b.id from Booking b
            where b.status = :status and b.date between :today and :horizon
              and (b.date > :today or b.startHour + b.durationHours > :currentHour)
              and (b.date < :horizon or b.startHour <= :horizonHour)
              and not exists (select n.id from UserNotification n
                  where n.bookingId = b.id and n.type = 'CHECK_IN_REMINDER' and n.recipientId = b.user.id)
            order by b.id
            """)
    List<Long> reminderCandidates(@Param("status") Booking.Status status, @Param("today") LocalDate today,
                                  @Param("horizon") LocalDate horizon, @Param("currentHour") int currentHour,
                                  @Param("horizonHour") int horizonHour, Pageable pageable);
}
