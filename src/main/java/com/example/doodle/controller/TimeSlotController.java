package com.example.doodle.controller;

import com.example.doodle.dto.CreateTimeSlotRequest;
import com.example.doodle.dto.TimeSlotResponse;
import com.example.doodle.dto.UpdateTimeSlotRequest;
import com.example.doodle.service.TimeSlotService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * REST controller for time slot management within user calendars.
 * Supports CRUD operations and availability querying with pagination.
 */
@RestController
@RequestMapping("/api/v1/users/{userId}/slots")
@Tag(name = "Time Slots", description = "Time slot management in user calendars")
public class TimeSlotController {

    private final TimeSlotService timeSlotService;

    public TimeSlotController(TimeSlotService timeSlotService) {
        this.timeSlotService = timeSlotService;
    }

    @PostMapping
    @Operation(summary = "Create a time slot", description = "Creates a new available time slot in the user's calendar")
    public ResponseEntity<TimeSlotResponse> createTimeSlot(
            @PathVariable UUID userId,
            @Valid @RequestBody CreateTimeSlotRequest request) {
        TimeSlotResponse response = timeSlotService.createTimeSlot(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{slotId}")
    @Operation(summary = "Update a time slot", description = "Updates time range or busy status of a slot")
    public ResponseEntity<TimeSlotResponse> updateTimeSlot(
            @PathVariable UUID userId,
            @PathVariable UUID slotId,
            @RequestBody UpdateTimeSlotRequest request) {
        return ResponseEntity.ok(timeSlotService.updateTimeSlot(userId, slotId, request));
    }

    @DeleteMapping("/{slotId}")
    @Operation(summary = "Delete a time slot", description = "Removes a time slot from the user's calendar")
    public ResponseEntity<Void> deleteTimeSlot(
            @PathVariable UUID userId,
            @PathVariable UUID slotId) {
        timeSlotService.deleteTimeSlot(userId, slotId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    @Operation(summary = "Query time slots (paginated)",
               description = "Lists time slots within a time range, optionally filtered by availability")
    public ResponseEntity<Page<TimeSlotResponse>> getTimeSlots(
            @PathVariable UUID userId,
            @Parameter(description = "Start of time range (ISO 8601)", example = "2026-03-01T09:00:00")
            @RequestParam LocalDateTime from,
            @Parameter(description = "End of time range (ISO 8601)", example = "2026-03-01T18:00:00")
            @RequestParam LocalDateTime to,
            @Parameter(description = "Filter by status: true=busy, false=free, omit=all")
            @RequestParam(required = false) Boolean busy,
            @PageableDefault(size = 50, sort = "startTime") Pageable pageable) {
        return ResponseEntity.ok(timeSlotService.getTimeSlots(userId, from, to, busy, pageable));
    }
}
