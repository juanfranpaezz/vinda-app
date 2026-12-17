package com.vinda.vinda.exception;

/**
 * Exception thrown when trying to create an appointment in a blocked time slot
 * or when trying to block a slot that has active appointments.
 */
public class BlockedSlotException extends RuntimeException {
    
    public BlockedSlotException(String message) {
        super(message);
    }
}

