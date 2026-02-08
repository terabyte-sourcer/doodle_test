package com.example.doodle.dto;

import java.util.UUID;

/**
 * Response DTO for authentication endpoints, containing the JWT token.
 */
public record AuthResponse(
        UUID userId,
        String email,
        String token,
        String tokenType
) {
    public AuthResponse(UUID userId, String email, String token) {
        this(userId, email, token, "Bearer");
    }
}

