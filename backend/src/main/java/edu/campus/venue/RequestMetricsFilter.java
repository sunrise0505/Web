package edu.campus.venue;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** 采集业务接口的响应耗时与状态码，供系统监控统计使用。静态资源不计入。 */
@Component
class RequestMetricsFilter extends OncePerRequestFilter {
    private final RequestMetrics metrics;

    RequestMetricsFilter(RequestMetrics metrics) {
        this.metrics = metrics;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        boolean tracked = path.startsWith("/api/") || path.startsWith("/auth/");
        long started = tracked ? System.nanoTime() : 0L;
        try {
            chain.doFilter(request, response);
        } finally {
            if (tracked) metrics.record(System.nanoTime() - started, response.getStatus());
        }
    }
}
