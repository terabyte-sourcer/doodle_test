package com.example.doodle.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * TimeSlot entity - represents an available or busy time block in a calendar.
 * Uses optimistic locking (@Version) to prevent concurrent booking conflicts.
 */
@Entity
@Table(name = "time_slots")
public class TimeSlot {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "calendar_id", nullable = false)
    private Calendar calendar;

    @Column(name = "start_time", nullable = false)
    private LocalDateTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalDateTime endTime;

    @Column(name = "is_busy", nullable = false)
    private boolean busy;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TimeSlot() {
        // JPA requires no-arg constructor
    }

    public TimeSlot(Calendar calendar, LocalDateTime startTime, LocalDateTime endTime) {
        if (!endTime.isAfter(startTime)) {
            throw new IllegalArgumentException("End time must be after start time");
        }
        this.id = UUID.randomUUID();
        this.calendar = calendar;
        this.startTime = startTime;
        this.endTime = endTime;
        this.busy = false;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    // === Getters ===

    public UUID getId() {
        return id;
    }

    public Calendar getCalendar() {
        return calendar;
    }

    public LocalDateTime getStartTime() {
        return startTime;
    }

    public LocalDateTime getEndTime() {
        return endTime;
    }

    public boolean isBusy() {
        return busy;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    // === Domain operations ===

    /**
     * Marks the slot as busy (e.g., when a meeting is booked).
     *
     * @throws IllegalStateException if the slot is already busy
     */
    public void markAsBusy() {
        if (this.busy) {
            throw new IllegalStateException("Time slot is already busy");
        }
        this.busy = true;
        this.updatedAt = Instant.now();
    }

    /**
     * Marks the slot as free (e.g., when a meeting is cancelled).
     */
    public void markAsFree() {
        this.busy = false;
        this.updatedAt = Instant.now();
    }

    /**
     * Updates the time range of the slot.
     * Validates that end is after start.
     */
    public void updateTimeRange(LocalDateTime startTime, LocalDateTime endTime) {
        if (!endTime.isAfter(startTime)) {
            throw new IllegalArgumentException("End time must be after start time");
        }
        this.startTime = startTime;
        this.endTime = endTime;
        this.updatedAt = Instant.now();
    }

    /**
     * Checks if this slot is free and available for booking.
     */
    public boolean isFree() {
        return !busy;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof TimeSlot other)) return false;
        return id != null && id.equals(other.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

    @Override
    public String toString() {
        return "TimeSlot{id=" + id + ", start=" + startTime + ", end=" + endTime + ", busy=" + busy + "}";
    }
}

