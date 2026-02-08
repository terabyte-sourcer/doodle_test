package com.example.doodle.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Token-bucket rate limiter per client IP address.
 * Protects the API from abuse by limiting the number of requests per second.
 *
 * <p>Uses an in-memory ConcurrentHashMap for tracking. In a multi-instance deployment,
 * this should be replaced with a Redis-based distributed rate limiter.</p>
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private final int requestsPerSecond;
    private final int burstCapacity;
    private final Map<String, TokenBucket> buckets = new ConcurrentHashMap<>();

    public RateLimitFilter(
            @Value("${doodle.rate-limit.requests-per-second:10}") int requestsPerSecond,
            @Value("${doodle.rate-limit.burst-capacity:20}") int burstCapacity) {
        this.requestsPerSecond = requestsPerSecond;
        this.burstCapacity = burstCapacity;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String clientIp = getClientIp(request);
        TokenBucket bucket = buckets.computeIfAbsent(clientIp,
                k -> new TokenBucket(burstCapacity, requestsPerSecond));

        if (bucket.tryConsume()) {
            filterChain.doFilter(request, response);
        } else {
            log.warn("Rate limit exceeded for IP: {}", clientIp);
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType("application/json");
            response.getWriter().write(
                    "{\"status\":429,\"message\":\"Rate limit exceeded. Please try again later.\",\"timestamp\":\""
                            + java.time.Instant.now() + "\"}");
        }
    }

    private String getClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    /**
     * Simple token bucket implementation for rate limiting.
     * Tokens are replenished based on elapsed time since the last request.
     */
    static class TokenBucket {
        private final int capacity;
        private final int refillRate; // tokens per second
        private double tokens;
        private final AtomicLong lastRefillNanos = new AtomicLong(System.nanoTime());

        TokenBucket(int capacity, int refillRate) {
            this.capacity = capacity;
            this.refillRate = refillRate;
            this.tokens = capacity;
        }

        synchronized boolean tryConsume() {
            refill();
            if (tokens >= 1) {
                tokens -= 1;
                return true;
            }
            return false;
        }

        private void refill() {
            long now = System.nanoTime();
            long last = lastRefillNanos.get();
            double elapsed = (now - last) / 1_000_000_000.0;
            double newTokens = elapsed * refillRate;
            tokens = Math.min(capacity, tokens + newTokens);
            lastRefillNanos.set(now);
        }
    }
}

