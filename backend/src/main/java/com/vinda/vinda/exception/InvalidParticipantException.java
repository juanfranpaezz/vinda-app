package com.vinda.vinda.exception;

/**
 * Exception thrown when appointment participant validation fails.
 * Replaces generic IllegalArgumentException for participant validation errors.
 */
public class InvalidParticipantException extends InvalidEntityException {
    
    public InvalidParticipantException(String message) {
        super("AppointmentParticipant", message);
    }

    public InvalidParticipantException(String message, Throwable cause) {
        super("AppointmentParticipant", message, cause);
    }
}

