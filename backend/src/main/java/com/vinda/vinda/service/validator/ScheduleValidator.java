package com.vinda.vinda.service.validator;

import com.vinda.vinda.exception.InvalidScheduleException;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.service.AvailabilityService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Validator for schedule-related business rules.
 * 
 * Centralizes validation logic for:
 * - Time slot availability
 * - Working hours
 * - Blocked slots
 */
@Component
@RequiredArgsConstructor
public class ScheduleValidator {

    private final AvailabilityService availabilityService;

    /**
     * Validates that a time slot is available in the professional's schedule.
     * 
     * @param professional Professional whose schedule to check
     * @param startAt Start time of the slot
     * @param endAt End time of the slot
     * @throws InvalidScheduleException if the slot is not available
     */
    public void validateTimeSlotAvailability(ProfessionalProfile professional,
                                           LocalDateTime startAt,
                                           LocalDateTime endAt) {
        LocalDate date = startAt.toLocalDate();
        LocalTime startTime = startAt.toLocalTime();
        LocalTime endTime = endAt.toLocalTime();

        boolean isAvailable = availabilityService.isSlotAvailable(
                professional, date, startTime, endTime
        );

        if (!isAvailable) {
            throw new InvalidScheduleException(
                "The appointment time slot is not available. It may be outside working hours, blocked, or already occupied."
            );
        }
    }

    /**
     * Validates that a time slot is not blocked.
     * 
     * @param professional Professional whose schedule to check
     * @param startAt Start time of the slot
     * @param endAt End time of the slot
     * @throws com.vinda.vinda.exception.BlockedSlotException if the slot is blocked
     */
    public void validateSlotNotBlocked(ProfessionalProfile professional,
                                      LocalDateTime startAt,
                                      LocalDateTime endAt) {
        LocalDate date = startAt.toLocalDate();
        LocalTime startTime = startAt.toLocalTime();
        LocalTime endTime = endAt.toLocalTime();

        boolean isAvailable = availabilityService.isSlotAvailable(
                professional, date, startTime, endTime
        );

        if (!isAvailable) {
            throw new com.vinda.vinda.exception.BlockedSlotException(
                "Cannot create appointment in a blocked time slot"
            );
        }
    }
}

