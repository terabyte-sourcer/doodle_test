package com.example.doodle.dto;

import com.example.doodle.domain.User;

import java.time.Instant;
import java.util.UUID;

/**
 * Response DTO representing a user.
 */
public record UserResponse(
        UUID id,
        String name,
        String email,
        UUID calendarId,
        Instant createdAt
) {
    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getCalendar() != null ? user.getCalendar().getId() : null,
                user.getCreatedAt()
        );
    }
}

