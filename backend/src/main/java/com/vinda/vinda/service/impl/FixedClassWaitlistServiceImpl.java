package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.Weekday;
import com.vinda.vinda.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Waitlist específica para clases fijas.
 *
 * A diferencia de la waitlist normal, esta requiere que TODAS las sesiones
 * del próximo mes tengan lugar libre para poder ofrecer la inscripción.
 */
@Slf4j
@org.springframework.stereotype.Service
@RequiredArgsConstructor
public class FixedClassWaitlistServiceImpl implements com.vinda.vinda.service.FixedClassWaitlistService {

    private final FixedClassWaitlistRepository waitlistRepository;
    private final ScheduleSetRepository scheduleSetRepository;
    private final ProfessionalScheduleRepository professionalScheduleRepository;
    private final AppointmentRepository appointmentRepository;
    private final FixedClassEnrollmentRepository enrollmentRepository;

    @Transactional
    public FixedClassWaitlist joinWaitlist(UserAccount user, Long scheduleSetId, LocalDate desiredPeriodStart) {
        ScheduleSet ss = scheduleSetRepository.findById(scheduleSetId)
                .orElseThrow(() -> new BadRequestException("Conjunto de horarios no encontrado"));

        if (!Boolean.TRUE.equals(ss.getAllowFixedClass())) {
            throw new BadRequestException("Este conjunto de horarios no acepta clase fija");
        }

        Optional<FixedClassWaitlist> existing = waitlistRepository
                .findByUserIdAndScheduleSetIdAndIsActive(user.getId(), scheduleSetId, true);
        if (existing.isPresent()) {
            throw new BadRequestException("Ya estás en lista de espera para esta clase");
        }

        LocalDate periodEnd = desiredPeriodStart.plusMonths(1).minusDays(1);
        boolean allSessionsAvailable = checkAllSessionsAvailable(ss, desiredPeriodStart, periodEnd);

        FixedClassWaitlist entry = FixedClassWaitlist.builder()
                .user(user)
                .company(ss.getCompany())
                .scheduleSet(ss)
                .desiredPeriodStart(desiredPeriodStart)
                .isActive(true)
                .build();

        entry = waitlistRepository.save(entry);

        if (allSessionsAvailable) {
            log.info("Cliente {} agregado a waitlist de clase fija {} (ScheduleSet {}). "
                    + "TODAS las sesiones del periodo tienen lugar — se puede ofrecer inscripción directa.",
                    user.getId(), ss.getName(), scheduleSetId);
        } else {
            log.info("Cliente {} agregado a waitlist de clase fija {} (ScheduleSet {}). "
                    + "Al menos una sesión del periodo no tiene lugar disponible.",
                    user.getId(), ss.getName(), scheduleSetId);
        }
        return entry;
    }

    /**
     * Verifica si TODAS las sesiones del periodo tienen al menos 1 lugar disponible.
     * Considera inscriptos fijos activos como cupo ocupado.
     */
    private boolean checkAllSessionsAvailable(ScheduleSet ss, LocalDate periodStart, LocalDate periodEnd) {
        List<ProfessionalSchedule> blocks = professionalScheduleRepository.findByScheduleSet(ss);
        if (blocks.isEmpty()) return false;

        long activeEnrollments = enrollmentRepository.countActiveEnrollmentsOnDate(ss.getId(), periodStart);

        LocalDate current = periodStart;
        while (!current.isAfter(periodEnd)) {
            DayOfWeek dow = current.getDayOfWeek();
            Weekday weekday = Weekday.fromDayNumber(dow.getValue());

            for (ProfessionalSchedule block : blocks) {
                if (block.getWeekday() != weekday || !Boolean.TRUE.equals(block.getIsActive())) continue;
                if (ss.getValidFrom() != null && current.isBefore(ss.getValidFrom())) continue;
                if (ss.getValidUntil() != null && current.isAfter(ss.getValidUntil())) continue;

                List<Appointment> existing = appointmentRepository.findByProfessionalAndDate(
                        block.getProfessional(), current);

                int capacityForSlot = ss.getFixedClassMaxCapacity() != null ? ss.getFixedClassMaxCapacity() : 1;
                for (Appointment apt : existing) {
                    if (apt.getStartTime().equals(block.getStartTime())
                            && apt.getEndTime().equals(block.getEndTime())
                            && !apt.getStatus().isFinalState()) {
                        capacityForSlot = apt.getMaxCapacity() != null ? apt.getMaxCapacity() : 1;
                        int used = apt.getCurrentParticipants() != null ? apt.getCurrentParticipants() : 0;
                        if (used >= capacityForSlot) {
                            return false;
                        }
                        break;
                    }
                }

                if (activeEnrollments >= capacityForSlot) {
                    return false;
                }
            }
            current = current.plusDays(1);
        }
        return true;
    }

    @Transactional
    public void leaveWaitlist(Long waitlistId, UserAccount user) {
        FixedClassWaitlist entry = waitlistRepository.findById(waitlistId)
                .orElseThrow(() -> new BadRequestException("Entrada de waitlist no encontrada"));

        if (!entry.getUser().getId().equals(user.getId())) {
            throw new BadRequestException("No podés cancelar la waitlist de otro usuario");
        }

        entry.setIsActive(false);
        waitlistRepository.save(entry);
        log.info("Cliente {} salió de waitlist de clase fija ID={}", user.getId(), waitlistId);
    }

    @Transactional(readOnly = true)
    public List<FixedClassWaitlist> getUserWaitlists(Long userId) {
        return waitlistRepository.findByUserIdAndIsActive(userId, true);
    }

    @Transactional(readOnly = true)
    public List<FixedClassWaitlist> getScheduleSetWaitlist(Long scheduleSetId) {
        return waitlistRepository.findByScheduleSetIdAndIsActiveOrderByCreatedAtAsc(scheduleSetId, true);
    }

    /**
     * Verifica si un ScheduleSet tiene disponibilidad para una inscripción fija
     * en TODAS las sesiones de un periodo completo.
     */
    @Transactional(readOnly = true)
    public boolean isAvailableForEnrollment(Long scheduleSetId, LocalDate periodStart) {
        ScheduleSet ss = scheduleSetRepository.findById(scheduleSetId).orElse(null);
        if (ss == null || !Boolean.TRUE.equals(ss.getAllowFixedClass())) return false;
        LocalDate periodEnd = periodStart.plusMonths(1).minusDays(1);
        return checkAllSessionsAvailable(ss, periodStart, periodEnd);
    }
}
