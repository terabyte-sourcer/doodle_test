package com.example.doodle.service;

import com.example.doodle.config.MetricsConfig.DoodleMetrics;
import com.example.doodle.domain.Meeting;
import com.example.doodle.domain.TimeSlot;
import com.example.doodle.domain.User;
import com.example.doodle.dto.AvailabilityResponse;
import com.example.doodle.dto.CreateMeetingRequest;
import com.example.doodle.dto.MeetingResponse;
import com.example.doodle.dto.TimeSlotResponse;
import com.example.doodle.event.MeetingEventPublisher;
import com.example.doodle.exception.ResourceNotFoundException;
import com.example.doodle.exception.SlotNotAvailableException;
import com.example.doodle.repository.CalendarRepository;
import com.example.doodle.repository.MeetingRepository;
import com.example.doodle.repository.TimeSlotRepository;
import com.example.doodle.repository.UserRepository;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Service for managing meetings and querying availability.
 * Handles booking logic, ensures slot availability, and manages optimistic locking.
 */
@Service
public class MeetingService {

    private static final Logger log = LoggerFactory.getLogger(MeetingService.class);

    private final MeetingRepository meetingRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final UserRepository userRepository;
    private final CalendarRepository calendarRepository;
    private final DoodleMetrics metrics;
    private final MeetingEventPublisher eventPublisher;

    public MeetingService(MeetingRepository meetingRepository,
                          TimeSlotRepository timeSlotRepository,
                          UserRepository userRepository,
                          CalendarRepository calendarRepository,
                          DoodleMetrics metrics,
                          MeetingEventPublisher eventPublisher) {
        this.meetingRepository = meetingRepository;
        this.timeSlotRepository = timeSlotRepository;
        this.userRepository = userRepository;
        this.calendarRepository = calendarRepository;
        this.metrics = metrics;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Creates a meeting from a free time slot.
     * Uses optimistic locking via @Version on TimeSlot to prevent double-booking.
     * Publishes event to RabbitMQ for participant notifications.
     */
    @Transactional
    @CacheEvict(value = "availability", allEntries = true)
    public MeetingResponse createMeeting(CreateMeetingRequest request) {
        // Find and validate the time slot
        TimeSlot slot = timeSlotRepository.findById(request.slotId())
                .orElseThrow(() -> new ResourceNotFoundException("TimeSlot", request.slotId()));

        if (slot.isBusy()) {
            metrics.bookingConflict();
            throw new SlotNotAvailableException(request.slotId());
        }

        // Find the organizer
        User organizer = userRepository.findById(request.organizerId())
                .orElseThrow(() -> new ResourceNotFoundException("User (organizer)", request.organizerId()));

        // Find all participants
        Set<UUID> allParticipantIds = new HashSet<>(request.participantIds());
        List<User> foundUsers = userRepository.findAllByIdIn(allParticipantIds);
        if (foundUsers.size() != allParticipantIds.size()) {
            Set<UUID> foundIds = foundUsers.stream().map(User::getId).collect(Collectors.toSet());
            Set<UUID> missingIds = new HashSet<>(allParticipantIds);
            missingIds.removeAll(foundIds);
            throw new ResourceNotFoundException("Users (participants)", missingIds);
        }

        Set<User> participants = new HashSet<>(foundUsers);

        // Create meeting - this will mark the slot as busy via domain logic
        Meeting meeting = new Meeting(
                request.title(),
                request.description(),
                slot,
                organizer,
                participants
        );

        // Save the slot (with optimistic lock version bump) and meeting
        timeSlotRepository.save(slot);
        meeting = meetingRepository.save(meeting);

        metrics.meetingBooked();
        log.info("Created meeting {} on slot {} by organizer {}", meeting.getId(), slot.getId(), organizer.getId());

        // Publish event for asynchronous notification
        eventPublisher.publishMeetingCreated(meeting);

        return MeetingResponse.from(meeting);
    }

    /**
     * Retrieves a meeting by ID with all details.
     */
    @Transactional(readOnly = true)
    public MeetingResponse getMeeting(UUID meetingId) {
        Meeting meeting = meetingRepository.findByIdWithDetails(meetingId)
                .orElseThrow(() -> new ResourceNotFoundException("Meeting", meetingId));
        return MeetingResponse.from(meeting);
    }

    /**
     * Retrieves all meetings for a user (as organizer or participant) in a time range with pagination.
     */
    @Transactional(readOnly = true)
    public Page<MeetingResponse> getUserMeetings(UUID userId, LocalDateTime from, LocalDateTime to, Pageable pageable) {
        if (!userRepository.existsById(userId)) {
            throw new ResourceNotFoundException("User", userId);
        }

        return meetingRepository.findByUserIdAndTimeRange(userId, from, to, pageable)
                .map(MeetingResponse::from);
    }

    /**
     * Cancels a meeting and marks the associated time slot as free.
     * Publishes event to RabbitMQ for participant notifications.
     */
    @Transactional
    @CacheEvict(value = "availability", allEntries = true)
    public void cancelMeeting(UUID meetingId) {
        Meeting meeting = meetingRepository.findByIdWithDetails(meetingId)
                .orElseThrow(() -> new ResourceNotFoundException("Meeting", meetingId));

        // Free the time slot
        TimeSlot slot = meeting.getTimeSlot();
        slot.markAsFree();
        timeSlotRepository.save(slot);

        // Publish event before deleting (need meeting data)
        eventPublisher.publishMeetingCancelled(meeting);

        meetingRepository.delete(meeting);
        metrics.meetingCancelled();
        log.info("Cancelled meeting {} and freed slot {}", meetingId, slot.getId());
    }

    /**
     * Provides aggregated availability for multiple users within a time frame.
     * Results are cached in Redis for 30 seconds to reduce DB load on high-traffic queries.
     */
    @Transactional(readOnly = true)
    @Cacheable(value = "availability", key = "#userIds.hashCode() + '-' + #from + '-' + #to")
    public AvailabilityResponse getAggregatedAvailability(Set<UUID> userIds, LocalDateTime from, LocalDateTime to) {
        Timer.Sample timerSample = metrics.startAvailabilityQuery();
        try {
            // Find all users
            List<User> users = userRepository.findAllByIdIn(userIds);
            if (users.isEmpty()) {
                return new AvailabilityResponse(from, to, List.of());
            }

            // Collect calendar IDs
            Set<UUID> calendarIds = new HashSet<>();
            for (User user : users) {
                if (user.getCalendar() != null) {
                    calendarIds.add(user.getCalendar().getId());
                }
            }

            // Fetch all slots in the time range for these calendars in a single query
            List<TimeSlot> allSlots = timeSlotRepository.findByCalendarIdsAndTimeRange(calendarIds, from, to);

            // Group by calendar (user)
            Map<UUID, List<TimeSlot>> slotsByCalendar = allSlots.stream()
                    .collect(Collectors.groupingBy(slot -> slot.getCalendar().getId()));

            // Build response
            List<AvailabilityResponse.UserAvailability> userAvailabilities = users.stream()
                    .map(user -> {
                        UUID calendarId = user.getCalendar() != null ? user.getCalendar().getId() : null;
                        List<TimeSlot> userSlots = calendarId != null
                                ? slotsByCalendar.getOrDefault(calendarId, List.of())
                                : List.of();

                        List<TimeSlotResponse> freeSlots = userSlots.stream()
                                .filter(TimeSlot::isFree)
                                .map(TimeSlotResponse::from)
                                .toList();

                        List<TimeSlotResponse> busySlots = userSlots.stream()
                                .filter(TimeSlot::isBusy)
                                .map(TimeSlotResponse::from)
                                .toList();

                        return new AvailabilityResponse.UserAvailability(
                                user.getId(),
                                user.getName(),
                                freeSlots,
                                busySlots
                        );
                    })
                    .toList();

            return new AvailabilityResponse(from, to, userAvailabilities);
        } finally {
            metrics.stopAvailabilityQuery(timerSample);
        }
    }
}
