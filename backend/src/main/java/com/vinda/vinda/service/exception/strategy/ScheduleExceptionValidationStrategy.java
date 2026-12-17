package com.vinda.vinda.service.exception.strategy;

import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ScheduleException;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Strategy interface for validating schedule exceptions based on their type.
 * Implements Strategy Pattern to handle different validation rules for EXTRA_OPEN and BLOCKED types.
 */
public interface ScheduleExceptionValidationStrategy {
    
    /**
     * Validates if a schedule exception can be created.
     * 
     * @param professional The professional profile
     * @param date The date of the exception
     * @param startTime Start time of the exception
     * @param endTime End time of the exception
     * @throws com.vinda.vinda.exception.BlockedSlotException if validation fails
     */
    void validateCreation(ProfessionalProfile professional, 
                         LocalDate date, 
                         LocalTime startTime, 
                         LocalTime endTime);
    
    /**
     * Validates if a schedule exception can be deleted.
     * 
     * @param professional The professional profile
     * @param exception The exception to delete
     * @throws com.vinda.vinda.exception.BlockedSlotException if validation fails
     */
    void validateDeletion(ProfessionalProfile professional, ScheduleException exception);
}

















