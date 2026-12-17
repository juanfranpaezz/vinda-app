package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.*;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.RealTimeNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Lógica core de inscripción a clases fijas.
 *
 * Flujo principal:
 * 1. Cliente se inscribe → estado PENDING_PAYMENT
 * 2. Sistema auto-reserva todas las sesiones del periodo
 * 3. Owner marca como pagado → estado ACTIVE
 * 4. Si no paga dentro del grace period → cancelación automática
 * 5. Al terminar el periodo → renovación automática o recordatorio
 *
 * Reglas clave:
 * - El inscripto NO puede cancelar sesiones individuales
 * - Si el profesional tiene ausencia sin suplente → sesión cancelada, cliente la pierde
 * - Máximo 1 inscripción activa por ScheduleSet por cliente en el mismo periodo
 */
@Slf4j
@org.springframework.stereotype.Service
@RequiredArgsConstructor
public class FixedClassEnrollmentServiceImpl implements com.vinda.vinda.service.FixedClassEnrollmentService {

    private final FixedClassEnrollmentRepository enrollmentRepository;
    private final ScheduleSetRepository scheduleSetRepository;
    private final ProfessionalScheduleRepository professionalScheduleRepository;
    private final AppointmentRepository appointmentRepository;
    private final AppointmentClientRepository appointmentClientRepository;
    private final TrialClassRecordRepository trialClassRecordRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final ProfessionalServiceRepository professionalServiceRepository;
    private final RealTimeNotificationService realTimeNotificationService;

    // ==================== INSCRIPCIÓN ====================

    /**
     * Inscribe a un cliente a una clase fija.
     * Calcula el periodo, verifica capacidad, crea la inscripción y auto-reserva las sesiones.
     */
    @Transactional
    public FixedClassEnrollment enroll(UserAccount client, Long scheduleSetId, boolean autoRenew, boolean isTrial) {
        ScheduleSet ss = scheduleSetRepository.findById(scheduleSetId)
                .orElseThrow(() -> new EntityNotFoundException("ScheduleSet", scheduleSetId));

        if (!Boolean.TRUE.equals(ss.getAllowFixedClass())) {
            throw new BadRequestException("Este conjunto de horarios no acepta inscripción a clase fija");
        }

        // Calcular periodo
        LocalDate periodStart = calculatePeriodStart(ss);
        LocalDate periodEnd = periodStart.plusMonths(1).minusDays(1);

        // Verificar que no haya inscripción solapada
        List<FixedClassEnrollment> overlapping = enrollmentRepository.findOverlapping(
                client.getId(), scheduleSetId, periodStart, periodEnd);
        if (!overlapping.isEmpty()) {
            throw new BadRequestException("Ya estás inscripto a esta clase en este periodo");
        }

        // Verificar trial
        if (isTrial) {
            validateTrialEligibility(client, ss);
        }

        // Calcular monto
        BigDecimal amount = calculateAmount(ss, periodStart, periodEnd, isTrial);

        // Crear inscripción
        FixedClassEnrollment enrollment = FixedClassEnrollment.builder()
                .client(client)
                .company(ss.getCompany())
                .scheduleSet(ss)
                .periodStart(periodStart)
                .periodEnd(periodEnd)
                .status(isTrial ? EnrollmentStatus.ACTIVE : EnrollmentStatus.PENDING_PAYMENT)
                .isPaid(isTrial)
                .autoRenew(autoRenew)
                .paidAmount(amount)
                .currency(ss.getFixedClassCurrency() != null ? ss.getFixedClassCurrency() : "ARS")
                .build();

        enrollment = enrollmentRepository.save(enrollment);

        // Auto-reservar todas las sesiones del periodo
        int sessionsBooked = autoBookSessions(enrollment, ss, client);

        // Si es trial, registrar uso
        if (isTrial) {
            registerTrialUsage(client, ss);
        }

        log.info("Inscripción creada: cliente={}, scheduleSet={}, periodo={} a {}, sesiones={}, trial={}",
                client.getId(), ss.getName(), periodStart, periodEnd, sessionsBooked, isTrial);

        try {
            String professionalName = ss.getProfessional() != null ? ss.getProfessional().getFullName() : "";
            realTimeNotificationService.createAndSendNotification(client,
                    NotificationType.FIXED_CLASS_ENROLLED,
                    java.util.Map.of("className", ss.getName(), "professionalName", professionalName));
        } catch (Exception e) {
            log.warn("Error enviando notificación FIXED_CLASS_ENROLLED: {}", e.getMessage());
        }

        return enrollment;
    }

    // ==================== CANCELACIÓN ====================

    /**
     * Cancela una inscripción y todas sus sesiones futuras.
     */
    @Transactional
    public FixedClassEnrollment cancelEnrollment(Long enrollmentId, UserAccount requestedBy) {
        FixedClassEnrollment enrollment = enrollmentRepository.findById(enrollmentId)
                .orElseThrow(() -> new EntityNotFoundException("FixedClassEnrollment", enrollmentId));

        if (enrollment.getStatus().isTerminal()) {
            throw new BadRequestException("Esta inscripción ya está cancelada o expirada");
        }

        enrollment.setStatus(EnrollmentStatus.CANCELLED);
        enrollment = enrollmentRepository.save(enrollment);

        // Cancelar sesiones futuras (no las pasadas)
        int cancelled = cancelFutureSessions(enrollment);

        log.info("Inscripción cancelada: ID={}, sesiones futuras canceladas={}", enrollmentId, cancelled);
        return enrollment;
    }

    // ==================== PAGO ====================

    /**
     * Owner marca una inscripción como pagada → pasa a ACTIVE.
     */
    @Transactional
    public FixedClassEnrollment markAsPaid(Long enrollmentId) {
        FixedClassEnrollment enrollment = enrollmentRepository.findById(enrollmentId)
                .orElseThrow(() -> new EntityNotFoundException("FixedClassEnrollment", enrollmentId));

        if (enrollment.getStatus() != EnrollmentStatus.PENDING_PAYMENT) {
            throw new BadRequestException("Solo se puede marcar como pagada una inscripción pendiente de pago");
        }

        enrollment.setIsPaid(true);
        enrollment.setStatus(EnrollmentStatus.ACTIVE);
        enrollment = enrollmentRepository.save(enrollment);

        log.info("Inscripción marcada como pagada: ID={}", enrollmentId);
        return enrollment;
    }

    // ==================== CONSULTA ====================

    @Transactional(readOnly = true)
    public List<FixedClassEnrollment> getClientEnrollments(Long clientId, Long companyId) {
        return enrollmentRepository.findByClientIdAndCompanyIdAndStatus(clientId, companyId, EnrollmentStatus.ACTIVE);
    }

    @Transactional(readOnly = true)
    public List<FixedClassEnrollment> getAllClientEnrollments(Long clientId) {
        return enrollmentRepository.findByClientIdAndStatus(clientId, EnrollmentStatus.ACTIVE);
    }

    @Transactional(readOnly = true)
    public List<FixedClassEnrollment> getScheduleSetEnrollments(Long scheduleSetId) {
        return enrollmentRepository.findByScheduleSetIdAndStatus(scheduleSetId, EnrollmentStatus.ACTIVE);
    }

    @Transactional(readOnly = true)
    public long getActiveEnrollmentCount(Long scheduleSetId, LocalDate date) {
        return enrollmentRepository.countActiveEnrollmentsOnDate(scheduleSetId, date);
    }

    // ==================== RENOVACIÓN AUTOMÁTICA ====================

    /**
     * Job diario: renueva inscripciones que terminan hoy y tienen autoRenew=true.
     */
    @Scheduled(cron = "0 30 0 * * *", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void processAutoRenewals() {
        LocalDate today = LocalDate.now();
        List<FixedClassEnrollment> toRenew = enrollmentRepository.findByPeriodEndAndStatusAndAutoRenew(
                today, EnrollmentStatus.ACTIVE, true);

        int renewed = 0;
        for (FixedClassEnrollment enrollment : toRenew) {
            try {
                renewEnrollment(enrollment);
                renewed++;
            } catch (Exception e) {
                log.error("Error al renovar inscripción ID={}: {}", enrollment.getId(), e.getMessage());
            }
        }

        if (renewed > 0) {
            log.info("Renovación automática: {} inscripciones renovadas", renewed);
        }
    }

    @Transactional
    public FixedClassEnrollment renewEnrollment(FixedClassEnrollment previous) {
        LocalDate newStart = previous.getNextPeriodStart();
        LocalDate newEnd = previous.getNextPeriodEnd();
        ScheduleSet ss = previous.getScheduleSet();

        FixedClassEnrollment renewal = FixedClassEnrollment.builder()
                .client(previous.getClient())
                .company(previous.getCompany())
                .scheduleSet(ss)
                .periodStart(newStart)
                .periodEnd(newEnd)
                .status(EnrollmentStatus.PENDING_PAYMENT)
                .isPaid(false)
                .autoRenew(previous.getAutoRenew())
                .paidAmount(ss.getFixedClassMonthlyPrice())
                .currency(ss.getFixedClassCurrency() != null ? ss.getFixedClassCurrency() : "ARS")
                .build();

        renewal = enrollmentRepository.save(renewal);

        int sessions = autoBookSessions(renewal, ss, previous.getClient());
        if (sessions == 0) {
            log.warn("Renovación creó 0 sesiones para enrollment {}. ScheduleSet {} podría no tener bloques activos.",
                    renewal.getId(), ss.getId());
        }

        previous.setStatus(EnrollmentStatus.EXPIRED);
        enrollmentRepository.save(previous);

        log.info("Inscripción renovada: previo={}, nuevo={}, periodo={} a {}, sesiones={}",
                previous.getId(), renewal.getId(), newStart, newEnd, sessions);

        try {
            realTimeNotificationService.createAndSendNotification(previous.getClient(),
                    NotificationType.FIXED_CLASS_RENEWED,
                    java.util.Map.of("className", ss.getName(), "newEndDate", newEnd.toString()));
        } catch (Exception e) {
            log.warn("Error enviando notificación FIXED_CLASS_RENEWED: {}", e.getMessage());
        }

        return renewal;
    }

    // ==================== GRACE PERIOD ====================

    /**
     * Job diario: cancela inscripciones PENDING_PAYMENT que superaron el grace period.
     */
    @Scheduled(cron = "0 0 2 * * *", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void processExpiredPendingPayments() {
        List<FixedClassEnrollment> pending = enrollmentRepository.findExpiredPendingPayments(
                LocalDate.now().atStartOfDay().toLocalDate());

        int cancelled = 0;
        for (FixedClassEnrollment enrollment : pending) {
            ScheduleSet ss = enrollment.getScheduleSet();
            Integer graceDays = ss.getFixedClassGracePeriodDays();

            if (graceDays == null) continue;

            LocalDateTime deadline = enrollment.getCreatedAt().plusDays(graceDays);
            if (TimezoneUtils.nowDateTimeFallback().isAfter(deadline)) {
                enrollment.setStatus(EnrollmentStatus.CANCELLED);
                enrollmentRepository.save(enrollment);
                cancelFutureSessions(enrollment);
                cancelled++;
                log.info("Inscripción cancelada por no-pago: ID={}", enrollment.getId());

                try {
                    realTimeNotificationService.createAndSendNotification(enrollment.getClient(),
                            NotificationType.FIXED_CLASS_CANCELLED_NONPAYMENT,
                            java.util.Map.of("className", ss.getName()));
                } catch (Exception e) {
                    log.warn("Error enviando notificación FIXED_CLASS_CANCELLED_NONPAYMENT: {}", e.getMessage());
                }
            }
        }

        if (cancelled > 0) {
            log.info("Grace period: {} inscripciones canceladas por no-pago", cancelled);
        }
    }

    // ==================== AUTO-BOOKING DE SESIONES ====================

    /**
     * Crea o reserva appointments para todas las sesiones del periodo.
     * Para cada bloque del ScheduleSet, por cada fecha válida del periodo:
     * - Si ya existe un appointment AVAILABLE → lo une (join)
     * - Si no existe → crea uno nuevo CONFIRMED
     */
    private int autoBookSessions(FixedClassEnrollment enrollment, ScheduleSet ss, UserAccount client) {
        List<ProfessionalSchedule> blocks = professionalScheduleRepository.findByScheduleSet(ss);
        if (blocks.isEmpty()) {
            log.warn("ScheduleSet {} no tiene bloques de horario", ss.getId());
            return 0;
        }

        ClientProfile clientProfile = findClientProfile(client);
        int sessionsBooked = 0;

        List<SessionSlot> slots = expandScheduleToSlots(blocks, ss, enrollment.getPeriodStart(), enrollment.getPeriodEnd());

        // Fix Problem #4 (Round 3): pre-build all appointments first, then batch-check membership.
        // Previously: findByAppointmentIdAndClientId() was called per slot = N queries.
        List<Appointment> slotAppointments = new ArrayList<>();
        for (SessionSlot slot : slots) {
            slotAppointments.add(findOrCreateAppointment(slot, ss, enrollment));
        }

        // Batch-load existing enrollments for this client — 1 query instead of N
        List<Long> appointmentIds = slotAppointments.stream().map(Appointment::getId).collect(java.util.stream.Collectors.toList());
        java.util.Set<Long> alreadyJoinedIds = appointmentIds.isEmpty()
                ? java.util.Collections.emptySet()
                : appointmentClientRepository.findAppointmentIdsByClientIdAndAppointmentIdIn(clientProfile.getId(), appointmentIds);

        for (Appointment appointment : slotAppointments) {
            boolean alreadyJoined = alreadyJoinedIds.contains(appointment.getId());

            if (!alreadyJoined && appointment.getCurrentParticipants() < appointment.getMaxCapacity()) {
                AppointmentClient ac = AppointmentClient.builder()
                        .appointment(appointment)
                        .client(clientProfile)
                        .paymentMethod(PaymentMethod.FIXED_CLASS_MONTHLY)
                        .build();
                appointmentClientRepository.save(ac);

                appointment.setCurrentParticipants(appointment.getCurrentParticipants() + 1);
                if (appointment.getStatus() == AppointmentStatus.AVAILABLE) {
                    appointment.setStatus(AppointmentStatus.CONFIRMED);
                }
                appointmentRepository.save(appointment);
                sessionsBooked++;
            }
        }

        return sessionsBooked;
    }

    /**
     * Cancela las sesiones futuras de una inscripción.
     * Remueve al cliente de los appointments futuros que pagó como clase fija.
     *
     * Busca por: paymentMethod == FIXED_CLASS_MONTHLY + fecha dentro del periodo
     * de la inscripción + fecha futura. No depende solo de fixedClassEnrollmentId
     * porque los appointments preexistentes (join) no lo tienen seteado.
     */
    private int cancelFutureSessions(FixedClassEnrollment enrollment) {
        ClientProfile clientProfile = findClientProfile(enrollment.getClient());
        LocalDate today = LocalDate.now();
        int cancelled = 0;

        // Fix Problem #10 (Round 3): scope query to future dates + company to avoid loading all-time history.
        // Previously: findByClientIdAndPaymentMethod loaded ALL fixed-class rows for the client across all time.
        // New query: only future appointments for this company — 1 DB filter instead of Java filter on large list.
        Long companyId = enrollment.getCompany() != null ? enrollment.getCompany().getId() : null;
        List<AppointmentClient> participations = (companyId != null)
                ? appointmentClientRepository.findFutureByClientIdAndPaymentMethodAndCompanyId(
                        clientProfile.getId(), PaymentMethod.FIXED_CLASS_MONTHLY, today, companyId)
                : appointmentClientRepository.findByClientIdAndPaymentMethod(
                        clientProfile.getId(), PaymentMethod.FIXED_CLASS_MONTHLY);

        ScheduleSet ss = enrollment.getScheduleSet();

        for (AppointmentClient ac : participations) {
            Appointment apt = ac.getAppointment();
            if (apt.getDate() == null || !apt.getDate().isAfter(today)) continue;

            boolean matchByEnrollmentId = apt.getFixedClassEnrollmentId() != null
                    && apt.getFixedClassEnrollmentId().equals(enrollment.getId());

            boolean matchByPeriodAndScheduleSet = !matchByEnrollmentId
                    && ss != null
                    && apt.getDate().compareTo(enrollment.getPeriodStart()) >= 0
                    && apt.getDate().compareTo(enrollment.getPeriodEnd()) <= 0
                    && belongsToScheduleSet(apt, ss);

            if (matchByEnrollmentId || matchByPeriodAndScheduleSet) {
                appointmentClientRepository.delete(ac);
                apt.setCurrentParticipants(Math.max(0, apt.getCurrentParticipants() - 1));
                if (apt.getCurrentParticipants() == 0) {
                    apt.setStatus(AppointmentStatus.AVAILABLE);
                }
                appointmentRepository.save(apt);
                cancelled++;
            }
        }
        return cancelled;
    }

    /**
     * Verifica si un appointment pertenece a un ScheduleSet comparando
     * profesional, día de semana y horarios con los bloques del set.
     */
    private boolean belongsToScheduleSet(Appointment apt, ScheduleSet ss) {
        if (apt.getProfessional() == null || apt.getStartTime() == null || apt.getEndTime() == null) return false;
        List<ProfessionalSchedule> blocks = professionalScheduleRepository.findByScheduleSet(ss);
        DayOfWeek dow = apt.getDate().getDayOfWeek();
        Weekday weekday = Weekday.fromDayNumber(dow.getValue());

        for (ProfessionalSchedule block : blocks) {
            if (block.getWeekday() == weekday
                    && Boolean.TRUE.equals(block.getIsActive())
                    && block.getProfessional().getId().equals(apt.getProfessional().getId())
                    && block.getStartTime().equals(apt.getStartTime())
                    && block.getEndTime().equals(apt.getEndTime())) {
                return true;
            }
        }
        return false;
    }

    // ==================== HELPERS ====================

    private LocalDate calculatePeriodStart(ScheduleSet ss) {
        if (ss.getFixedClassPeriodStartMode() == FixedClassPeriodStartMode.FROM_FIRST_OF_MONTH) {
            LocalDate now = LocalDate.now();
            if (now.getDayOfMonth() == 1) return now;
            return now.plusMonths(1).withDayOfMonth(1);
        }
        return LocalDate.now();
    }

    private BigDecimal calculateAmount(ScheduleSet ss, LocalDate periodStart, LocalDate periodEnd, boolean isTrial) {
        if (isTrial) return BigDecimal.ZERO;

        BigDecimal monthlyPrice = ss.getFixedClassMonthlyPrice();
        if (monthlyPrice == null) return BigDecimal.ZERO;

        if (Boolean.TRUE.equals(ss.getFixedClassProratedLateJoin())
                && ss.getFixedClassPeriodStartMode() == FixedClassPeriodStartMode.FROM_ENROLLMENT_DATE) {
            LocalDate firstOfMonth = periodStart.withDayOfMonth(1);
            LocalDate endOfMonth = firstOfMonth.plusMonths(1).minusDays(1);
            int totalDaysInMonth = endOfMonth.getDayOfMonth();
            int remainingDays = (int) (endOfMonth.toEpochDay() - periodStart.toEpochDay()) + 1;

            return monthlyPrice
                    .multiply(BigDecimal.valueOf(remainingDays))
                    .divide(BigDecimal.valueOf(totalDaysInMonth), 2, RoundingMode.CEILING);
        }

        return monthlyPrice;
    }

    private void validateTrialEligibility(UserAccount client, ScheduleSet ss) {
        if (!Boolean.TRUE.equals(ss.getFixedClassTrialEnabled())) {
            throw new BadRequestException("Esta clase no ofrece clase de prueba");
        }

        Long serviceId = findServiceIdFromScheduleSet(ss);
        if (serviceId != null) {
            boolean used = trialClassRecordRepository.hasUsedTrialThisYear(
                    client.getId(), ss.getCompany().getId(), serviceId, LocalDate.now().getYear());
            if (used) {
                throw new BadRequestException("Ya usaste tu clase de prueba para este servicio este año");
            }
        }
    }

    private void registerTrialUsage(UserAccount client, ScheduleSet ss) {
        Long serviceId = findServiceIdFromScheduleSet(ss);
        if (serviceId == null) return;

        Service service = new Service();
        service.setId(serviceId);

        TrialClassRecord record = TrialClassRecord.builder()
                .client(client)
                .company(ss.getCompany())
                .service(service)
                .build();
        trialClassRecordRepository.save(record);
    }

    /**
     * Obtiene el serviceId del ScheduleSet a partir de los servicios activos del profesional.
     * Asume que el primer profesional del ScheduleSet atiende el servicio de la clase.
     */
    private Long findServiceIdFromScheduleSet(ScheduleSet ss) {
        List<ProfessionalSchedule> blocks = professionalScheduleRepository.findByScheduleSet(ss);
        if (blocks.isEmpty()) return null;

        ProfessionalProfile professional = blocks.get(0).getProfessional();
        List<ProfessionalService> services = professionalServiceRepository
                .findByProfessionalAndIsActive(professional, true);

        return services.isEmpty() ? null : services.get(0).getService().getId();
    }

    /**
     * Expande un ScheduleSet en slots concretos (fecha + hora) para un periodo.
     */
    private List<SessionSlot> expandScheduleToSlots(List<ProfessionalSchedule> blocks, ScheduleSet ss,
                                                     LocalDate from, LocalDate to) {
        List<SessionSlot> slots = new ArrayList<>();
        LocalDate current = from;

        while (!current.isAfter(to)) {
            DayOfWeek dow = current.getDayOfWeek();
            Weekday weekday = Weekday.fromDayNumber(dow.getValue());

            for (ProfessionalSchedule block : blocks) {
                if (block.getWeekday() == weekday && Boolean.TRUE.equals(block.getIsActive())) {
                    if (ss.getValidFrom() != null && current.isBefore(ss.getValidFrom())) continue;
                    if (ss.getValidUntil() != null && current.isAfter(ss.getValidUntil())) continue;

                    slots.add(new SessionSlot(current, block));
                }
            }
            current = current.plusDays(1);
        }
        return slots;
    }

    private Appointment findOrCreateAppointment(SessionSlot slot, ScheduleSet ss, FixedClassEnrollment enrollment) {
        ProfessionalSchedule block = slot.block();
        LocalDate date = slot.date();

        List<Appointment> existing = appointmentRepository.findByProfessionalAndDate(
                block.getProfessional(), date);

        for (Appointment apt : existing) {
            if (apt.getStartTime().equals(block.getStartTime())
                    && apt.getEndTime().equals(block.getEndTime())
                    && !apt.getStatus().isFinalState()) {
                return apt;
            }
        }

        Appointment newApt = Appointment.builder()
                .company(ss.getCompany())
                .professional(block.getProfessional())
                .date(date)
                .startTime(block.getStartTime())
                .endTime(block.getEndTime())
                .status(AppointmentStatus.AVAILABLE)
                .modality(AppointmentModality.IN_PERSON)
                .maxCapacity(ss.getFixedClassMaxCapacity() != null ? ss.getFixedClassMaxCapacity() : 1)
                .currentParticipants(0)
                .createdByRole(com.vinda.vinda.model.enums.AppointmentActor.OWNER) // refactor 2026-04-27 Fase 7
                .paymentMethod(PaymentMethod.FIXED_CLASS_MONTHLY)
                .fixedClassEnrollmentId(enrollment.getId())
                .isActive(true)
                .build();

        if (block.getBranch() != null) newApt.setBranch(block.getBranch());
        if (block.getRoom() != null) newApt.setRoom(block.getRoom());

        return appointmentRepository.save(newApt);
    }

    private ClientProfile findClientProfile(UserAccount user) {
        return clientProfileRepository.findByUserAccount(user)
                .orElseThrow(() -> new BadRequestException("No se encontró el perfil de cliente"));
    }

    private record SessionSlot(LocalDate date, ProfessionalSchedule block) {}
}
