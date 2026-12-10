package edu.campus.venue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import org.springframework.stereotype.Component;

/**
 * 接口访问指标。保留最近 24 个整点小时的聚合数据，用于「系统监控」统计。
 * 只做内存计数，不落库：监控数据本身不需要持久化，重启后重新累计即可。
 */
@Component
class RequestMetrics {
    /** 环形缓冲区长度：24 个整点小时。 */
    private static final int BUCKETS = 24;
    /** 慢请求阈值：500 毫秒。 */
    private static final long SLOW_NANOS = 500_000_000L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final AtomicLongArray bucketHour = new AtomicLongArray(BUCKETS);
    private final AtomicLongArray requests = new AtomicLongArray(BUCKETS);
    private final AtomicLongArray errors = new AtomicLongArray(BUCKETS);
    private final AtomicLongArray slow = new AtomicLongArray(BUCKETS);
    private final AtomicLongArray nanos = new AtomicLongArray(BUCKETS);
    private final AtomicLong totalRequests = new AtomicLong();
    private final AtomicLong totalErrors = new AtomicLong();
    private final AtomicLong totalSlow = new AtomicLong();
    private final AtomicLong totalNanos = new AtomicLong();
    private final long startedAtMillis;
    private final Clock clock;

    RequestMetrics(Clock clock) {
        this.clock = clock;
        this.startedAtMillis = clock.millis();
    }

    void record(long durationNanos, int status) {
        long hour = epochHour();
        int index = indexOf(hour);
        if (bucketHour.get(index) != hour) resetBucket(index, hour);
        requests.incrementAndGet(index);
        nanos.addAndGet(index, durationNanos);
        if (status >= 500) errors.incrementAndGet(index);
        if (durationNanos >= SLOW_NANOS) slow.incrementAndGet(index);

        totalRequests.incrementAndGet();
        totalNanos.addAndGet(durationNanos);
        if (status >= 500) totalErrors.incrementAndGet();
        if (durationNanos >= SLOW_NANOS) totalSlow.incrementAndGet();
    }

    /** 最近 24 小时的逐小时流量，外加启动以来的累计值。 */
    Map<String, Object> traffic(int onlineUsers, int activeSessions) {
        long current = epochHour();
        List<Map<String, Object>> hourly = new ArrayList<>(BUCKETS);
        for (int offset = BUCKETS - 1; offset >= 0; offset--) {
            long hour = current - offset;
            int index = indexOf(hour);
            boolean fresh = bucketHour.get(index) == hour;
            long count = fresh ? requests.get(index) : 0;
            long errorCount = fresh ? errors.get(index) : 0;
            long slowCount = fresh ? slow.get(index) : 0;
            long elapsed = fresh ? nanos.get(index) : 0;
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("hour", hour);
            entry.put("label", Instant.ofEpochSecond(hour * 3600).atZone(ZONE).getHour() + ":00");
            entry.put("requests", count);
            entry.put("errors", errorCount);
            entry.put("slow", slowCount);
            entry.put("avgMs", averageMs(elapsed, count));
            hourly.add(entry);
        }

        long requests24h = hourly.stream().mapToLong(entry -> (long) entry.get("requests")).sum();
        long errors24h = hourly.stream().mapToLong(entry -> (long) entry.get("errors")).sum();
        long slow24h = hourly.stream().mapToLong(entry -> (long) entry.get("slow")).sum();
        long nanos24h = 0;
        for (int offset = 0; offset < BUCKETS; offset++) {
            int index = indexOf(current - offset);
            if (bucketHour.get(index) == current - offset) nanos24h += nanos.get(index);
        }

        Map<String, Object> traffic = new LinkedHashMap<>();
        traffic.put("onlineUsers", onlineUsers);
        traffic.put("activeSessions", activeSessions);
        traffic.put("requests24h", requests24h);
        traffic.put("errors24h", errors24h);
        traffic.put("slow24h", slow24h);
        traffic.put("avgMs24h", averageMs(nanos24h, requests24h));
        traffic.put("errorRate24h", rate(errors24h, requests24h));
        traffic.put("totalRequests", totalRequests.get());
        traffic.put("totalErrors", totalErrors.get());
        traffic.put("totalSlow", totalSlow.get());
        traffic.put("avgMsTotal", averageMs(totalNanos.get(), totalRequests.get()));
        traffic.put("errorRateTotal", rate(totalErrors.get(), totalRequests.get()));
        traffic.put("hourly", hourly);
        return traffic;
    }

    long uptimeSeconds() {
        return Math.max(0, (clock.millis() - startedAtMillis) / 1000);
    }

    long startedAtMillis() {
        return startedAtMillis;
    }

    private void resetBucket(int index, long hour) {
        synchronized (this) {
            if (bucketHour.get(index) == hour) return;
            requests.set(index, 0);
            errors.set(index, 0);
            slow.set(index, 0);
            nanos.set(index, 0);
            // 先清零再写入新小时，避免并发线程看到新小时后被后续清零覆盖计数。
            bucketHour.set(index, hour);
        }
    }

    private long epochHour() {
        return clock.millis() / 3_600_000L;
    }

    private static int indexOf(long hour) {
        return (int) Math.floorMod(hour, BUCKETS);
    }

    private static double averageMs(long nanos, long count) {
        return count == 0 ? 0 : Math.round(nanos / 1_000_000.0 / count * 10) / 10.0;
    }

    private static double rate(long part, long total) {
        return total == 0 ? 0 : Math.round(part * 1000.0 / total) / 10.0;
    }
}
