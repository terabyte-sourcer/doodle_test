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
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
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
     * Evicts availability cache since slot availability has changed.
     */
    @Transactional
    @CacheEvict(value = "availability", allEntries = true)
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
     * Evicts availability cache since slot state may have changed.
     */
    @Transactional
    @CacheEvict(value = "availability", allEntries = true)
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
     * Evicts availability cache since slot has been removed.
     */
    @Transactional
    @CacheEvict(value = "availability", allEntries = true)
    public void deleteTimeSlot(UUID userId, UUID slotId) {
        Calendar calendar = findCalendarByUserIdOrThrow(userId);
        TimeSlot slot = findSlotInCalendarOrThrow(slotId, calendar.getId());
        timeSlotRepository.delete(slot);
        metrics.slotDeleted();
        log.info("Deleted time slot {} for user {}", slotId, userId);
    }

    /**
     * Queries time slots for a user within a given time range with pagination.
     */
    @Transactional(readOnly = true)
    public Page<TimeSlotResponse> getTimeSlots(UUID userId, LocalDateTime from, LocalDateTime to,
                                                Boolean busy, Pageable pageable) {
        Calendar calendar = findCalendarByUserIdOrThrow(userId);

        Page<TimeSlot> slots;
        if (busy != null) {
            slots = timeSlotRepository.findByCalendarIdAndTimeRangeAndBusy(
                    calendar.getId(), from, to, busy, pageable);
        } else {
            slots = timeSlotRepository.findByCalendarIdAndTimeRange(
                    calendar.getId(), from, to, pageable);
        }

        return slots.map(TimeSlotResponse::from);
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
