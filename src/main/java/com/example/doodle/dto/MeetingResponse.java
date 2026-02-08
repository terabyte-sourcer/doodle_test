package com.example.doodle.dto;

import com.example.doodle.domain.Meeting;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Response DTO representing a meeting with all details.
 */
public record MeetingResponse(
        UUID id,
        String title,
        String description,
        TimeSlotResponse timeSlot,
        UserResponse organizer,
        List<UserResponse> participants,
        Instant createdAt,
        Instant updatedAt
) {
    public static MeetingResponse from(Meeting meeting) {
        return new MeetingResponse(
                meeting.getId(),
                meeting.getTitle(),
                meeting.getDescription(),
                TimeSlotResponse.from(meeting.getTimeSlot()),
                UserResponse.from(meeting.getOrganizer()),
                meeting.getParticipants().stream()
                        .map(UserResponse::from)
                        .toList(),
                meeting.getCreatedAt(),
                meeting.getUpdatedAt()
        );
    }
}

