package com.example.doodle.controller;

import com.example.doodle.dto.AvailabilityResponse;
import com.example.doodle.dto.CreateMeetingRequest;
import com.example.doodle.dto.MeetingResponse;
import com.example.doodle.service.MeetingService;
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
import java.util.Set;
import java.util.UUID;

/**
 * REST controller for meeting scheduling and availability queries.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Meetings", description = "Meeting scheduling and availability")
public class MeetingController {

    private final MeetingService meetingService;

    public MeetingController(MeetingService meetingService) {
        this.meetingService = meetingService;
    }

    @PostMapping("/meetings")
    @Operation(summary = "Create a meeting", description = "Books a meeting from a free time slot with participants")
    public ResponseEntity<MeetingResponse> createMeeting(@Valid @RequestBody CreateMeetingRequest request) {
        MeetingResponse response = meetingService.createMeeting(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/meetings/{meetingId}")
    @Operation(summary = "Get meeting details", description = "Retrieves a meeting with all its details")
    public ResponseEntity<MeetingResponse> getMeeting(@PathVariable UUID meetingId) {
        return ResponseEntity.ok(meetingService.getMeeting(meetingId));
    }

    @GetMapping("/users/{userId}/meetings")
    @Operation(summary = "Get user meetings (paginated)",
               description = "Lists all meetings for a user (as organizer or participant) in a time range")
    public ResponseEntity<Page<MeetingResponse>> getUserMeetings(
            @PathVariable UUID userId,
            @Parameter(description = "Start of time range (ISO 8601)", example = "2026-03-01T09:00:00")
            @RequestParam LocalDateTime from,
            @Parameter(description = "End of time range (ISO 8601)", example = "2026-03-01T18:00:00")
            @RequestParam LocalDateTime to,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(meetingService.getUserMeetings(userId, from, to, pageable));
    }

    @DeleteMapping("/meetings/{meetingId}")
    @Operation(summary = "Cancel a meeting", description = "Cancels a meeting and frees the associated time slot")
    public ResponseEntity<Void> cancelMeeting(@PathVariable UUID meetingId) {
        meetingService.cancelMeeting(meetingId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/availability")
    @Operation(summary = "Get aggregated availability (cached)",
               description = "Shows free and busy slots for multiple users within a time frame. Cached in Redis for 30s.")
    public ResponseEntity<AvailabilityResponse> getAvailability(
            @Parameter(description = "Comma-separated user IDs")
            @RequestParam Set<UUID> userIds,
            @Parameter(description = "Start of time range (ISO 8601)", example = "2026-03-01T09:00:00")
            @RequestParam LocalDateTime from,
            @Parameter(description = "End of time range (ISO 8601)", example = "2026-03-01T18:00:00")
            @RequestParam LocalDateTime to) {
        return ResponseEntity.ok(meetingService.getAggregatedAvailability(userIds, from, to));
    }
}
