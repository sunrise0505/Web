package edu.campus.venue;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static edu.campus.venue.Booking.Status.*;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@RestController
@RequestMapping({"/api/admin/statistics", "/api/statistics"})
class StatisticsController {
    /** 场馆预约排行的展示条数。 */
    private static final int RANKING_LIMIT = 8;

    private final BookingRepository bookings;
    private final VenueRepository venues;
    private final RepairTicketRepository repairs;
    private final EquipmentRepository equipment;
    private final EquipmentLoanRepository loans;
    private final CampusActivityRepository activities;
    private final ActivityEnrollmentRepository enrollments;
    private final VenueReviewRepository reviews;
    private final Clock clock;

    StatisticsController(BookingRepository bookings, VenueRepository venues, RepairTicketRepository repairs,
                         EquipmentRepository equipment, EquipmentLoanRepository loans,
                         CampusActivityRepository activities, ActivityEnrollmentRepository enrollments,
                         VenueReviewRepository reviews, Clock clock) {
        this.bookings = bookings;
        this.venues = venues;
        this.repairs = repairs;
        this.equipment = equipment;
        this.loans = loans;
        this.activities = activities;
        this.enrollments = enrollments;
        this.reviews = reviews;
        this.clock = clock;
    }

    @GetMapping
    @Transactional(readOnly = true)
    Statistics statistics(@RequestParam(defaultValue = "7") int days) {
        if (days != 7 && days != 30) {
            throw new ResponseStatusException(BAD_REQUEST, "请选择近 7 天或近 30 天");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate end = now.toLocalDate();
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

        Map<String, Long> statusCounts = statusCounts(start, end, now);
        return new Statistics(start, end, daily, campuses,
                statusItems(statusCounts), rates(statusCounts),
                categories(start, end), venueRanking(start, end),
                repairStats(), loanStats(), activityStats(), reviewStats());
    }

    /** 落库状态与两个查询时计算的虚拟状态（过期、爽约）合并成一份互斥分布。 */
    private Map<String, Long> statusCounts(LocalDate start, LocalDate end, LocalDateTime now) {
        Map<Booking.Status, Long> persisted = new EnumMap<>(Booking.Status.class);
        for (var group : bookings.countByStatusInRange(start, end)) {
            persisted.merge(group.getStatus(), group.getTotal(), Long::sum);
        }
        var virtual = bookings.countVirtualStatuses(start, end, now.toLocalDate(), now.getHour(), PENDING, APPROVED);
        long expired = virtual.getExpired();
        long noShow = virtual.getNoShow();

        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put("CHECKED_IN", persisted.getOrDefault(CHECKED_IN, 0L));
        counts.put("APPROVED", Math.max(0, persisted.getOrDefault(APPROVED, 0L) - noShow));
        counts.put("PENDING", Math.max(0, persisted.getOrDefault(PENDING, 0L) - expired));
        counts.put("NO_SHOW", noShow);
        counts.put("EXPIRED", expired);
        counts.put("REJECTED", persisted.getOrDefault(REJECTED, 0L));
        counts.put("CANCELLED", persisted.getOrDefault(CANCELLED, 0L));
        return counts;
    }

    private List<StatusItem> statusItems(Map<String, Long> counts) {
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        List<StatusItem> items = new ArrayList<>();
        counts.forEach((status, count) -> items.add(new StatusItem(status, count, percent(count, total))));
        return List.copyOf(items);
    }

    private Rates rates(Map<String, Long> counts) {
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        long approvedAll = counts.get("APPROVED") + counts.get("CHECKED_IN") + counts.get("NO_SHOW");
        long reviewed = approvedAll + counts.get("REJECTED");
        long pendingAll = counts.get("PENDING") + counts.get("EXPIRED");
        long attended = counts.get("CHECKED_IN") + counts.get("NO_SHOW");
        return new Rates(total,
                percent(approvedAll, reviewed),
                percent(counts.get("CANCELLED"), total),
                percent(counts.get("NO_SHOW"), attended),
                percent(counts.get("EXPIRED"), pendingAll),
                percent(counts.get("CHECKED_IN"), attended));
    }

    private List<NamedCount> categories(LocalDate start, LocalDate end) {
        var groups = bookings.countByCategoryInRange(start, end);
        long total = groups.stream().mapToLong(BookingRepository.CategoryCount::getTotal).sum();
        return groups.stream()
                .map(group -> new NamedCount(group.getCategory(), group.getTotal(), percent(group.getTotal(), total)))
                .toList();
    }

    private List<VenueRank> venueRanking(LocalDate start, LocalDate end) {
        var groups = bookings.rankVenuesInRange(start, end);
        long top = groups.isEmpty() ? 0 : groups.get(0).getTotal();
        return groups.stream().limit(RANKING_LIMIT)
                .map(group -> new VenueRank(group.getVenueId(), group.getVenueName(), group.getCampus(),
                        group.getCategory(), group.getTotal(), percent(group.getTotal(), top)))
                .toList();
    }

    private RepairStats repairStats() {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (var status : RepairTicket.Status.values()) byStatus.put(status.name(), 0L);
        for (var group : repairs.countGroupByStatus()) byStatus.put(group.getStatus().name(), group.getTotal());
        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();
        long open = byStatus.get(RepairTicket.Status.SUBMITTED.name()) + byStatus.get(RepairTicket.Status.PROCESSING.name());
        List<NamedCount> categories = repairs.countGroupByCategory().stream()
                .map(group -> new NamedCount(group.getCategory(), group.getTotal(), percent(group.getTotal(), total)))
                .toList();
        return new RepairStats(total, open, byStatus, categories);
    }

    private LoanStats loanStats() {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (var status : EquipmentLoan.Status.values()) byStatus.put(status.name(), 0L);
        for (var group : loans.countGroupByStatus()) byStatus.put(group.getStatus().name(), group.getTotal());
        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();
        var stock = equipment.stockSummary();
        long lent = Math.max(0, stock.getStock() - stock.getAvailable());
        return new LoanStats(total, byStatus, stock.getItems(), stock.getStock(), stock.getAvailable(),
                percent(lent, stock.getStock()));
    }

    private ActivityStats activityStats() {
        var published = activities.publishedSummary();
        long enrolled = enrollments.countActiveInPublished();
        return new ActivityStats(published.getTotal(), activities.countActiveActivities(), published.getCapacity(), enrolled,
                percent(enrolled, published.getCapacity()));
    }

    private ReviewStats reviewStats() {
        var summary = reviews.summary();
        return new ReviewStats(summary.getTotal(),
                Math.round(summary.getAverageRating() * 10) / 10.0,
                summary.getReplied(), percent(summary.getReplied(), summary.getTotal()),
                percent(summary.getPositive(), summary.getTotal()),
                reviews.venueRatings().stream().limit(RANKING_LIMIT)
                    .map(group -> new VenueRating(group.getVenueId(), group.getName(), group.getCampus(),
                            Math.round(group.getAverageRating() * 10) / 10.0, group.getTotal()))
                    .toList());
    }

    private static double percent(long part, long total) {
        return total == 0 ? 0 : Math.round(part * 1000.0 / total) / 10.0;
    }

    record Daily(LocalDate date, long count) {}
    record Campus(String name, long venueCount, long openCount, long bookingCount) {}
    record StatusItem(String status, long count, double share) {}
    record Rates(long total, double approvalRate, double cancelRate, double noShowRate, double expireRate,
                 double checkInRate) {}
    record NamedCount(String name, long count, double share) {}
    record VenueRank(Long venueId, String name, String campus, String category, long count, double ratio) {}
    record RepairStats(long total, long open, Map<String, Long> byStatus, List<NamedCount> categories) {}
    record LoanStats(long total, Map<String, Long> byStatus, long items, long stock, long available,
                     double utilizationRate) {}
    record ActivityStats(long published, long total, long capacity, long enrollments, double fillRate) {}
    record VenueRating(Long venueId, String name, String campus, double averageRating, long count) {}
    record ReviewStats(long total, double averageRating, long replied, double replyRate, double positiveRate,
                       List<VenueRating> venueRatings) {}
    record Statistics(LocalDate startDate, LocalDate endDate, List<Daily> daily, List<Campus> campuses,
                      List<StatusItem> statuses, Rates rates, List<NamedCount> categories,
                      List<VenueRank> venueRanking, RepairStats repairs, LoanStats loans,
                      ActivityStats activities, ReviewStats reviews) {}
}
