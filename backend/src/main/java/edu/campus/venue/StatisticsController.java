package edu.campus.venue;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@RestController
@RequestMapping({"/api/admin/statistics", "/api/statistics"})
class StatisticsController {
    private final BookingRepository bookings;
    private final VenueRepository venues;
    private final Clock clock;

    StatisticsController(BookingRepository bookings, VenueRepository venues, Clock clock) {
        this.bookings = bookings;
        this.venues = venues;
        this.clock = clock;
    }

    @GetMapping
    @Transactional(readOnly = true)
    Statistics statistics(@RequestParam(defaultValue = "7") int days) {
        if (days != 7 && days != 30) {
            throw new ResponseStatusException(BAD_REQUEST, "请选择近 7 天或近 30 天");
        }
        LocalDate end = LocalDate.now(clock);
        LocalDate start = end.minusDays(days - 1L);
        Map<LocalDate, Long> byDate = new HashMap<>();
        Map<String, Long> byCampus = new HashMap<>();
        for (var group : bookings.countByDateAndCampus(start, end)) {
            byDate.merge(group.getBookingDate(), group.getBookingCount(), Long::sum);
            byCampus.merge(group.getCampus(), group.getBookingCount(), Long::sum);
        }
        List<Daily> daily = start.datesUntil(end.plusDays(1))
                .map(date -> new Daily(date, byDate.getOrDefault(date, 0L)))
                .toList();
        List<Campus> campuses = venues.countByCampus().stream()
                .map(group -> new Campus(group.getCampus(), group.getVenueCount(), group.getOpenCount(),
                        byCampus.getOrDefault(group.getCampus(), 0L)))
                .toList();
        return new Statistics(start, end, daily, campuses);
    }

    record Daily(LocalDate date, long count) {}
    record Campus(String name, long venueCount, long openCount, long bookingCount) {}
    record Statistics(LocalDate startDate, LocalDate endDate, List<Daily> daily, List<Campus> campuses) {}
}
