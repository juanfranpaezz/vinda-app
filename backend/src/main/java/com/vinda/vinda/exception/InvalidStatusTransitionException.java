package com.vinda.vinda.exception;

/**
 * Exception thrown when an invalid status transition is attempted.
 * Replaces generic IllegalStateException for status transition errors.
 */
public class InvalidStatusTransitionException extends RuntimeException {
    
    private final String currentStatus;
    private final String attemptedStatus;
    private final String entityType;

    public InvalidStatusTransitionException(String entityType, String currentStatus, String attemptedStatus, String message) {
        super(message);
        this.entityType = entityType;
        this.currentStatus = currentStatus;
        this.attemptedStatus = attemptedStatus;
    }

    public InvalidStatusTransitionException(String entityType, String currentStatus, String attemptedStatus) {
        this(entityType, currentStatus, attemptedStatus, 
                String.format("Cannot transition %s from %s to %s", entityType, currentStatus, attemptedStatus));
    }

    public String getCurrentStatus() {
        return currentStatus;
    }

    public String getAttemptedStatus() {
        return attemptedStatus;
    }

    public String getEntityType() {
        return entityType;
    }
}

