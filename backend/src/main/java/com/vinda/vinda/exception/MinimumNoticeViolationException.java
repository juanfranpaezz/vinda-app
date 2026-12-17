package com.vinda.vinda.exception;

/**
 * Exception thrown when a client tries to modify an appointment
 * within the minimum notice period defined by the professional.
 */
public class MinimumNoticeViolationException extends RuntimeException {
    
    private final Integer minHours;
    private final Double hoursRemaining;
    
    public MinimumNoticeViolationException(String message) {
        super(message);
        this.minHours = null;
        this.hoursRemaining = null;
    }
    
    public MinimumNoticeViolationException(String message, Integer minHours, Double hoursRemaining) {
        super(message);
        this.minHours = minHours;
        this.hoursRemaining = hoursRemaining;
    }
    
    public Integer getMinHours() {
        return minHours;
    }
    
    public Double getHoursRemaining() {
        return hoursRemaining;
    }
}

