package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.AppointmentClient;
import com.vinda.vinda.model.entity.ScheduleSet;
import com.vinda.vinda.model.enums.PaymentMethod;
import com.vinda.vinda.repository.AppointmentClientRepository;
import com.vinda.vinda.repository.FixedClassEnrollmentRepository;
import com.vinda.vinda.repository.ScheduleSetRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Valida que el modo de reserva elegido por el cliente esté permitido
 * en el ScheduleSet correspondiente al turno.
 *
 * Busca el ScheduleSet activo del profesional que cubra la fecha del turno.
 * Si no encuentra ninguno, permite la reserva (backward compatible).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingModeValidationService {

    private final ScheduleSetRepository scheduleSetRepository;
    private final FixedClassEnrollmentRepository enrollmentRepository;
    private final AppointmentClientRepository appointmentClientRepository;

    /**
     * Valida que el paymentMethod sea compatible con el ScheduleSet del turno.
     * Si no hay ScheduleSet asociable, no restringe (backward compatible).
     *
     * Para turnos únicos (STANDARD/CREDIT) en ScheduleSets con clase fija habilitada,
     * verifica que quede cupo después de reservar lugares para inscriptos fijos activos.
     */
    @Transactional(readOnly = true)
    public void validateBookingMode(Appointment appointment, PaymentMethod paymentMethod) {
        if (paymentMethod == null || appointment.getProfessional() == null) {
            return;
        }

        ScheduleSet ss = findMatchingScheduleSet(appointment);
        if (ss == null) {
            return;
        }

        switch (paymentMethod) {
            case STANDARD -> {
                if (!Boolean.TRUE.equals(ss.getAllowNormalBooking())) {
                    throw new BadRequestException(
                            "Este horario no acepta reservas con pago por sesión. "
                                    + "Probá con membresía o clase fija.");
                }
                validateFixedClassPriority(appointment, ss);
            }
            case CREDIT -> {
                if (!Boolean.TRUE.equals(ss.getAllowMembership())) {
                    throw new BadRequestException(
                            "Este horario no acepta reservas con créditos de membresía.");
                }
                validateFixedClassPriority(appointment, ss);
            }
            case FIXED_CLASS_MONTHLY -> {
                if (!Boolean.TRUE.equals(ss.getAllowFixedClass())) {
                    throw new BadRequestException(
                            "Este horario no acepta inscripción a clase fija.");
                }
            }
        }
    }

    /**
     * Prioridad de inscriptos fijos sobre turnos únicos.
     * Si el ScheduleSet acepta clase fija, reserva cupo para los inscriptos activos.
     * Un turno único solo puede ocupar los lugares restantes.
     */
    private void validateFixedClassPriority(Appointment appointment, ScheduleSet ss) {
        if (!Boolean.TRUE.equals(ss.getAllowFixedClass())) return;
        if (appointment.getDate() == null) return;

        long activeEnrollees = enrollmentRepository.countActiveEnrollmentsOnDate(
                ss.getId(), appointment.getDate());
        if (activeEnrollees <= 0) return;

        int maxCapacity = appointment.getMaxCapacity() != null ? appointment.getMaxCapacity() : 1;
        int currentParticipants = appointment.getCurrentParticipants() != null ? appointment.getCurrentParticipants() : 0;
        int totalAvailable = maxCapacity - currentParticipants;

        long fixedAlreadyBooked = 0;
        if (appointment.getId() != null) {
            List<AppointmentClient> existing = appointmentClientRepository.findByAppointmentId(appointment.getId());
            fixedAlreadyBooked = existing.stream()
                    .filter(ac -> ac.getPaymentMethod() == PaymentMethod.FIXED_CLASS_MONTHLY)
                    .count();
        }
        long reservedForFixed = Math.max(0, activeEnrollees - fixedAlreadyBooked);

        if (totalAvailable <= reservedForFixed) {
            log.info("Turno {} bloqueado por prioridad de clase fija: capacidad={}, ocupados={}, "
                    + "fijos_inscriptos={}, fijos_ya_reservados={}, reservados_pendientes={}",
                    appointment.getId(), maxCapacity, currentParticipants, activeEnrollees, fixedAlreadyBooked, reservedForFixed);
            throw new BadRequestException(
                    "Este horario tiene los lugares reservados para inscriptos a clase fija. "
                            + "Si querés inscribirte a la clase fija, elegí esa opción.");
        }
    }

    /**
     * Busca el ScheduleSet activo del profesional que cubra la fecha del turno.
     */
    private ScheduleSet findMatchingScheduleSet(Appointment appointment) {
        if (appointment.getProfessional() == null || appointment.getDate() == null) {
            return null;
        }

        List<ScheduleSet> sets = scheduleSetRepository.findByProfessionalIdAndIsActive(
                appointment.getProfessional().getId(), true);

        for (ScheduleSet ss : sets) {
            if (ss.isValidOn(appointment.getDate())) {
                return ss;
            }
        }
        return null;
    }
}
