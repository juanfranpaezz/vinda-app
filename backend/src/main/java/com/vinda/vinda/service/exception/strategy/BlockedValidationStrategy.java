package com.vinda.vinda.service.exception.strategy;

import com.vinda.vinda.exception.BlockedSlotException;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ScheduleException;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.repository.AppointmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * Validation strategy for BLOCKED schedule exceptions.
 * Blocked slots cannot be created or deleted if there are active appointments in that time range.
 * 
 * ✅ V12+: Usa appointment.professional_id directo (no appointment_participants)
 */
@Component
@RequiredArgsConstructor
public class BlockedValidationStrategy implements ScheduleExceptionValidationStrategy {

    private final AppointmentRepository appointmentRepository;
    
    // ❌ ELIMINADO: appointmentParticipantService (deprecado V12+)

    @Override
    public void validateCreation(ProfessionalProfile professional, 
                                LocalDate date, 
                                LocalTime startTime, 
                                LocalTime endTime) {
        boolean hasAppointments = hasActiveAppointmentsInRange(
                professional, date, startTime, endTime);
        
        if (hasAppointments) {
            throw new BlockedSlotException(
                "Cannot block time slot with active appointments. Please cancel or reschedule appointments first."
            );
        }
    }

    @Override
    public void validateDeletion(ProfessionalProfile professional, ScheduleException exception) {
        boolean hasAppointments = hasActiveAppointmentsInRange(
                professional, 
                exception.getDate(), 
                exception.getStartTime(), 
                exception.getEndTime());
        
        if (hasAppointments) {
            throw new BlockedSlotException(
                "Cannot delete block with active appointments. Please cancel or reschedule appointments first."
            );
        }
    }

    /**
     * ✅ V12+: Usa appointmentRepository.findByProfessional() directo
     */
    private boolean hasActiveAppointmentsInRange(ProfessionalProfile professional,
                                                LocalDate date,
                                                LocalTime startTime,
                                                LocalTime endTime) {
        LocalDateTime startDateTime = LocalDateTime.of(date, startTime);
        LocalDateTime endDateTime = LocalDateTime.of(date, endTime);
        
        // ✅ V12+: Usar appointmentRepository directo con professional_id FK
        List<Appointment> appointments = appointmentRepository.findByProfessional(professional);
        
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
}
