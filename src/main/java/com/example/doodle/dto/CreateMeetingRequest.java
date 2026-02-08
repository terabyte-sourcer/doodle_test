package com.example.doodle.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.UUID;

/**
 * Request DTO for creating a meeting from a free time slot.
 */
public record CreateMeetingRequest(
        @NotNull(message = "Slot ID is required")
        UUID slotId,

        @NotNull(message = "Organizer ID is required")
        UUID organizerId,

        @NotBlank(message = "Title is required")
        @Size(min = 1, max = 255, message = "Title must be between 1 and 255 characters")
        String title,

        String description,

        @NotEmpty(message = "At least one participant is required")
        Set<UUID> participantIds
) {}

