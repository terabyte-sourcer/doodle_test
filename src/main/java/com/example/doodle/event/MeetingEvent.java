package com.example.doodle.event;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Event DTO published to RabbitMQ when a meeting is created or cancelled.
 * Participants can be notified asynchronously via this event.
 */
public record MeetingEvent(
        UUID meetingId,
        String title,
        String description,
        UUID organizerId,
        String organizerName,
        List<ParticipantInfo> participants,
        LocalDateTime startTime,
        LocalDateTime endTime,
        EventType eventType
) implements Serializable {

    public enum EventType {
        CREATED,
        CANCELLED
    }

    public record ParticipantInfo(
            UUID userId,
            String name,
            String email
    ) implements Serializable {}
}

