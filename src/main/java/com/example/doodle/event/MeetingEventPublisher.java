package com.example.doodle.event;

import com.example.doodle.config.RabbitMQConfig;
import com.example.doodle.domain.Meeting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Publishes meeting lifecycle events to RabbitMQ for asynchronous notification processing.
 */
@Component
public class MeetingEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(MeetingEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;

    public MeetingEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publishMeetingCreated(Meeting meeting) {
        MeetingEvent event = toEvent(meeting, MeetingEvent.EventType.CREATED);
        try {
            rabbitTemplate.convertAndSend(
                    RabbitMQConfig.MEETING_EXCHANGE,
                    RabbitMQConfig.MEETING_CREATED_ROUTING_KEY,
                    event);
            log.info("Published MEETING_CREATED event for meeting {}", meeting.getId());
        } catch (Exception e) {
            // Non-critical: log and continue (notification failure should not break booking)
            log.warn("Failed to publish MEETING_CREATED event for meeting {}: {}",
                    meeting.getId(), e.getMessage());
        }
    }

    public void publishMeetingCancelled(Meeting meeting) {
        MeetingEvent event = toEvent(meeting, MeetingEvent.EventType.CANCELLED);
        try {
            rabbitTemplate.convertAndSend(
                    RabbitMQConfig.MEETING_EXCHANGE,
                    RabbitMQConfig.MEETING_CANCELLED_ROUTING_KEY,
                    event);
            log.info("Published MEETING_CANCELLED event for meeting {}", meeting.getId());
        } catch (Exception e) {
            log.warn("Failed to publish MEETING_CANCELLED event for meeting {}: {}",
                    meeting.getId(), e.getMessage());
        }
    }

    private MeetingEvent toEvent(Meeting meeting, MeetingEvent.EventType eventType) {
        List<MeetingEvent.ParticipantInfo> participants = meeting.getParticipants().stream()
                .map(p -> new MeetingEvent.ParticipantInfo(p.getId(), p.getName(), p.getEmail()))
                .toList();

        return new MeetingEvent(
                meeting.getId(),
                meeting.getTitle(),
                meeting.getDescription(),
                meeting.getOrganizer().getId(),
                meeting.getOrganizer().getName(),
                participants,
                meeting.getTimeSlot().getStartTime(),
                meeting.getTimeSlot().getEndTime(),
                eventType
        );
    }
}

