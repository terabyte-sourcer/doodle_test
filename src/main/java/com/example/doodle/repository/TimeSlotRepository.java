package com.example.doodle.repository;

import com.example.doodle.domain.TimeSlot;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
public interface TimeSlotRepository extends JpaRepository<TimeSlot, UUID> {

    /**
     * Find all time slots for a calendar within a given time range (paginated).
     */
    @Query("SELECT ts FROM TimeSlot ts WHERE ts.calendar.id = :calendarId " +
           "AND ts.startTime >= :from AND ts.endTime <= :to " +
           "ORDER BY ts.startTime ASC")
    Page<TimeSlot> findByCalendarIdAndTimeRange(
            @Param("calendarId") UUID calendarId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            Pageable pageable);

    /**
     * Find all time slots for a calendar within a time range, filtered by busy status (paginated).
     */
    @Query("SELECT ts FROM TimeSlot ts WHERE ts.calendar.id = :calendarId " +
           "AND ts.startTime >= :from AND ts.endTime <= :to " +
           "AND ts.busy = :busy " +
           "ORDER BY ts.startTime ASC")
    Page<TimeSlot> findByCalendarIdAndTimeRangeAndBusy(
            @Param("calendarId") UUID calendarId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            @Param("busy") boolean busy,
            Pageable pageable);

    /**
     * Find all time slots for multiple calendars within a time range.
     * Used for aggregated availability queries.
     */
    @Query("SELECT ts FROM TimeSlot ts WHERE ts.calendar.id IN :calendarIds " +
           "AND ts.startTime >= :from AND ts.endTime <= :to " +
           "ORDER BY ts.calendar.id, ts.startTime ASC")
    List<TimeSlot> findByCalendarIdsAndTimeRange(
            @Param("calendarIds") Set<UUID> calendarIds,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    /**
     * Find a time slot by ID, ensuring it belongs to the given calendar.
     */
    Optional<TimeSlot> findByIdAndCalendarId(UUID id, UUID calendarId);

    /**
     * Check for overlapping slots in a calendar (excluding a specific slot).
     */
    @Query("SELECT COUNT(ts) > 0 FROM TimeSlot ts WHERE ts.calendar.id = :calendarId " +
           "AND ts.id != :excludeSlotId " +
           "AND ts.startTime < :endTime AND ts.endTime > :startTime")
    boolean existsOverlappingSlot(
            @Param("calendarId") UUID calendarId,
            @Param("excludeSlotId") UUID excludeSlotId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime);

    /**
     * Check for overlapping slots in a calendar (for new slot creation).
     */
    @Query("SELECT COUNT(ts) > 0 FROM TimeSlot ts WHERE ts.calendar.id = :calendarId " +
           "AND ts.startTime < :endTime AND ts.endTime > :startTime")
    boolean existsOverlappingSlotInCalendar(
            @Param("calendarId") UUID calendarId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime);
}
