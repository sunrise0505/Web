package edu.campus.venue;
import java.time.LocalDate;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface BookingRepository extends JpaRepository<Booking, Long> {
    @Override @EntityGraph(attributePaths = {"user", "venue"})
    Optional<Booking> findById(Long id);
    @Query("select b.venue.id from Booking b where b.id = :id")
    Optional<Long> findVenueId(@Param("id") Long id);
    @EntityGraph(attributePaths = {"user", "venue"})
    List<Booking> findAllByOrderByCreatedAtDesc();
    @EntityGraph(attributePaths = {"user", "venue"})
    List<Booking> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<Booking> findByVenueIdAndDate(Long venueId, LocalDate date);
    List<Booking> findByUserIdAndDate(Long userId, LocalDate date);

    @Query("""
            select count(b) > 0 from Booking b
            where b.venue.id = :venueId
              and b.status in (:pending, :approved, :checkedIn)
              and (b.date > :today or (b.date = :today and (
                  (b.status = :pending and b.startHour > :nowHour)
                  or (b.status <> :pending and b.startHour + b.durationHours > :nowHour)
              )))
            """)
    boolean existsActiveForVenue(@Param("venueId") Long venueId, @Param("today") LocalDate today, @Param("nowHour") int nowHour,
                                 @Param("pending") Booking.Status pending, @Param("approved") Booking.Status approved,
                                 @Param("checkedIn") Booking.Status checkedIn);

    @Query("""
            select count(b) > 0 from Booking b
            where b.court.id = :courtId
              and b.status in (:pending, :approved, :checkedIn)
              and (b.date > :today or (b.date = :today and (
                  (b.status = :pending and b.startHour > :nowHour)
                  or (b.status <> :pending and b.startHour + b.durationHours > :nowHour)
              )))
            """)
    boolean existsActiveForCourt(@Param("courtId") Long courtId, @Param("today") LocalDate today, @Param("nowHour") int nowHour,
                                 @Param("pending") Booking.Status pending, @Param("approved") Booking.Status approved,
                                 @Param("checkedIn") Booking.Status checkedIn);

    @Modifying
    @Query("update Booking b set b.court = :court where b.venue.id = :venueId and b.court is null")
    void assignLegacyCourt(@Param("venueId") Long venueId, @Param("court") Court court);

    @EntityGraph(attributePaths = {"user", "venue"})
    List<Booking> findFirst5ByOrderByCreatedAtDescIdDesc();

    @EntityGraph(attributePaths = {"user", "venue"})
    List<Booking> findFirst5ByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    @Query("""
            select count(b) as totalBookings,
                   coalesce(sum(case when b.status = :pending and
                       (b.date > :today or (b.date = :today and b.startHour > :nowHour))
                       then 1 else 0 end), 0) as pendingBookings,
                   coalesce(sum(case when b.date = :today and (
                       b.status = :checkedIn
                       or (b.status = :pending and b.startHour > :nowHour)
                       or (b.status = :approved and b.startHour + b.durationHours > :nowHour)
                   ) then 1 else 0 end), 0) as todayBookings
            from Booking b
            where (:includeAllUsers = true or b.user.id = :userId)
            """)
    DashboardCounts dashboardCounts(@Param("includeAllUsers") boolean includeAllUsers, @Param("userId") Long userId,
                                    @Param("today") LocalDate today, @Param("nowHour") int nowHour,
                                    @Param("pending") Booking.Status pending, @Param("approved") Booking.Status approved,
                                    @Param("checkedIn") Booking.Status checkedIn);

    @Query("""
            select b.date as bookingDate, count(b) as bookingCount
            from Booking b
            where (:includeAllUsers = true or b.user.id = :userId)
              and b.date between :fromDate and :today
              and b.status in :includedStatuses
              and (b.status <> :pending or (b.date = :today and b.startHour > :nowHour))
            group by b.date
            """)
    List<DailyBookingCount> dailyBookingCounts(@Param("includeAllUsers") boolean includeAllUsers, @Param("userId") Long userId,
                                               @Param("fromDate") LocalDate fromDate, @Param("today") LocalDate today,
                                               @Param("nowHour") int nowHour, @Param("includedStatuses") Collection<Booking.Status> includedStatuses,
                                               @Param("pending") Booking.Status pending);

    @Query("""
            select b.date as bookingDate, b.venue.campus as campus, count(b) as bookingCount
            from Booking b
            where b.date between :start and :end
            group by b.date, b.venue.campus
            """)
    List<CampusBookingCount> countByDateAndCampus(@Param("start") LocalDate start, @Param("end") LocalDate end);

    @Query("""
            select coalesce(sum(case when b.date = :today then 1 else 0 end), 0) as todayBookings,
                   coalesce(sum(case when b.date = :today and b.status = :checkedIn then 1 else 0 end), 0) as todayCheckedIn,
                   coalesce(sum(case when b.date = :today and b.status = :approved and b.checkedInAt is null
                       and b.startHour + b.durationHours <= :nowHour then 1 else 0 end), 0) as todayNoShow,
                   coalesce(sum(case when b.status = :pending
                       and (b.date > :today or (b.date = :today and b.startHour > :nowHour)) then 1 else 0 end), 0) as pendingBookings
            from Booking b
            """)
    TodayCounts todayCounts(@Param("today") LocalDate today, @Param("nowHour") int nowHour,
                            @Param("pending") Booking.Status pending, @Param("approved") Booking.Status approved,
                            @Param("checkedIn") Booking.Status checkedIn);

    @Query("""
            select b.status as status, count(b) as total
            from Booking b
            where b.date between :start and :end
            group by b.status
            """)
    List<StatusCount> countByStatusInRange(@Param("start") LocalDate start, @Param("end") LocalDate end);

    @Query("""
            select coalesce(sum(case when b.status = :pending
                and (b.date < :today or (b.date = :today and b.startHour <= :nowHour)) then 1 else 0 end), 0) as expired,
                   coalesce(sum(case when b.status = :approved and b.checkedInAt is null
                and (b.date < :today or (b.date = :today and b.startHour + b.durationHours <= :nowHour)) then 1 else 0 end), 0) as noShow
            from Booking b
            where b.date between :start and :end
            """)
    VirtualStatusCount countVirtualStatuses(@Param("start") LocalDate start, @Param("end") LocalDate end,
                                            @Param("today") LocalDate today, @Param("nowHour") int nowHour,
                                            @Param("pending") Booking.Status pending, @Param("approved") Booking.Status approved);

    @Query("""
            select b.venue.category as category, count(b) as total
            from Booking b
            where b.date between :start and :end
            group by b.venue.category
            order by count(b) desc, b.venue.category asc
            """)
    List<CategoryCount> countByCategoryInRange(@Param("start") LocalDate start, @Param("end") LocalDate end);

    @Query("""
            select b.venue.id as venueId, b.venue.name as venueName, b.venue.campus as campus,
                   b.venue.category as category, count(b) as total
            from Booking b
            where b.date between :start and :end and b.venue.deleted = false
            group by b.venue.id, b.venue.name, b.venue.campus, b.venue.category
            order by count(b) desc, b.venue.id asc
            """)
    List<VenueRanking> rankVenuesInRange(@Param("start") LocalDate start, @Param("end") LocalDate end);

    interface CampusBookingCount extends DailyBookingCount {
        String getCampus();
    }

    interface TodayCounts {
        long getTodayBookings();
        long getTodayCheckedIn();
        long getTodayNoShow();
        long getPendingBookings();
    }

    interface StatusCount {
        Booking.Status getStatus();
        long getTotal();
    }

    interface VirtualStatusCount {
        long getExpired();
        long getNoShow();
    }

    interface CategoryCount {
        String getCategory();
        long getTotal();
    }

    interface VenueRanking {
        Long getVenueId();
        String getVenueName();
        String getCampus();
        String getCategory();
        long getTotal();
    }

    interface DashboardCounts {
        long getTotalBookings();
        long getPendingBookings();
        long getTodayBookings();
    }

    interface DailyBookingCount {
        LocalDate getBookingDate();
        long getBookingCount();
    }
}
