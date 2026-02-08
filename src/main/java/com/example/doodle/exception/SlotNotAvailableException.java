package com.example.doodle.exception;

import java.util.UUID;

/**
 * Thrown when attempting to book a time slot that is already busy.
 */
public class SlotNotAvailableException extends RuntimeException {

    private final UUID slotId;

    public SlotNotAvailableException(UUID slotId) {
        super(String.format("Time slot %s is not available for booking", slotId));
        this.slotId = slotId;
    }

    public UUID getSlotId() {
        return slotId;
    }
}

