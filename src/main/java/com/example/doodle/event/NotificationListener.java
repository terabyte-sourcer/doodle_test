package com.example.doodle.event;

import com.example.doodle.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * RabbitMQ listener that processes meeting events and sends notifications.
 * In a production system, this would integrate with an email service,
 * push notification system, or SMS gateway.
 */
@Component
public class NotificationListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationListener.class);

    @RabbitListener(queues = RabbitMQConfig.MEETING_CREATED_QUEUE)
    public void handleMeetingCreated(MeetingEvent event) {
        log.info("📧 Sending meeting invitation notifications for: {}", event.title());
        event.participants().forEach(participant ->
                log.info("  → Notifying {} ({}) about new meeting '{}' from {} to {}",
                        participant.name(), participant.email(), event.title(),
                        event.startTime(), event.endTime())
        );
        log.info("  → Organizer: {} | Meeting ID: {}", event.organizerName(), event.meetingId());
    }

    @RabbitListener(queues = RabbitMQConfig.MEETING_CANCELLED_QUEUE)
    public void handleMeetingCancelled(MeetingEvent event) {
        log.info("📧 Sending meeting cancellation notifications for: {}", event.title());
        event.participants().forEach(participant ->
                log.info("  → Notifying {} ({}) that meeting '{}' has been cancelled",
                        participant.name(), participant.email(), event.title())
        );
        log.info("  → Cancelled by organizer: {} | Meeting ID: {}", event.organizerName(), event.meetingId());
    }
}

