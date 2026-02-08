package com.example.doodle.config;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Configuration;

/**
 * Cache configuration enabling Spring's caching abstraction.
 * Uses Redis as the cache provider (configured via application.yaml).
 * Cache TTL is set to 30 seconds for availability queries.
 */
@Configuration
@EnableCaching
public class CacheConfig {
    // Redis cache configuration is handled via application.yaml:
    //   spring.cache.type: redis
    //   spring.cache.redis.time-to-live: 30s
    //
    // Cache names used:
    //   - "availability" → aggregated availability queries
}

