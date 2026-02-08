package com.example.doodle.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Calendar entity - a personal calendar associated with a User.
 * Contains and manages time slots. Calendar acts as an aggregate boundary
 * for TimeSlot operations, encapsulating domain invariants like overlap detection.
 */
@Entity
@Table(name = "calendars")
public class Calendar {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @OneToMany(mappedBy = "calendar", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("startTime ASC")
    private List<TimeSlot> timeSlots = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Calendar() {
        // JPA requires no-arg constructor
    }

    public Calendar(User user) {
        this.id = UUID.randomUUID();
        this.user = user;
        this.createdAt = Instant.now();
    }

    // === Getters ===

    public UUID getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public List<TimeSlot> getTimeSlots() {
        return Collections.unmodifiableList(timeSlots);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    // === Domain operations ===

    /**
     * Adds a new time slot to the calendar.
     * Validates that the new slot does not overlap with existing slots.
     *
     * @param startTime start time of the slot
     * @param endTime   end time of the slot
     * @return the newly created TimeSlot
     * @throws IllegalArgumentException if the slot overlaps with existing slots
     */
    public TimeSlot addTimeSlot(LocalDateTime startTime, LocalDateTime endTime) {
        validateNoOverlap(startTime, endTime, null);
        TimeSlot slot = new TimeSlot(this, startTime, endTime);
        timeSlots.add(slot);
        return slot;
    }

    /**
     * Removes a time slot from the calendar.
     *
     * @param slot the slot to remove
     */
    public void removeTimeSlot(TimeSlot slot) {
        timeSlots.remove(slot);
    }

    /**
     * Validates that a proposed time range does not overlap with existing slots.
     *
     * @param startTime start of proposed range
     * @param endTime   end of proposed range
     * @param excludeSlotId slot ID to exclude from overlap check (for updates)
     * @throws IllegalArgumentException if overlap is detected
     */
    public void validateNoOverlap(LocalDateTime startTime, LocalDateTime endTime, UUID excludeSlotId) {
        boolean hasOverlap = timeSlots.stream()
                .filter(existing -> excludeSlotId == null || !existing.getId().equals(excludeSlotId))
                .anyMatch(existing -> startTime.isBefore(existing.getEndTime()) && endTime.isAfter(existing.getStartTime()));

        if (hasOverlap) {
            throw new IllegalArgumentException(
                    "Time slot overlaps with an existing slot in the calendar");
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Calendar other)) return false;
        return id != null && id.equals(other.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}

