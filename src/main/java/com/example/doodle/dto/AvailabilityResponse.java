package com.example.doodle.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Response DTO for aggregated availability across multiple users.
 */
public record AvailabilityResponse(
        LocalDateTime from,
        LocalDateTime to,
        List<UserAvailability> users
) {

    /**
     * Availability information for a single user.
     */
    public record UserAvailability(
            UUID userId,
            String userName,
            List<TimeSlotResponse> freeSlots,
            List<TimeSlotResponse> busySlots
    ) {}
}

