package com.example.doodle.service;

import com.example.doodle.config.MetricsConfig.DoodleMetrics;
import com.example.doodle.domain.Calendar;
import com.example.doodle.domain.TimeSlot;
import com.example.doodle.dto.CreateTimeSlotRequest;
import com.example.doodle.dto.TimeSlotResponse;
import com.example.doodle.dto.UpdateTimeSlotRequest;
import com.example.doodle.exception.ResourceNotFoundException;
import com.example.doodle.exception.SlotOverlapException;
import com.example.doodle.repository.CalendarRepository;
import com.example.doodle.repository.MeetingRepository;
import com.example.doodle.repository.TimeSlotRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Service for managing time slots within user calendars.
 * Handles CRUD operations and enforces domain invariants (no overlaps, valid ranges).
 */
@Service
public class TimeSlotService {

    private static final Logger log = LoggerFactory.getLogger(TimeSlotService.class);

    private final TimeSlotRepository timeSlotRepository;
    private final CalendarRepository calendarRepository;
    private final MeetingRepository meetingRepository;
    private final DoodleMetrics metrics;

    public TimeSlotService(TimeSlotRepository timeSlotRepository,
                           CalendarRepository calendarRepository,
                           MeetingRepository meetingRepository,
                           DoodleMetrics metrics) {
        this.timeSlotRepository = timeSlotRepository;
        this.calendarRepository = calendarRepository;
        this.meetingRepository = meetingRepository;
        this.metrics = metrics;
    }

    /**
     * Creates a new time slot in the user's calendar.
     * Checks for overlaps at the database level for concurrency safety.
     *
     * @param userId  the user who owns the calendar
     * @param request the slot creation request
     * @return the created slot response
     */
    @Transactional
    public TimeSlotResponse createTimeSlot(UUID userId, CreateTimeSlotRequest request) {
        Calendar calendar = findCalendarByUserIdOrThrow(userId);

        // Validate time range
        if (!request.endTime().isAfter(request.startTime())) {
            throw new IllegalArgumentException("End time must be after start time");
        }

        // Check for overlapping slots at DB level (more reliable than in-memory check)
        if (timeSlotRepository.existsOverlappingSlotInCalendar(
                calendar.getId(), request.startTime(), request.endTime())) {
            metrics.slotOverlapRejected();
            throw new SlotOverlapException(
                    "Time slot overlaps with an existing slot in the calendar");
        }

        TimeSlot slot = new TimeSlot(calendar, request.startTime(), request.endTime());
        slot = timeSlotRepository.save(slot);
        metrics.slotCreated();
        log.info("Created time slot {} for user {}", slot.getId(), userId);
        return TimeSlotResponse.from(slot);
    }

    /**
     * Updates an existing time slot.
     * Validates that updates don't cause overlaps and that busy slots with meetings can't be modified.
     *
     * @param userId  the user who owns the slot
     * @param slotId  the slot to update
     * @param request the update request
     * @return the updated slot response
     */
    @Transactional
    public TimeSlotResponse updateTimeSlot(UUID userId, UUID slotId, UpdateTimeSlotRequest request) {
        Calendar calendar = findCalendarByUserIdOrThrow(userId);
        TimeSlot slot = findSlotInCalendarOrThrow(slotId, calendar.getId());

        // Determine new time range
        LocalDateTime newStart = request.startTime() != null ? request.startTime() : slot.getStartTime();
        LocalDateTime newEnd = request.endTime() != null ? request.endTime() : slot.getEndTime();

        if (!newEnd.isAfter(newStart)) {
            throw new IllegalArgumentException("End time must be after start time");
        }

        // If time range changed, check for overlaps
        if (request.startTime() != null || request.endTime() != null) {
            // Prevent time changes on slots that have meetings
            if (meetingRepository.existsByTimeSlotId(slotId)) {
                throw new IllegalStateException(
                        "Cannot modify time range of a slot that has a meeting. Cancel the meeting first.");
            }

            if (timeSlotRepository.existsOverlappingSlot(calendar.getId(), slotId, newStart, newEnd)) {
                throw new SlotOverlapException(
                        "Updated time slot would overlap with an existing slot in the calendar");
            }

            slot.updateTimeRange(newStart, newEnd);
        }

        // Update busy status if provided
        if (request.busy() != null) {
            if (request.busy() && !slot.isBusy()) {
                slot.markAsBusy();
            } else if (!request.busy() && slot.isBusy()) {
                // Prevent freeing a slot that has a meeting
                if (meetingRepository.existsByTimeSlotId(slotId)) {
                    throw new IllegalStateException(
                            "Cannot mark a slot as free while it has a meeting. Cancel the meeting first.");
                }
                slot.markAsFree();
            }
        }

        slot = timeSlotRepository.save(slot);
        log.info("Updated time slot {} for user {}", slotId, userId);
        return TimeSlotResponse.from(slot);
    }

    /**
     * Deletes a time slot from the user's calendar.
     * If the slot has a meeting, the meeting is also cascaded-deleted.
     *
     * @param userId the user who owns the slot
     * @param slotId the slot to delete
     */
    @Transactional
    public void deleteTimeSlot(UUID userId, UUID slotId) {
        Calendar calendar = findCalendarByUserIdOrThrow(userId);
        TimeSlot slot = findSlotInCalendarOrThrow(slotId, calendar.getId());
        timeSlotRepository.delete(slot);
        metrics.slotDeleted();
        log.info("Deleted time slot {} for user {}", slotId, userId);
    }

    /**
     * Queries time slots for a user within a given time range.
     * Optionally filters by busy/free status.
     *
     * @param userId the user whose slots to query
     * @param from   start of time range (inclusive)
     * @param to     end of time range (inclusive)
     * @param busy   optional filter: true=busy only, false=free only, null=all
     * @return list of matching time slots
     */
    @Transactional(readOnly = true)
    public List<TimeSlotResponse> getTimeSlots(UUID userId, LocalDateTime from, LocalDateTime to, Boolean busy) {
        Calendar calendar = findCalendarByUserIdOrThrow(userId);

        List<TimeSlot> slots;
        if (busy != null) {
            slots = timeSlotRepository.findByCalendarIdAndTimeRangeAndBusy(
                    calendar.getId(), from, to, busy);
        } else {
            slots = timeSlotRepository.findByCalendarIdAndTimeRange(
                    calendar.getId(), from, to);
        }

        return slots.stream()
                .map(TimeSlotResponse::from)
                .toList();
    }

    // === Internal helpers ===

    private Calendar findCalendarByUserIdOrThrow(UUID userId) {
        return calendarRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Calendar for user", userId));
    }

    private TimeSlot findSlotInCalendarOrThrow(UUID slotId, UUID calendarId) {
        return timeSlotRepository.findByIdAndCalendarId(slotId, calendarId)
                .orElseThrow(() -> new ResourceNotFoundException("TimeSlot", slotId));
    }
}

