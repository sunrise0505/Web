package edu.campus.venue;

import java.time.LocalDate;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface VenueReviewRepository extends JpaRepository<VenueReview, Long> {
    boolean existsByBookingId(Long bookingId);

    @Override @EntityGraph(attributePaths = {"booking", "booking.user", "booking.venue"})
    Optional<VenueReview> findById(Long id);

    @Query("select r.booking.venue.id from VenueReview r where r.id = :id")
    Optional<Long> findVenueId(@Param("id") Long id);

    @EntityGraph(attributePaths = {"booking", "booking.user", "booking.venue"})
    Page<VenueReview> findByBookingVenueIdOrderByCreatedAtDescIdDesc(Long venueId, Pageable pageable);

    @EntityGraph(attributePaths = {"booking", "booking.user", "booking.venue"})
    Page<VenueReview> findByBookingUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    @EntityGraph(attributePaths = {"booking", "booking.user", "booking.venue"})
    @Query("select r from VenueReview r where :unrepliedOnly = false or r.reply is null order by r.createdAt desc, r.id desc")
    Page<VenueReview> findForManagement(@Param("unrepliedOnly") boolean unrepliedOnly, Pageable pageable);

    @Query("select coalesce(avg(r.rating), 0.0) from VenueReview r where r.booking.venue.id = :venueId")
    double averageRating(@Param("venueId") Long venueId);

    @Query("""
            select b from Booking b join fetch b.user join fetch b.venue
            where b.user.id = :userId and b.status = :checkedIn
              and (b.date < :today or (b.date = :today and b.startHour + b.durationHours <= :hour))
              and not exists (select r.id from VenueReview r where r.booking.id = b.id)
            order by b.date desc, b.startHour desc, b.id desc
            """)
    List<Booking> findEligibleBookings(@Param("userId") Long userId, @Param("checkedIn") Booking.Status checkedIn,
            @Param("today") LocalDate today, @Param("hour") int hour, Pageable pageable);
}
