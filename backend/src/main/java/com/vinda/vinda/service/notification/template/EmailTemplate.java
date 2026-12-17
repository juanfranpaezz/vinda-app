package com.vinda.vinda.service.notification.template;

import com.vinda.vinda.model.entity.Appointment;

/**
 * Template interface for email notifications.
 * Implements Template Method Pattern to define the structure of email messages.
 */
public interface EmailTemplate {
    
    /**
     * Builds the email subject.
     * 
     * @param appointment The appointment
     * @return The email subject
     */
    String buildSubject(Appointment appointment);
    
    /**
     * Builds the email body.
     * 
     * @param appointment The appointment
     * @param context Additional context (e.g., oldStartAt for rescheduled)
     * @return The email body
     */
    String buildBody(Appointment appointment, Object... context);
}

















