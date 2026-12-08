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
            select count(r) as total, coalesce(avg(r.rating), 0.0) as averageRating,
                   coalesce(sum(case when r.reply is not null then 1 else 0 end), 0) as replied,
                   coalesce(sum(case when r.rating >= 4 then 1 else 0 end), 0) as positive
            from VenueReview r
            """)
    ReviewSummary summary();

    @Query("""
            select r.booking.venue.id as venueId, r.booking.venue.name as name,
                   r.booking.venue.campus as campus, avg(r.rating) as averageRating, count(r) as total
            from VenueReview r
            where r.booking.venue.deleted = false
            group by r.booking.venue.id, r.booking.venue.name, r.booking.venue.campus
            order by avg(r.rating) desc, count(r) desc, r.booking.venue.id asc
            """)
    List<VenueRating> venueRatings();

    interface VenueRating {
        Long getVenueId();
        String getName();
        String getCampus();
        double getAverageRating();
        long getTotal();
    }

    interface ReviewSummary {
        long getTotal();
        double getAverageRating();
        long getReplied();
        long getPositive();
    }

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
