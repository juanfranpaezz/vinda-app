package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.schedule.ScheduleExceptionCreateDTO;
import com.vinda.vinda.model.dto.schedule.ScheduleExceptionResponseDTO;
// ❌ ELIMINADO: AppointmentParticipant (deprecado)
// ❌ ELIMINADO: AppointmentParticipantService (deprecado)
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ScheduleException;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.ScheduleExceptionRecurrenceType;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ScheduleExceptionRepository;
import com.vinda.vinda.service.ScheduleExceptionService;
import com.vinda.vinda.service.exception.strategy.ScheduleExceptionValidationStrategyFactory;
import com.vinda.vinda.service.mapper.ScheduleExceptionMapper;
import com.vinda.vinda.service.schedule.ScheduleExceptionRecurrenceHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduleExceptionServiceImpl implements ScheduleExceptionService {

    private final ScheduleExceptionRepository exceptionRepository;
    private final ScheduleExceptionValidationStrategyFactory validationStrategyFactory;
    private final ScheduleExceptionMapper scheduleExceptionMapper;
    private final AppointmentRepository appointmentRepository;
    // ❌ ELIMINADO: appointmentParticipantService (deprecado)

    @Override
    @Transactional
    public ScheduleExceptionResponseDTO createException(ProfessionalProfile professional,
                                                       ScheduleExceptionCreateDTO createDTO) {
        log.debug("Creating schedule exception for professional {} on date {}", 
                  professional.getId(), createDTO.getDate());
        
        // Use strategy pattern to validate based on exception type
        var validationStrategy = validationStrategyFactory.getStrategy(createDTO.getType());
        validationStrategy.validateCreation(
                professional,
                createDTO.getDate(),
                createDTO.getStartTime(),
                createDTO.getEndTime()
        );

        // Recurrence input validation (2026-05-16, GAP MEDIO #8c).
        // Validate the CSV daysOfWeek up-front so a malformed value never reaches the DB.
        // The helper accepts null/blank (fallback to anchor weekday).
        if (createDTO.getDaysOfWeek() != null
                && !ScheduleExceptionRecurrenceHelper.isValidDaysOfWeekCsv(createDTO.getDaysOfWeek())) {
            throw new IllegalArgumentException(
                "daysOfWeek tiene un valor inválido. Debe ser una lista CSV de nombres en inglés "
                + "como MONDAY,WEDNESDAY,FRIDAY"
            );
        }
        // Normalize: NONE without recurrenceEndDate is the legacy path. Reject inconsistent input
        // (e.g. NONE with recurrenceEndDate set) to avoid silent confusion at the UI layer.
        ScheduleExceptionRecurrenceType recurrence = createDTO.getRecurrenceType();
        if (recurrence == null) {
            recurrence = ScheduleExceptionRecurrenceType.NONE;
        }
        if (recurrence == ScheduleExceptionRecurrenceType.NONE && createDTO.getRecurrenceEndDate() != null) {
            throw new IllegalArgumentException(
                "recurrenceEndDate solo aplica cuando recurrenceType es WEEKLY/BIWEEKLY/MONTHLY"
            );
        }

        ScheduleException exception = ScheduleException.builder()
                .professional(professional)
                .date(createDTO.getDate())
                .type(createDTO.getType())
                .startTime(createDTO.getStartTime())
                .endTime(createDTO.getEndTime())
                .reason(createDTO.getReason())
                .recurrenceType(recurrence)
                .recurrenceEndDate(createDTO.getRecurrenceEndDate())
                // Empty string normalized to null at persistence level so the helper's null-check works uniformly.
                .daysOfWeek(createDTO.getDaysOfWeek() == null || createDTO.getDaysOfWeek().isBlank()
                        ? null : createDTO.getDaysOfWeek())
                .build();
        
        exception = exceptionRepository.save(exception);
        log.info("Schedule exception created with id: {}", exception.getId());
        
        return mapToDTO(exception);
    }

    @Override
    @Transactional
    public void deleteException(Long exceptionId, ProfessionalProfile professional) {
        log.debug("Deleting schedule exception id: {}", exceptionId);
        
        ScheduleException exception = findById(exceptionId);
        
        // Verify ownership
        if (!exception.getProfessional().getId().equals(professional.getId())) {
            throw new EntityNotFoundException("ScheduleException", exceptionId);
        }
        
        // Use strategy pattern to validate deletion based on exception type
        var validationStrategy = validationStrategyFactory.getStrategy(exception.getType());
        validationStrategy.validateDeletion(professional, exception);
        
        exceptionRepository.delete(exception);
        log.info("Schedule exception deleted with id: {}", exceptionId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleExceptionResponseDTO> getExceptionsByDate(ProfessionalProfile professional,
                                                                  LocalDate date) {
        List<ScheduleException> exceptions = exceptionRepository.findByProfessionalAndDate(professional, date);
        return exceptions.stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleExceptionResponseDTO> getExceptionsByDateRange(ProfessionalProfile professional,
                                                                       LocalDate fromDate,
                                                                       LocalDate toDate) {
        List<ScheduleException> exceptions = exceptionRepository
                .findByProfessionalAndDateRange(professional, fromDate, toDate);
        return exceptions.stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public ScheduleException findById(Long id) {
        return exceptionRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("ScheduleException", id));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasActiveAppointmentsInRange(ProfessionalProfile professional,
                                                 LocalDate date,
                                                 LocalTime startTime,
                                                 LocalTime endTime) {
        LocalDateTime startDateTime = LocalDateTime.of(date, startTime);
        LocalDateTime endDateTime = LocalDateTime.of(date, endTime);
        
        // ✅ V12+: Buscar appointments directo con professional_id FK
        List<Appointment> appointments = appointmentRepository
                .findByProfessionalAndDate(professional, date);
        
        return appointments.stream()
                .anyMatch(apt -> {
                    // Exclude cancelled appointments
                    if (apt.getStatus() == AppointmentStatus.CANCELLED) {
                        return false;
                    }
                    // Check overlap: startAt < newEnd AND endAt > newStart
                    return apt.getStartAt().isBefore(endDateTime) && apt.getEndAt().isAfter(startDateTime);
                });
    }

    private ScheduleExceptionResponseDTO mapToDTO(ScheduleException exception) {
        return scheduleExceptionMapper.toDTO(exception);
    }
}
