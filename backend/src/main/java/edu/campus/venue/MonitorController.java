package edu.campus.venue;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.core.env.Environment;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import static edu.campus.venue.Booking.Status.APPROVED;
import static edu.campus.venue.Booking.Status.CHECKED_IN;
import static edu.campus.venue.Booking.Status.PENDING;

/**
 * 系统监控数据：进程与数据库运行状态、接口访问量与响应耗时、当日业务健康度。
 * 仅管理员可访问（路径位于 /api/admin/** 下，由 SecurityConfig 统一鉴权）。
 */
@RestController
@RequestMapping("/api/admin/monitor")
class MonitorController {
    private final RequestMetrics metrics;
    private final SessionRegistry sessions;
    private final DataSource dataSource;
    private final Environment env;
    private final Clock clock;
    private final BookingRepository bookings;
    private final SlotOccupancyRepository slots;
    private final CourtRepository courts;
    private final RepairTicketRepository repairs;
    private final EquipmentLoanRepository loans;
    private final PasswordResetRequestRepository resets;
    private final UserRepository users;

    MonitorController(RequestMetrics metrics, SessionRegistry sessions, DataSource dataSource, Environment env, Clock clock,
                      BookingRepository bookings, SlotOccupancyRepository slots, CourtRepository courts,
                      RepairTicketRepository repairs, EquipmentLoanRepository loans,
                      PasswordResetRequestRepository resets, UserRepository users) {
        this.metrics = metrics;
        this.sessions = sessions;
        this.dataSource = dataSource;
        this.env = env;
        this.clock = clock;
        this.bookings = bookings;
        this.slots = slots;
        this.courts = courts;
        this.repairs = repairs;
        this.loans = loans;
        this.resets = resets;
        this.users = users;
    }

    @GetMapping
    @Transactional(readOnly = true)
    Map<String, Object> monitor() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("generatedAt", now.toString());
        result.put("system", system());
        result.put("traffic", traffic());
        result.put("today", today(now, today));
        return result;
    }

    private Map<String, Object> system() {
        MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
        long heapUsed = memory.getHeapMemoryUsage().getUsed();
        long heapMax = memory.getHeapMemoryUsage().getMax();
        long nonHeapUsed = memory.getNonHeapMemoryUsage().getUsed();

        Map<String, Object> system = new LinkedHashMap<>();
        system.put("uptimeSeconds", ManagementFactory.getRuntimeMXBean().getUptime() / 1000);
        system.put("startedAtMillis", metrics.startedAtMillis());
        system.put("javaVersion", System.getProperty("java.version"));
        system.put("threads", ManagementFactory.getThreadMXBean().getThreadCount());
        system.put("heapUsedMb", toMb(heapUsed));
        system.put("heapMaxMb", heapMax > 0 ? toMb(heapMax) : 0);
        system.put("heapPercent", heapMax > 0 ? Math.round(heapUsed * 100.0 / heapMax) : 0);
        system.put("nonHeapUsedMb", toMb(nonHeapUsed));
        String[] active = env.getActiveProfiles();
        system.put("profile", active.length == 0 ? String.join(",", env.getDefaultProfiles()) : String.join(",", active));
        system.putAll(database());
        return system;
    }

    private Map<String, Object> database() {
        Map<String, Object> database = new LinkedHashMap<>();
        long started = System.nanoTime();
        boolean healthy = true;
        String error = null;
        try (Connection connection = dataSource.getConnection()) {
            healthy = connection.isValid(2);
        } catch (SQLException e) {
            healthy = false;
            error = e.getMessage();
        }
        database.put("dbHealthy", healthy);
        database.put("dbPingMs", Math.round((System.nanoTime() - started) / 1_000_000.0 * 10) / 10.0);
        database.put("dbError", error);

        int active = 0, idle = 0, total = 0, waiting = 0;
        if (dataSource instanceof HikariDataSource hikari) {
            HikariPoolMXBean pool = hikari.getHikariPoolMXBean();
            if (pool != null) {
                active = pool.getActiveConnections();
                idle = pool.getIdleConnections();
                total = pool.getTotalConnections();
                waiting = pool.getThreadsAwaitingConnection();
            }
            database.put("poolName", hikari.getPoolName());
            database.put("poolMax", hikari.getMaximumPoolSize());
        }
        database.put("poolActive", active);
        database.put("poolIdle", idle);
        database.put("poolTotal", total);
        database.put("poolWaiting", waiting);
        return database;
    }

    private Map<String, Object> traffic() {
        var principals = sessions.getAllPrincipals();
        int activeSessions = 0;
        for (var principal : principals) activeSessions += sessions.getAllSessions(principal, false).size();
        return metrics.traffic(principals.size(), activeSessions);
    }

    private Map<String, Object> today(LocalDateTime now, LocalDate today) {
        var counts = bookings.todayCounts(today, now.getHour(), PENDING, APPROVED, CHECKED_IN);
        long checkedIn = counts.getTodayCheckedIn();
        long noShow = counts.getTodayNoShow();
        long attended = checkedIn + noShow;

        long openHours = courts.openCourtHours().stream()
                .mapToLong(entry -> entry.getCourts() * Math.max(0, entry.getHours()))
                .sum();
        long occupied = slots.countOccupiedOn(today, now.getHour(), PENDING);

        Map<String, Object> todayStats = new LinkedHashMap<>();
        todayStats.put("bookings", counts.getTodayBookings());
        todayStats.put("checkedIn", checkedIn);
        todayStats.put("noShow", noShow);
        todayStats.put("checkInRate", percent(checkedIn, attended));
        todayStats.put("occupiedSlots", occupied);
        todayStats.put("openSlots", openHours);
        todayStats.put("occupancyRate", percent(occupied, openHours));
        todayStats.put("pendingBookings", counts.getPendingBookings());
        todayStats.put("openRepairs", repairs.countByStatus(RepairTicket.Status.SUBMITTED));
        todayStats.put("processingRepairs", repairs.countByStatus(RepairTicket.Status.PROCESSING));
        todayStats.put("pendingLoans", loans.countByStatus(EquipmentLoan.Status.PENDING));
        todayStats.put("approvedLoans", loans.countByStatus(EquipmentLoan.Status.APPROVED));
        todayStats.put("overdueLoans", loans.countByStatusInAndDueDateBefore(
                java.util.List.of(EquipmentLoan.Status.ISSUED, EquipmentLoan.Status.RETURN_REQUESTED), today));
        todayStats.put("pendingPasswordResets", resets.countByStatus("PENDING"));
        todayStats.put("users", users.count());
        return todayStats;
    }

    private static long toMb(long bytes) {
        return Math.round(bytes / 1024.0 / 1024.0);
    }

    private static double percent(long part, long total) {
        return total == 0 ? 0 : Math.round(part * 1000.0 / total) / 10.0;
    }
}
