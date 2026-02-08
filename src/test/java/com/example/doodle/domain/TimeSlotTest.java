package com.example.doodle.domain;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests for TimeSlot domain entity.
 * Validates domain invariants and business rules.
 */
class TimeSlotTest {

    private User user;
    private Calendar calendar;

    @BeforeEach
    void setUp() {
        user = new User("Test", "test@example.com");
        calendar = user.getCalendar();
    }

    @Test
    @DisplayName("Should create a free time slot")
    void shouldCreateFreeTimeSlot() {
        LocalDateTime start = LocalDateTime.now().plusDays(1);
        LocalDateTime end = start.plusHours(1);

        TimeSlot slot = new TimeSlot(calendar, start, end);

        assertThat(slot.getId()).isNotNull();
        assertThat(slot.getStartTime()).isEqualTo(start);
        assertThat(slot.getEndTime()).isEqualTo(end);
        assertThat(slot.isBusy()).isFalse();
        assertThat(slot.isFree()).isTrue();
    }

    @Test
    @DisplayName("Should reject end time before start time")
    void shouldRejectInvalidTimeRange() {
        LocalDateTime start = LocalDateTime.now().plusDays(1);
        LocalDateTime end = start.minusHours(1);

        assertThatThrownBy(() -> new TimeSlot(calendar, start, end))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("End time must be after start time");
    }

    @Test
    @DisplayName("Should reject equal start and end times")
    void shouldRejectEqualTimes() {
        LocalDateTime time = LocalDateTime.now().plusDays(1);

        assertThatThrownBy(() -> new TimeSlot(calendar, time, time))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Should mark slot as busy")
    void shouldMarkAsBusy() {
        TimeSlot slot = new TimeSlot(calendar, LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(1).plusHours(1));
        slot.markAsBusy();

        assertThat(slot.isBusy()).isTrue();
        assertThat(slot.isFree()).isFalse();
    }

    @Test
    @DisplayName("Should throw when marking already busy slot as busy")
    void shouldThrowWhenAlreadyBusy() {
        TimeSlot slot = new TimeSlot(calendar, LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(1).plusHours(1));
        slot.markAsBusy();

        assertThatThrownBy(slot::markAsBusy)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already busy");
    }

    @Test
    @DisplayName("Should mark slot as free")
    void shouldMarkAsFree() {
        TimeSlot slot = new TimeSlot(calendar, LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(1).plusHours(1));
        slot.markAsBusy();
        slot.markAsFree();

        assertThat(slot.isFree()).isTrue();
    }

    @Test
    @DisplayName("Should update time range")
    void shouldUpdateTimeRange() {
        TimeSlot slot = new TimeSlot(calendar, LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(1).plusHours(1));
        LocalDateTime newStart = LocalDateTime.now().plusDays(2);
        LocalDateTime newEnd = newStart.plusHours(2);

        slot.updateTimeRange(newStart, newEnd);

        assertThat(slot.getStartTime()).isEqualTo(newStart);
        assertThat(slot.getEndTime()).isEqualTo(newEnd);
    }
}

