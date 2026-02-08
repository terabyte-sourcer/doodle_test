-- =============================================
-- V2: Add exclusion constraint for concurrent-safe overlap prevention
-- Uses PostgreSQL btree_gist extension for time range exclusion constraints.
-- This guarantees no overlapping time slots at the database level,
-- even under concurrent inserts (stronger than application-level checks).
-- =============================================

-- Enable the btree_gist extension (required for exclusion constraints combining equality + range)
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- Add exclusion constraint to prevent overlapping time slots within the same calendar.
-- Two slots overlap when: slot1.start_time < slot2.end_time AND slot1.end_time > slot2.start_time
-- The tsrange function creates a range [start_time, end_time) and '&&' checks for overlap.
ALTER TABLE time_slots
    ADD CONSTRAINT excl_time_slots_no_overlap
    EXCLUDE USING gist (
        calendar_id WITH =,
        tsrange(start_time, end_time, '[)') WITH &&
    );

