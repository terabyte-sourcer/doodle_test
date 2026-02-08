package com.example.doodle.dto;

import com.example.doodle.domain.TimeSlot;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Response DTO representing a time slot.
 */
public record TimeSlotResponse(
        UUID id,
        UUID calendarId,
        LocalDateTime startTime,
        LocalDateTime endTime,
        boolean busy,
        Instant createdAt,
        Instant updatedAt
) {
    public static TimeSlotResponse from(TimeSlot slot) {
        return new TimeSlotResponse(
                slot.getId(),
                slot.getCalendar().getId(),
                slot.getStartTime(),
                slot.getEndTime(),
                slot.isBusy(),
                slot.getCreatedAt(),
                slot.getUpdatedAt()
        );
    }
}

