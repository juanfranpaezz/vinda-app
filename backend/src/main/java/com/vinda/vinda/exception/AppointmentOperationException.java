package com.vinda.vinda.exception;

/**
 * Exception thrown when an appointment operation fails.
 * Replaces generic RuntimeException for appointment operations.
 */
public class AppointmentOperationException extends RuntimeException {
    
    private final String operation;
    private final Long appointmentId;

    public AppointmentOperationException(String operation, Long appointmentId, String message) {
        super(message);
        this.operation = operation;
        this.appointmentId = appointmentId;
    }

    public AppointmentOperationException(String operation, Long appointmentId, String message, Throwable cause) {
        super(message, cause);
        this.operation = operation;
        this.appointmentId = appointmentId;
    }

    public String getOperation() {
        return operation;
    }

    public Long getAppointmentId() {
        return appointmentId;
    }
}

