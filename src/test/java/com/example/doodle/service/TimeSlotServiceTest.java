package com.example.doodle.service;

import com.example.doodle.config.MetricsConfig.DoodleMetrics;
import com.example.doodle.domain.Calendar;
import com.example.doodle.domain.TimeSlot;
import com.example.doodle.domain.User;
import com.example.doodle.dto.CreateTimeSlotRequest;
import com.example.doodle.dto.TimeSlotResponse;
import com.example.doodle.dto.UpdateTimeSlotRequest;
import com.example.doodle.exception.ResourceNotFoundException;
import com.example.doodle.exception.SlotOverlapException;
import com.example.doodle.repository.CalendarRepository;
import com.example.doodle.repository.MeetingRepository;
import com.example.doodle.repository.TimeSlotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for TimeSlotService.
 * Tests business logic in isolation using mocks.
 */
@ExtendWith(MockitoExtension.class)
class TimeSlotServiceTest {

    @Mock
    private TimeSlotRepository timeSlotRepository;

    @Mock
    private CalendarRepository calendarRepository;

    @Mock
    private MeetingRepository meetingRepository;

    @Mock
    private DoodleMetrics metrics;

    @InjectMocks
    private TimeSlotService timeSlotService;

    private UUID userId;
    private User user;
    private Calendar calendar;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        user = new User("Test User", "test@example.com");
        calendar = user.getCalendar();
    }

    @Nested
    @DisplayName("Create Time Slot")
    class CreateTimeSlotTests {

        @Test
        @DisplayName("Should create a time slot successfully")
        void shouldCreateTimeSlot() {
            LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(9).withMinute(0);
            LocalDateTime end = start.plusHours(1);
            CreateTimeSlotRequest request = new CreateTimeSlotRequest(start, end);

            when(calendarRepository.findByUserId(userId)).thenReturn(Optional.of(calendar));
            when(timeSlotRepository.existsOverlappingSlotInCalendar(any(), any(), any())).thenReturn(false);
            when(timeSlotRepository.save(any(TimeSlot.class))).thenAnswer(inv -> inv.getArgument(0));

            TimeSlotResponse response = timeSlotService.createTimeSlot(userId, request);

            assertThat(response).isNotNull();
            assertThat(response.startTime()).isEqualTo(start);
            assertThat(response.endTime()).isEqualTo(end);
            assertThat(response.busy()).isFalse();

            verify(timeSlotRepository).save(any(TimeSlot.class));
        }

        @Test
        @DisplayName("Should throw when end time is before start time")
        void shouldThrowWhenEndBeforeStart() {
            LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(10);
            LocalDateTime end = start.minusHours(1);
            CreateTimeSlotRequest request = new CreateTimeSlotRequest(start, end);

            when(calendarRepository.findByUserId(userId)).thenReturn(Optional.of(calendar));

            assertThatThrownBy(() -> timeSlotService.createTimeSlot(userId, request))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("End time must be after start time");
        }

        @Test
        @DisplayName("Should throw on overlapping slots")
        void shouldThrowOnOverlap() {
            LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(9);
            LocalDateTime end = start.plusHours(1);
            CreateTimeSlotRequest request = new CreateTimeSlotRequest(start, end);

            when(calendarRepository.findByUserId(userId)).thenReturn(Optional.of(calendar));
            when(timeSlotRepository.existsOverlappingSlotInCalendar(any(), any(), any())).thenReturn(true);

            assertThatThrownBy(() -> timeSlotService.createTimeSlot(userId, request))
                    .isInstanceOf(SlotOverlapException.class);
        }

        @Test
        @DisplayName("Should throw when user calendar not found")
        void shouldThrowWhenCalendarNotFound() {
            CreateTimeSlotRequest request = new CreateTimeSlotRequest(
                    LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(1).plusHours(1));

            when(calendarRepository.findByUserId(userId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> timeSlotService.createTimeSlot(userId, request))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("Update Time Slot")
    class UpdateTimeSlotTests {

        @Test
        @DisplayName("Should update time slot busy status")
        void shouldUpdateBusyStatus() {
            UUID slotId = UUID.randomUUID();
            TimeSlot slot = new TimeSlot(calendar, LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(1).plusHours(1));
            UpdateTimeSlotRequest request = new UpdateTimeSlotRequest(null, null, true);

            when(calendarRepository.findByUserId(userId)).thenReturn(Optional.of(calendar));
            when(timeSlotRepository.findByIdAndCalendarId(slotId, calendar.getId())).thenReturn(Optional.of(slot));
            when(timeSlotRepository.save(any(TimeSlot.class))).thenAnswer(inv -> inv.getArgument(0));

            TimeSlotResponse response = timeSlotService.updateTimeSlot(userId, slotId, request);

            assertThat(response.busy()).isTrue();
        }

        @Test
        @DisplayName("Should prevent freeing a slot with a meeting")
        void shouldPreventFreeingSlotWithMeeting() {
            UUID slotId = UUID.randomUUID();
            TimeSlot slot = new TimeSlot(calendar, LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(1).plusHours(1));
            slot.markAsBusy();
            UpdateTimeSlotRequest request = new UpdateTimeSlotRequest(null, null, false);

            when(calendarRepository.findByUserId(userId)).thenReturn(Optional.of(calendar));
            when(timeSlotRepository.findByIdAndCalendarId(slotId, calendar.getId())).thenReturn(Optional.of(slot));
            when(meetingRepository.existsByTimeSlotId(slotId)).thenReturn(true);

            assertThatThrownBy(() -> timeSlotService.updateTimeSlot(userId, slotId, request))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Cannot mark a slot as free");
        }
    }

    @Nested
    @DisplayName("Query Time Slots")
    class QueryTimeSlotsTests {

        @Test
        @DisplayName("Should return all slots in time range (paginated)")
        void shouldReturnAllSlots() {
            LocalDateTime from = LocalDateTime.now().plusDays(1);
            LocalDateTime to = from.plusDays(7);
            TimeSlot slot = new TimeSlot(calendar, from.plusHours(1), from.plusHours(2));
            Pageable pageable = PageRequest.of(0, 50);

            when(calendarRepository.findByUserId(userId)).thenReturn(Optional.of(calendar));
            when(timeSlotRepository.findByCalendarIdAndTimeRange(calendar.getId(), from, to, pageable))
                    .thenReturn(new PageImpl<>(List.of(slot)));

            Page<TimeSlotResponse> result = timeSlotService.getTimeSlots(userId, from, to, null, pageable);

            assertThat(result.getContent()).hasSize(1);
            assertThat(result.getTotalElements()).isEqualTo(1);
        }

        @Test
        @DisplayName("Should filter by busy status (paginated)")
        void shouldFilterByBusyStatus() {
            LocalDateTime from = LocalDateTime.now().plusDays(1);
            LocalDateTime to = from.plusDays(7);
            Pageable pageable = PageRequest.of(0, 50);

            when(calendarRepository.findByUserId(userId)).thenReturn(Optional.of(calendar));
            when(timeSlotRepository.findByCalendarIdAndTimeRangeAndBusy(calendar.getId(), from, to, false, pageable))
                    .thenReturn(new PageImpl<>(List.of()));

            Page<TimeSlotResponse> result = timeSlotService.getTimeSlots(userId, from, to, false, pageable);

            assertThat(result.getContent()).isEmpty();
            verify(timeSlotRepository).findByCalendarIdAndTimeRangeAndBusy(calendar.getId(), from, to, false, pageable);
        }
    }

    @Nested
    @DisplayName("Delete Time Slot")
    class DeleteTimeSlotTests {

        @Test
        @DisplayName("Should delete a time slot")
        void shouldDeleteTimeSlot() {
            UUID slotId = UUID.randomUUID();
            TimeSlot slot = new TimeSlot(calendar, LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(1).plusHours(1));

            when(calendarRepository.findByUserId(userId)).thenReturn(Optional.of(calendar));
            when(timeSlotRepository.findByIdAndCalendarId(slotId, calendar.getId())).thenReturn(Optional.of(slot));

            timeSlotService.deleteTimeSlot(userId, slotId);

            verify(timeSlotRepository).delete(slot);
        }
    }
}
