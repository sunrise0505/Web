package edu.campus.venue;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface SlotOccupancyRepository extends JpaRepository<SlotOccupancy, Long> {
    @Modifying
    @Query("delete from SlotOccupancy s where s.booking.id = :bookingId")
    void release(@Param("bookingId") Long bookingId);

    @Modifying
    @Query("""
        delete from SlotOccupancy s where s.court.id = :courtId and s.slotDate = :today
          and s.booking.id in (select b.id from Booking b where b.date = :today and b.status = :pending and b.startHour <= :nowHour)
        """)
    void releaseExpired(@Param("courtId") Long courtId, @Param("today") LocalDate today,
                        @Param("nowHour") int nowHour, @Param("pending") Booking.Status pending);

    List<SlotOccupancy> findByBookingIdOrderBySlotHour(Long bookingId);

    @Query("""
            select count(s) from SlotOccupancy s
            where s.slotDate = :date
              and s.court.enabled = true and s.court.deleted = false
              and s.court.venue.enabled = true and s.court.venue.deleted = false
              and not (s.booking.status = :pending and s.booking.startHour <= :nowHour)
            """)
    long countOccupiedOn(@Param("date") LocalDate date, @Param("nowHour") int nowHour,
                         @Param("pending") Booking.Status pending);
}
