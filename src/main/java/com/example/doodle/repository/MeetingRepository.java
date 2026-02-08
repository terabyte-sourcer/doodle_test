package com.example.doodle.repository;

import com.example.doodle.domain.Meeting;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MeetingRepository extends JpaRepository<Meeting, UUID> {

    /**
     * Find a meeting with all associations eagerly loaded.
     */
    @Query("SELECT m FROM Meeting m " +
           "LEFT JOIN FETCH m.timeSlot ts " +
           "LEFT JOIN FETCH m.organizer " +
           "LEFT JOIN FETCH m.participants " +
           "WHERE m.id = :id")
    Optional<Meeting> findByIdWithDetails(@Param("id") UUID id);

    /**
     * Find all meetings where the user is organizer or participant, within a time range (paginated).
     */
    @Query("SELECT DISTINCT m FROM Meeting m " +
           "LEFT JOIN FETCH m.timeSlot ts " +
           "LEFT JOIN FETCH m.organizer " +
           "LEFT JOIN FETCH m.participants " +
           "WHERE (m.organizer.id = :userId OR :userId IN (SELECT p.id FROM m.participants p)) " +
           "AND ts.startTime >= :from AND ts.endTime <= :to")
    Page<Meeting> findByUserIdAndTimeRange(
            @Param("userId") UUID userId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            Pageable pageable);

    /**
     * Find meeting by time slot ID.
     */
    Optional<Meeting> findByTimeSlotId(UUID timeSlotId);

    /**
     * Check if a meeting exists for a given time slot.
     */
    boolean existsByTimeSlotId(UUID timeSlotId);
}
