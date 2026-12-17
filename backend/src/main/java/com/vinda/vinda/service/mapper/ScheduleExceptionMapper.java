package com.vinda.vinda.service.mapper;

import com.vinda.vinda.model.dto.schedule.ScheduleExceptionResponseDTO;
import com.vinda.vinda.model.entity.ScheduleException;
import org.springframework.stereotype.Component;

/**
 * Mapper for ScheduleException entity to DTO conversion.
 * Implements Mapper Pattern to centralize conversion logic.
 */
@Component
public class ScheduleExceptionMapper {

    public ScheduleExceptionResponseDTO toDTO(ScheduleException exception) {
        if (exception == null) {
            return null;
        }

        return ScheduleExceptionResponseDTO.builder()
                .id(exception.getId())
                .date(exception.getDate())
                .type(exception.getType())
                .startTime(exception.getStartTime())
                .endTime(exception.getEndTime())
                .reason(exception.getReason())
                .createdAt(exception.getCreatedAt())
                // Recurrence (2026-05-16). Legacy rows: recurrenceType is null → DTO carries null,
                // clients SHOULD interpret null as NONE for back-compat.
                .recurrenceType(exception.getRecurrenceType())
                .recurrenceEndDate(exception.getRecurrenceEndDate())
                .daysOfWeek(exception.getDaysOfWeek())
                .build();
    }
}
