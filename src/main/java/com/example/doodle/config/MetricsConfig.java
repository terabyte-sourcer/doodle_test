package com.example.doodle.config;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Custom Micrometer metrics configuration for observability.
 * Tracks business-level metrics: slot creation, meeting bookings, cancellations, and conflicts.
 */
@Configuration
public class MetricsConfig {

    @Bean
    public DoodleMetrics doodleMetrics(MeterRegistry registry) {
        return new DoodleMetrics(registry);
    }

    /**
     * Centralized metrics holder for the Doodle application.
     * Provides counters and timers for key business operations.
     */
    public static class DoodleMetrics {

        private final MeterRegistry registry;

        public DoodleMetrics(MeterRegistry registry) {
            this.registry = registry;
        }

        /** Increment counter when a time slot is created */
        public void slotCreated() {
            registry.counter("doodle.slots.created").increment();
        }

        /** Increment counter when a time slot is deleted */
        public void slotDeleted() {
            registry.counter("doodle.slots.deleted").increment();
        }

        /** Increment counter when a meeting is successfully booked */
        public void meetingBooked() {
            registry.counter("doodle.meetings.booked").increment();
        }

        /** Increment counter when a meeting is cancelled */
        public void meetingCancelled() {
            registry.counter("doodle.meetings.cancelled").increment();
        }

        /** Increment counter when a booking conflict occurs (double-booking attempt) */
        public void bookingConflict() {
            registry.counter("doodle.meetings.conflicts").increment();
        }

        /** Increment counter when a slot overlap is detected */
        public void slotOverlapRejected() {
            registry.counter("doodle.slots.overlap_rejected").increment();
        }

        /** Returns a timer for measuring availability query duration */
        public Timer.Sample startAvailabilityQuery() {
            return Timer.start(registry);
        }

        /** Stops the timer and records the duration */
        public void stopAvailabilityQuery(Timer.Sample sample) {
            sample.stop(registry.timer("doodle.availability.query.duration"));
        }
    }
}

