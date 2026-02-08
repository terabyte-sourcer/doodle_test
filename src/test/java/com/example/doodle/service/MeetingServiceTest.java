package com.example.doodle.service;

import com.example.doodle.config.MetricsConfig.DoodleMetrics;
import com.example.doodle.domain.Meeting;
import com.example.doodle.domain.TimeSlot;
import com.example.doodle.domain.User;
import com.example.doodle.dto.CreateMeetingRequest;
import com.example.doodle.dto.MeetingResponse;
import com.example.doodle.event.MeetingEventPublisher;
import com.example.doodle.exception.ResourceNotFoundException;
import com.example.doodle.exception.SlotNotAvailableException;
import com.example.doodle.repository.CalendarRepository;
import com.example.doodle.repository.MeetingRepository;
import com.example.doodle.repository.TimeSlotRepository;
import com.example.doodle.repository.UserRepository;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.lenient;

/**
 * Unit tests for MeetingService.
 * Tests booking logic, double-booking prevention, and availability aggregation.
 */
@ExtendWith(MockitoExtension.class)
class MeetingServiceTest {

    @Mock
    private MeetingRepository meetingRepository;

    @Mock
    private TimeSlotRepository timeSlotRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CalendarRepository calendarRepository;

    @Mock
    private DoodleMetrics metrics;

    @Mock
    private MeetingEventPublisher eventPublisher;

    private MeetingService meetingService;

    private User organizer;
    private User participant;
    private TimeSlot freeSlot;

    @BeforeEach
    void setUp() {
        meetingService = new MeetingService(meetingRepository, timeSlotRepository,
                userRepository, calendarRepository, metrics, eventPublisher);
        organizer = new User("Organizer", "organizer@example.com");
        participant = new User("Participant", "participant@example.com");
        freeSlot = new TimeSlot(
                organizer.getCalendar(),
                LocalDateTime.now().plusDays(1).withHour(10),
                LocalDateTime.now().plusDays(1).withHour(11)
        );
        // Return a real Timer.Sample for availability queries (lenient to avoid strict stubbing errors)
        lenient().when(metrics.startAvailabilityQuery()).thenReturn(Timer.start(new SimpleMeterRegistry()));
    }

    @Nested
    @DisplayName("Create Meeting")
    class CreateMeetingTests {

        @Test
        @DisplayName("Should create a meeting from a free slot")
        void shouldCreateMeeting() {
            CreateMeetingRequest request = new CreateMeetingRequest(
                    freeSlot.getId(),
                    organizer.getId(),
                    "Team Standup",
                    "Daily standup meeting",
                    Set.of(participant.getId())
            );

            when(timeSlotRepository.findById(freeSlot.getId())).thenReturn(Optional.of(freeSlot));
            when(userRepository.findById(organizer.getId())).thenReturn(Optional.of(organizer));
            when(userRepository.findAllByIdIn(Set.of(participant.getId()))).thenReturn(List.of(participant));
            when(timeSlotRepository.save(any(TimeSlot.class))).thenAnswer(inv -> inv.getArgument(0));
            when(meetingRepository.save(any(Meeting.class))).thenAnswer(inv -> inv.getArgument(0));

            MeetingResponse response = meetingService.createMeeting(request);

            assertThat(response).isNotNull();
            assertThat(response.title()).isEqualTo("Team Standup");
            assertThat(response.description()).isEqualTo("Daily standup meeting");
            assertThat(freeSlot.isBusy()).isTrue(); // Slot should be marked as busy

            verify(timeSlotRepository).save(freeSlot);
            verify(meetingRepository).save(any(Meeting.class));
            verify(eventPublisher).publishMeetingCreated(any(Meeting.class));
        }

        @Test
        @DisplayName("Should throw when slot is already busy")
        void shouldThrowWhenSlotIsBusy() {
            freeSlot.markAsBusy();
            CreateMeetingRequest request = new CreateMeetingRequest(
                    freeSlot.getId(), organizer.getId(), "Meeting", null, Set.of(participant.getId()));

            when(timeSlotRepository.findById(freeSlot.getId())).thenReturn(Optional.of(freeSlot));

            assertThatThrownBy(() -> meetingService.createMeeting(request))
                    .isInstanceOf(SlotNotAvailableException.class);

            verify(meetingRepository, never()).save(any());
        }

        @Test
        @DisplayName("Should throw when slot not found")
        void shouldThrowWhenSlotNotFound() {
            UUID fakeSlotId = UUID.randomUUID();
            CreateMeetingRequest request = new CreateMeetingRequest(
                    fakeSlotId, organizer.getId(), "Meeting", null, Set.of(participant.getId()));

            when(timeSlotRepository.findById(fakeSlotId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> meetingService.createMeeting(request))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        @DisplayName("Should throw when some participants not found")
        void shouldThrowWhenParticipantsNotFound() {
            UUID missingUserId = UUID.randomUUID();
            CreateMeetingRequest request = new CreateMeetingRequest(
                    freeSlot.getId(), organizer.getId(), "Meeting", null,
                    Set.of(participant.getId(), missingUserId));

            when(timeSlotRepository.findById(freeSlot.getId())).thenReturn(Optional.of(freeSlot));
            when(userRepository.findById(organizer.getId())).thenReturn(Optional.of(organizer));
            when(userRepository.findAllByIdIn(any())).thenReturn(List.of(participant));

            assertThatThrownBy(() -> meetingService.createMeeting(request))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("participants");
        }
    }

    @Nested
    @DisplayName("Cancel Meeting")
    class CancelMeetingTests {

        @Test
        @DisplayName("Should cancel meeting and free the slot")
        void shouldCancelMeetingAndFreeSlot() {
            // Meeting constructor marks the slot as busy automatically
            Meeting meeting = new Meeting("Meeting", "Desc", freeSlot, organizer, Set.of(participant));
            assertThat(freeSlot.isBusy()).isTrue();
            UUID meetingId = meeting.getId();

            when(meetingRepository.findByIdWithDetails(meetingId)).thenReturn(Optional.of(meeting));
            when(timeSlotRepository.save(any(TimeSlot.class))).thenAnswer(inv -> inv.getArgument(0));

            meetingService.cancelMeeting(meetingId);

            assertThat(freeSlot.isFree()).isTrue();
            verify(meetingRepository).delete(meeting);
            verify(eventPublisher).publishMeetingCancelled(meeting);
        }
    }
}
