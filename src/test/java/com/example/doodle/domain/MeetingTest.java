package com.example.doodle.domain;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests for Meeting domain entity.
 */
class MeetingTest {

    private User organizer;
    private User participant;
    private TimeSlot slot;

    @BeforeEach
    void setUp() {
        organizer = new User("Organizer", "org@example.com");
        participant = new User("Participant", "part@example.com");
        slot = new TimeSlot(
                organizer.getCalendar(),
                LocalDateTime.now().plusDays(1),
                LocalDateTime.now().plusDays(1).plusHours(1)
        );
    }

    @Test
    @DisplayName("Should create a meeting and mark slot as busy")
    void shouldCreateMeetingAndMarkSlotBusy() {
        Meeting meeting = new Meeting("Standup", "Daily standup", slot, organizer, Set.of(participant));

        assertThat(meeting.getId()).isNotNull();
        assertThat(meeting.getTitle()).isEqualTo("Standup");
        assertThat(meeting.getDescription()).isEqualTo("Daily standup");
        assertThat(meeting.getOrganizer()).isEqualTo(organizer);
        assertThat(meeting.getParticipants()).containsExactly(participant);
        assertThat(slot.isBusy()).isTrue(); // Meeting creation should mark slot as busy
    }

    @Test
    @DisplayName("Should reject blank title")
    void shouldRejectBlankTitle() {
        assertThatThrownBy(() -> new Meeting("", null, slot, organizer, Set.of(participant)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("title cannot be blank");
    }

    @Test
    @DisplayName("Should reject null organizer")
    void shouldRejectNullOrganizer() {
        assertThatThrownBy(() -> new Meeting("Meeting", null, slot, null, Set.of(participant)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("organizer");
    }

    @Test
    @DisplayName("Should reject null time slot")
    void shouldRejectNullSlot() {
        assertThatThrownBy(() -> new Meeting("Meeting", null, null, organizer, Set.of(participant)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("time slot");
    }

    @Test
    @DisplayName("Should add and remove participants")
    void shouldManageParticipants() {
        Meeting meeting = new Meeting("Meeting", null, slot, organizer, Set.of(participant));
        User newParticipant = new User("New", "new@example.com");

        meeting.addParticipant(newParticipant);
        assertThat(meeting.getParticipants()).hasSize(2);

        meeting.removeParticipant(participant);
        assertThat(meeting.getParticipants()).hasSize(1);
        assertThat(meeting.getParticipants()).containsExactly(newParticipant);
    }

    @Test
    @DisplayName("Should update title and description")
    void shouldUpdateDetails() {
        Meeting meeting = new Meeting("Old Title", "Old Desc", slot, organizer, Set.of(participant));

        meeting.updateTitle("New Title");
        meeting.updateDescription("New Description");

        assertThat(meeting.getTitle()).isEqualTo("New Title");
        assertThat(meeting.getDescription()).isEqualTo("New Description");
    }
}

