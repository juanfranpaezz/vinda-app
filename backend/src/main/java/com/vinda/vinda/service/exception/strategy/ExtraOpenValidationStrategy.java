package com.vinda.vinda.service.exception.strategy;

import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ScheduleException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Validation strategy for EXTRA_OPEN schedule exceptions.
 * Extra open slots don't require special validation beyond basic time range checks.
 */
@Component
@RequiredArgsConstructor
public class ExtraOpenValidationStrategy implements ScheduleExceptionValidationStrategy {

    @Override
    public void validateCreation(ProfessionalProfile professional, 
                                LocalDate date, 
                                LocalTime startTime, 
                                LocalTime endTime) {
        // Extra open slots can always be created (no restrictions)
        // Basic validation is handled at entity level (@PrePersist)
    }

    @Override
    public void validateDeletion(ProfessionalProfile professional, ScheduleException exception) {
        // Extra open slots can always be deleted (no restrictions)
    }
}

















