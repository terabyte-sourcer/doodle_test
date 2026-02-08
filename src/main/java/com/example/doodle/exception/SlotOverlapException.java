package com.example.doodle.exception;

/**
 * Thrown when a time slot would overlap with existing slots in the calendar.
 */
public class SlotOverlapException extends RuntimeException {

    public SlotOverlapException(String message) {
        super(message);
    }
}

