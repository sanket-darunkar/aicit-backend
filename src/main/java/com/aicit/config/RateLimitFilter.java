package com.aicit.config;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.Refill;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rate limiting for abuse-prone endpoints.
 *
 * <p>Two buckets:
 * <ul>
 *   <li><b>Login</b> ({@code /api/auth/admin/login}, {@code /api/auth/institute/login}):
 *       {@code app.rate-limit.login.capacity} attempts per IP per
 *       {@code app.rate-limit.login.refill-minutes} minutes (default 30 / 5 min).
 *       Keyed on IP + User-Agent hash so distinct devices behind a shared proxy
 *       (Render) get distinct buckets.</li>
 *   <li><b>Public abuse-prone</b> ({@code /api/public/forgot-password},
 *       {@code /api/public/contact}): tighter {@code app.rate-limit.public.capacity}
 *       per {@code app.rate-limit.public.refill-minutes} minutes (default 5 / 10 min),
 *       keyed on IP only. These endpoints are unauthenticated and each call sends
 *       an email and/or writes to the database — without a limit they can be used
 *       for email bombing.</li>
 * </ul>
 *
 * Exceeding a limit returns HTTP 429. Test profile raises capacities to effectively
 * disable the limiter.
 */
@Configuration
@Slf4j
public class RateLimitFilter {

    @Value("${app.rate-limit.login.capacity:30}")
    private int loginCapacity;

    @Value("${app.rate-limit.login.refill-minutes:5}")
    private int loginRefillMinutes;

    @Value("${app.rate-limit.public.capacity:5}")
    private int publicCapacity;

    @Value("${app.rate-limit.public.refill-minutes:10}")
    private int publicRefillMinutes;

    // Safety cap so the in-memory maps can't grow unbounded under IP/header rotation.
    private static final int MAX_BUCKETS = 50_000;

    private final Map<String, Bucket> loginBuckets  = new ConcurrentHashMap<>();
    private final Map<String, Bucket> publicBuckets = new ConcurrentHashMap<>();

    private Bucket createLoginBucket() {
        Bandwidth limit = Bandwidth.classic(loginCapacity,
                Refill.intervally(loginCapacity, Duration.ofMinutes(loginRefillMinutes)));
        return Bucket.builder().addLimit(limit).build();
    }

    private Bucket createPublicBucket() {
        Bandwidth limit = Bandwidth.classic(publicCapacity,
                Refill.intervally(publicCapacity, Duration.ofMinutes(publicRefillMinutes)));
        return Bucket.builder().addLimit(limit).build();
    }

    private Bucket getBucket(Map<String, Bucket> map, String key, java.util.function.Supplier<Bucket> maker) {
        // Defensive eviction: if the map grows too large, clear it rather than leak memory.
        if (map.size() > MAX_BUCKETS) {
            map.clear();
        }
        return map.computeIfAbsent(key, k -> maker.get());
    }

    private boolean isLoginPath(String path) {
        return path.contains("/api/auth/admin/login") || path.contains("/api/auth/institute/login");
    }

    private boolean isRateLimitedPublicPath(String path) {
        return path.equals("/api/public/forgot-password") || path.equals("/api/public/contact");
    }

    /**
     * Client IP from the standard proxy headers (Render sets X-Forwarded-For).
     * First hop = the real client.
     */
    private static String clientIp(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }

    @Bean
    public FilterRegistrationBean<Filter> abuseRateLimitFilter() {
        Filter filter = new Filter() {
            @Override
            public void doFilter(ServletRequest request, ServletResponse response,
                                  FilterChain chain) throws IOException, ServletException {
                HttpServletRequest  req = (HttpServletRequest) request;
                HttpServletResponse res = (HttpServletResponse) response;

                if (!"POST".equalsIgnoreCase(req.getMethod())) {
                    chain.doFilter(request, response);
                    return;
                }

                String path = req.getRequestURI();
                Bucket bucket = null;

                if (isLoginPath(path)) {
                    // Combine IP with the User-Agent hash: distinct devices behind a
                    // shared proxy get distinct buckets while a single abusive client
                    // is still throttled.
                    String ua = req.getHeader("User-Agent");
                    String uaPart = (ua == null || ua.isBlank())
                            ? "na" : Integer.toHexString(ua.hashCode());
                    bucket = getBucket(loginBuckets, clientIp(req) + "|" + uaPart,
                            RateLimitFilter.this::createLoginBucket);
                } else if (isRateLimitedPublicPath(path)) {
                    // Public endpoints: IP-only key, tighter limit. These send emails.
                    bucket = getBucket(publicBuckets, clientIp(req),
                            RateLimitFilter.this::createPublicBucket);
                }

                if (bucket != null && !bucket.tryConsume(1)) {
                    log.warn("Rate limit exceeded for IP {} on {}", clientIp(req), path);
                    // Echo CORS headers so the browser surfaces the real 429 instead of
                    // reporting a misleading CORS/403 failure (this filter runs outside
                    // Spring's CORS handling).
                    String origin = req.getHeader("Origin");
                    if (origin != null && !origin.isBlank()) {
                        res.setHeader("Access-Control-Allow-Origin", origin);
                        res.setHeader("Access-Control-Allow-Credentials", "true");
                        res.setHeader("Vary", "Origin");
                    }
                    res.setStatus(429);
                    res.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    res.getWriter().write(
                        "{\"success\":false,\"message\":\"Too many requests. " +
                        "Please wait a few minutes before trying again.\",\"error\":\"RATE_LIMIT_EXCEEDED\"}");
                    return;
                }

                chain.doFilter(request, response);
            }
        };

        FilterRegistrationBean<Filter> reg = new FilterRegistrationBean<>();
        reg.setFilter(filter);
        reg.addUrlPatterns("/api/auth/*", "/api/public/*");
        reg.setOrder(2);
        return reg;
    }
}
