package com.example.doodle.event;

import com.example.doodle.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * RabbitMQ listener that processes meeting events and sends notifications.
 * Stores recent events in memory so the frontend can display them.
 * In a production system, this would integrate with an email service,
 * push notification system, or SMS gateway.
 */
@Component
public class NotificationListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationListener.class);
    private static final int MAX_NOTIFICATIONS = 50;

    private final ConcurrentLinkedDeque<NotificationEntry> recentNotifications = new ConcurrentLinkedDeque<>();

    @RabbitListener(queues = RabbitMQConfig.MEETING_CREATED_QUEUE)
    public void handleMeetingCreated(MeetingEvent event) {
        log.info("📧 Sending meeting invitation notifications for: {}", event.title());
        event.participants().forEach(participant ->
                log.info("  → Notifying {} ({}) about new meeting '{}' from {} to {}",
                        participant.name(), participant.email(), event.title(),
                        event.startTime(), event.endTime())
        );
        log.info("  → Organizer: {} | Meeting ID: {}", event.organizerName(), event.meetingId());

        storeNotification(event, "MEETING_CREATED",
                "Meeting '" + event.title() + "' created by " + event.organizerName());
    }

    @RabbitListener(queues = RabbitMQConfig.MEETING_CANCELLED_QUEUE)
    public void handleMeetingCancelled(MeetingEvent event) {
        log.info("📧 Sending meeting cancellation notifications for: {}", event.title());
        event.participants().forEach(participant ->
                log.info("  → Notifying {} ({}) that meeting '{}' has been cancelled",
                        participant.name(), participant.email(), event.title())
        );
        log.info("  → Cancelled by organizer: {} | Meeting ID: {}", event.organizerName(), event.meetingId());

        storeNotification(event, "MEETING_CANCELLED",
                "Meeting '" + event.title() + "' cancelled by " + event.organizerName());
    }

    /**
     * Returns the list of recent notification events (newest first).
     * Used by the NotificationController to display in the frontend.
     */
    public List<NotificationEntry> getRecentNotifications() {
        return List.copyOf(recentNotifications);
    }

    private void storeNotification(MeetingEvent event, String type, String message) {
        List<String> participantNames = event.participants().stream()
                .map(MeetingEvent.ParticipantInfo::name)
                .toList();

        recentNotifications.addFirst(new NotificationEntry(
                Instant.now(),
                type,
                event.meetingId(),
                event.title(),
                event.organizerName(),
                participantNames,
                event.startTime(),
                event.endTime(),
                message
        ));

        // Keep bounded size
        while (recentNotifications.size() > MAX_NOTIFICATIONS) {
            recentNotifications.removeLast();
        }
    }

    /**
     * Immutable notification entry for display in the frontend.
     */
    public record NotificationEntry(
            Instant timestamp,
            String eventType,
            UUID meetingId,
            String meetingTitle,
            String organizerName,
            List<String> participantNames,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String message
    ) {}
}

