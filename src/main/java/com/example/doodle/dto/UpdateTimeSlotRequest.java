package com.example.doodle.dto;

import java.time.LocalDateTime;

/**
 * Request DTO for updating an existing time slot.
 * All fields are optional - only provided fields will be updated.
 */
public record UpdateTimeSlotRequest(
        LocalDateTime startTime,
        LocalDateTime endTime,
        Boolean busy
) {}

