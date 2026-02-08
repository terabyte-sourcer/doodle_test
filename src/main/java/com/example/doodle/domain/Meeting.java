package com.example.doodle.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Meeting entity - represents a scheduled meeting created from a time slot.
 * A meeting has an organizer, a title, optional description, and participants.
 */
@Entity
@Table(name = "meetings")
public class Meeting {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "description")
    private String description;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "time_slot_id", nullable = false, unique = true)
    private TimeSlot timeSlot;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organizer_id", nullable = false)
    private User organizer;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "meeting_participants",
            joinColumns = @JoinColumn(name = "meeting_id"),
            inverseJoinColumns = @JoinColumn(name = "user_id")
    )
    private Set<User> participants = new HashSet<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Meeting() {
        // JPA requires no-arg constructor
    }

    public Meeting(String title, String description, TimeSlot timeSlot, User organizer, Set<User> participants) {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Meeting title cannot be blank");
        }
        if (timeSlot == null) {
            throw new IllegalArgumentException("Meeting must have a time slot");
        }
        if (organizer == null) {
            throw new IllegalArgumentException("Meeting must have an organizer");
        }

        this.id = UUID.randomUUID();
        this.title = title;
        this.description = description;
        this.timeSlot = timeSlot;
        this.organizer = organizer;
        this.participants = participants != null ? new HashSet<>(participants) : new HashSet<>();
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();

        // Mark the slot as busy upon meeting creation
        timeSlot.markAsBusy();
    }

    // === Getters ===

    public UUID getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public TimeSlot getTimeSlot() {
        return timeSlot;
    }

    public User getOrganizer() {
        return organizer;
    }

    public Set<User> getParticipants() {
        return Set.copyOf(participants);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    // === Domain operations ===

    public void updateTitle(String title) {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Meeting title cannot be blank");
        }
        this.title = title;
        this.updatedAt = Instant.now();
    }

    public void updateDescription(String description) {
        this.description = description;
        this.updatedAt = Instant.now();
    }

    public void addParticipant(User participant) {
        this.participants.add(participant);
        this.updatedAt = Instant.now();
    }

    public void removeParticipant(User participant) {
        this.participants.remove(participant);
        this.updatedAt = Instant.now();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Meeting other)) return false;
        return id != null && id.equals(other.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

    @Override
    public String toString() {
        return "Meeting{id=" + id + ", title='" + title + "'}";
    }
}

