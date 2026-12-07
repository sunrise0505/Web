package edu.campus.venue;

import java.util.List;
import org.springframework.data.jpa.repository.*;

public interface BookingEventRepository extends JpaRepository<BookingEvent, Long> {
    @EntityGraph(attributePaths = "actor")
    List<BookingEvent> findByBookingIdOrderByCreatedAtAscIdAsc(Long bookingId);
}
