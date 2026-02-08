-- =============================================
-- Mini Doodle - Initial Database Schema
-- =============================================

-- Users table
CREATE TABLE users (
    id         UUID         PRIMARY KEY,
    name       VARCHAR(255) NOT NULL,
    email      VARCHAR(255) NOT NULL,
    created_at TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_users_email UNIQUE (email)
);

-- Calendars table (one-to-one with users)
CREATE TABLE calendars (
    id         UUID      PRIMARY KEY,
    user_id    UUID      NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_calendars_user UNIQUE (user_id),
    CONSTRAINT fk_calendars_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

-- Time slots table
CREATE TABLE time_slots (
    id          UUID      PRIMARY KEY,
    calendar_id UUID      NOT NULL,
    start_time  TIMESTAMP NOT NULL,
    end_time    TIMESTAMP NOT NULL,
    is_busy     BOOLEAN   NOT NULL DEFAULT FALSE,
    version     BIGINT    NOT NULL DEFAULT 0,
    created_at  TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_time_slots_calendar FOREIGN KEY (calendar_id) REFERENCES calendars(id) ON DELETE CASCADE,
    CONSTRAINT chk_time_slots_time_range CHECK (end_time > start_time)
);

-- Meetings table
CREATE TABLE meetings (
    id           UUID         PRIMARY KEY,
    title        VARCHAR(255) NOT NULL,
    description  TEXT,
    time_slot_id UUID         NOT NULL,
    organizer_id UUID         NOT NULL,
    created_at   TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at   TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_meetings_time_slot UNIQUE (time_slot_id),
    CONSTRAINT fk_meetings_time_slot FOREIGN KEY (time_slot_id) REFERENCES time_slots(id) ON DELETE CASCADE,
    CONSTRAINT fk_meetings_organizer FOREIGN KEY (organizer_id) REFERENCES users(id) ON DELETE CASCADE
);

-- Meeting participants (many-to-many)
CREATE TABLE meeting_participants (
    meeting_id UUID NOT NULL,
    user_id    UUID NOT NULL,
    PRIMARY KEY (meeting_id, user_id),
    CONSTRAINT fk_mp_meeting FOREIGN KEY (meeting_id) REFERENCES meetings(id) ON DELETE CASCADE,
    CONSTRAINT fk_mp_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

-- =============================================
-- Performance Indexes
-- =============================================

-- Fast lookup of slots by calendar and time range
CREATE INDEX idx_time_slots_calendar_time ON time_slots (calendar_id, start_time, end_time);

-- Fast filtering by availability status
CREATE INDEX idx_time_slots_calendar_busy ON time_slots (calendar_id, is_busy);

-- Fast lookup of meetings by organizer
CREATE INDEX idx_meetings_organizer ON meetings (organizer_id);

-- Fast lookup of meetings by time slot
CREATE INDEX idx_meetings_time_slot ON meetings (time_slot_id);

-- Fast lookup of participant meetings
CREATE INDEX idx_meeting_participants_user ON meeting_participants (user_id);

-- Fast user lookup by email
CREATE INDEX idx_users_email ON users (email);

