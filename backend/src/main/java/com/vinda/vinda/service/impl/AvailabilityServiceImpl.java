package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.schedule.AvailableSlotDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ScheduleException;
import com.vinda.vinda.model.entity.ServiceScheduleRule;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.ScheduleExceptionType;
import com.vinda.vinda.model.value.TimeRange;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.GoogleCalendarTokenRepository;
import com.vinda.vinda.repository.ProfessionalScheduleRepository;
import com.vinda.vinda.repository.ProfessionalServiceRepository;
import com.vinda.vinda.repository.ScheduleExceptionRepository;
import com.vinda.vinda.repository.ServiceScheduleRuleRepository;
import com.vinda.vinda.service.AvailabilityService;
import com.vinda.vinda.service.GoogleCalendarService;
import com.vinda.vinda.service.ProfessionalAbsenceService;
import com.vinda.vinda.service.schedule.ScheduleExceptionRecurrenceHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Implementación del servicio de disponibilidad.
 *
 * Patrón Template Method: {@link #buildAvailableRanges} centraliza los pasos 1-6
 * (horario base → excepciones → sustracción de bloqueados → sustracción de appointments)
 * que son idénticos para todos los métodos públicos de cálculo de slots.
 * Cada método público implementa únicamente el paso 7 (generación de slots)
 * según su criterio específico (duración fija vs. duración por servicio).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AvailabilityServiceImpl implements AvailabilityService {

    private final ProfessionalScheduleRepository scheduleRepository;
    private final ScheduleExceptionRepository exceptionRepository;
    private final AppointmentRepository appointmentRepository;
    private final ProfessionalAbsenceService professionalAbsenceService;
    // Optional: null when Google Calendar integration is not configured (no credentials set).
    // Injected as @Autowired(required=false) via setter to avoid circular dependencies
    // and to allow the service to function even without the GCal bean available in tests.
    private final GoogleCalendarService googleCalendarService;
    private final GoogleCalendarTokenRepository googleCalendarTokenRepository;
    // Granular schedule rules (Step 1.5) — injected for per-service time restriction intersection.
    // Feature-flagged: only active when vinda.features.granular-dynamic-slots=true (env var).
    // Default true for V1.0-Laura: Laura needs this enabled at first deploy (CEO directive 2026-05-17).
    private final ServiceScheduleRuleRepository serviceScheduleRuleRepository;

    // FIX 3 (2026-05-17): resuelve ProfessionalService a partir de (professionalId, serviceId)
    // para propagar el professionalServiceId al Paso 1.5 desde métodos que reciben Service (no ProfessionalService).
    // Sin esta resolución, applyServiceScheduleRules recibe null → feature dead code en el flow dinámico real.
    private final ProfessionalServiceRepository professionalServiceRepository;

    // Wave SD-AVAIL (2026-05-27): resuelve la duración efectiva del slot per-rule para que
    // generateDynamicSlots* aplique el slotDurationOverrideMinutes en lugar del durationMinutes global.
    // Sin este inject, generateDynamicSlots siempre usaba service.getDurationMinutes() ignorando
    // el override configurado por el owner (Q5=A BLOCKING gap confirmado por R-phase Wave SD-BE).
    private final com.vinda.vinda.service.DynamicSlotsService dynamicSlotsService;

    /**
     * Feature flag: enables Paso 1.5 (service schedule rule intersection) in buildAvailableRanges.
     * Default true — V1.0-Laura mandatory (CEO directive "no hardcodeo", 2026-05-17).
     * Override via env var GRANULAR_DYNAMIC_SLOTS_ENABLED=false for emergency disable without redeploy.
     * application.properties sets this via: vinda.features.granular-dynamic-slots=${GRANULAR_DYNAMIC_SLOTS_ENABLED:true}
     */
    @Value("${vinda.features.granular-dynamic-slots:true}")
    private boolean granularDynamicSlotsEnabled;

    // ── Constantes de filtrado de appointments ────────────────────────────────

    /** Appointments que bloquean disponibilidad en la consulta pública (todos los no-cancelados). */
    private static final Set<AppointmentStatus> ALL_ACTIVE_STATUSES =
            EnumSet.complementOf(EnumSet.of(AppointmentStatus.CANCELLED));

    /**
     * Appointments que bloquean el cálculo de disponibilidad en el endpoint /slots.
     *
     * H5 fix (2026-05-30): excluye AVAILABLE de los bloqueadores para el endpoint público
     * GET /professionals/{id}/availability/slots. Un appointment AVAILABLE es un slot
     * pre-generado que el cliente puede reservar — no representa tiempo "ocupado" en el
     * horario base del profesional. Incluirlo en los bloqueadores hacía que /slots devolviera
     * [] cuando el profesional tenía AVAILABLE cubriendo todo su horario, aunque esos slots
     * estuviesen disponibles para reservar.
     *
     * Los CONFIRMED y PENDING_APPROVAL sí bloquean (el horario está genuinamente ocupado).
     * AVAILABLE no bloquea porque /appointments/available es el endpoint correcto para
     * listar esos slots; /slots muestra la disponibilidad base del horario configurado.
     *
     * Seguridad de doble-booking: no hay riesgo — /slots es solo lectura de disponibilidad.
     * La prevención de doble-booking ocurre en AppointmentService.joinAppointment (lock
     * optimista sobre Appointment.currentParticipants) y en CONFIRMED_STATUSES (modo dinámico).
     */
    private static final Set<AppointmentStatus> SCHEDULE_BASED_STATUSES =
            EnumSet.of(AppointmentStatus.CONFIRMED, AppointmentStatus.PENDING_APPROVAL);

    /**
     * Appointments que bloquean slots en el modo dinámico (confirmados/pendientes de aprobación).
     *
     * FIX B6 (2026-05-16): incluye AVAILABLE defensivamente. Si por bug, transición o migración
     * un profesional dinámico queda con appointments AVAILABLE viejos en BD, el modo dinámico
     * los toma como ocupados — evita doble reserva del mismo slot (clásico residual + dinámico
     * on-demand). Sin AVAILABLE acá el dinámico ignoraría esos slots residuales y crearía un
     * appointment en colisión con el AVAILABLE existente.
     */
    private static final Set<AppointmentStatus> CONFIRMED_STATUSES =
            EnumSet.of(AppointmentStatus.CONFIRMED,
                       AppointmentStatus.PENDING_APPROVAL,
                       AppointmentStatus.AVAILABLE);

    // ── API pública ───────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<AvailableSlotDTO> getAvailableSlots(ProfessionalProfile professional,
                                                    LocalDate date,
                                                    Integer slotMinutes) {
        log.debug("Calculating available slots for professional {} on date {}",
                  professional.getId(), date);

        // null: getAvailableSlots no tiene contexto de servicio específico → sin filtro granular (backward compat)
        // H5 fix (2026-05-30): usa SCHEDULE_BASED_STATUSES (excluye AVAILABLE) para que los
        // slots pre-generados como AVAILABLE no bloqueen la vista de disponibilidad base.
        List<TimeRange> availableRanges = buildAvailableRanges(professional, date, SCHEDULE_BASED_STATUSES, null);

        List<AvailableSlotDTO> slots = new ArrayList<>();
        for (TimeRange range : availableRanges) {
            slots.addAll(generateFixedSlots(range, slotMinutes));
        }

        slots.sort(Comparator.comparing(AvailableSlotDTO::getStartTime));

        log.debug("Found {} available slots for professional {} on date {}",
                  slots.size(), professional.getId(), date);
        return slots;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isSlotAvailable(ProfessionalProfile professional,
                                   LocalDate date,
                                   LocalTime startTime,
                                   LocalTime endTime) {
        List<AvailableSlotDTO> availableSlots = getAvailableSlots(
                professional, date,
                (int) java.time.Duration.between(startTime, endTime).toMinutes()
        );
        return availableSlots.stream().anyMatch(slot ->
                !startTime.isBefore(slot.getStartTime()) &&
                !endTime.isAfter(slot.getEndTime())
        );
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, List<AvailableSlotDTO>> getDynamicAvailabilitySlotsForMultipleServices(
            ProfessionalProfile professional,
            LocalDate date,
            List<com.vinda.vinda.model.entity.Service> services) {

        log.debug("Calculating dynamic availability for {} services on date {}",
                  services.size(), date);

        // GAP 1 FIX (2026-05-17): cada servicio puede tener reglas de horario distintas
        // (caso Laura: 3 servicios con configuraciones lun-mié / jue-vie / lun-vie).
        // Calcular rangos disponibles POR servicio, resolviendo el professionalServiceId
        // de cada uno para que applyServiceScheduleRules aplique la semántica B correctamente.
        // Antes de este fix, se calculaba una sola vez con null → Paso 1.5 era dead code
        // para esta ruta, y los 3 servicios de Laura obtenían el mismo rango sin restricción.
        // Backward compat garantizado: si resolveProServiceId retorna null (ProfessionalService
        // no existe o inactivo) → buildAvailableRanges llama applyServiceScheduleRules con null
        // → early return → rangos sin modificar (comportamiento previo).
        // Wave SD-AVAIL (2026-05-27): calcular weekday una sola vez (mismo date para todos los servicios)
        com.vinda.vinda.model.enums.Weekday weekday =
                com.vinda.vinda.model.enums.Weekday.fromDayNumber(date.getDayOfWeek().getValue());

        Map<Long, List<AvailableSlotDTO>> resultMap = new HashMap<>();
        for (com.vinda.vinda.model.entity.Service service : services) {
            // Resolver ID para este servicio (puede diferir por servicio — caso Laura)
            Long professionalServiceId = resolveProServiceId(professional.getId(), service.getId());
            List<TimeRange> availableRanges = buildAvailableRanges(
                    professional, date, CONFIRMED_STATUSES, professionalServiceId);
            // SD-AVAIL fix: resolver duración efectiva per-rule (Q5=A) antes de generar slots
            int effectiveDuration = resolveEffectiveDurationForDay(professionalServiceId, weekday, service);
            resultMap.put(service.getId(), generateDynamicSlots(availableRanges, service, effectiveDuration));
        }
        return resultMap;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AvailableSlotDTO> getDynamicAvailabilitySlotsForService(
            ProfessionalProfile professional,
            LocalDate date,
            com.vinda.vinda.model.entity.Service service) {

        log.debug("Calculating dynamic availability for service {} (duration: {} min) on date {}",
                  service.getId(), service.getDurationMinutes(), date);

        // GAP 1 FIX (2026-05-17): resolver professionalServiceId para propagar al Paso 1.5.
        // Mismo patrón que getDynamicSlotsWithBuffer (Agent 6 fix) pero para esta ruta legacy.
        // Antes de este fix pasaba null → applyServiceScheduleRules hacía early return →
        // semántica B nunca se aplicaba en esta ruta (dead code granular para single-service legacy).
        // Backward compat: null retornado por resolveProServiceId → sin efecto en Paso 1.5.
        Long professionalServiceId = resolveProServiceId(professional.getId(), service.getId());
        List<TimeRange> availableRanges = buildAvailableRanges(
                professional, date, CONFIRMED_STATUSES, professionalServiceId);
        // SD-AVAIL fix: resolver duración efectiva per-rule (Q5=A) antes de generar slots
        com.vinda.vinda.model.enums.Weekday weekday =
                com.vinda.vinda.model.enums.Weekday.fromDayNumber(date.getDayOfWeek().getValue());
        int effectiveDuration = resolveEffectiveDurationForDay(professionalServiceId, weekday, service);
        List<AvailableSlotDTO> slots = generateDynamicSlots(availableRanges, service, effectiveDuration);

        log.debug("Found {} available slots for service {} on date {}",
                  slots.size(), service.getId(), date);
        return slots;
    }

    // ── Template Method: pasos compartidos 1-6 ────────────────────────────────

    /**
     * Calcula los rangos de tiempo disponibles para un profesional en una fecha,
     * restando bloques de horario y appointments activos según {@code blockedStatuses}.
     *
     * Pasos:
     * 1. Horarios base del profesional para el día de la semana.
     * 2. Excepciones de horario (EXTRA_OPEN y BLOCKED).
     * 3. Combinar horarios base + extra slots → rangos iniciales.
     * 1.5. Intersecar con ServiceScheduleRules del servicio (si hay reglas + feature flag activo).
     *      ORDEN CRÍTICO: después de Paso 3 (tenemos rangos disponibles) y antes de Paso 4
     *      (restar BLOCKED). Si se invierte, la intersección operaría sobre rangos ya recortados
     *      por bloqueos específicos y podría ampliar disponibilidad incorrectamente.
     * 4. Restar BLOCKED exceptions.
     * 5. Obtener appointments con status en {@code blockedStatuses}.
     * 6. Restar appointments.
     *
     * @param blockedStatuses      statuses de appointment que deben restarse como ocupados
     * @param professionalServiceId ID del ProfessionalService para aplicar reglas granulares,
     *                             o null para omitir la intersección (backward compat)
     * @return lista de rangos disponibles (puede estar vacía)
     */
    private List<TimeRange> buildAvailableRanges(ProfessionalProfile professional,
                                                  LocalDate date,
                                                  Set<AppointmentStatus> blockedStatuses,
                                                  @Nullable Long professionalServiceId) {
        // Paso 1: horarios base para el día de la semana
        DayOfWeek dayOfWeek = date.getDayOfWeek();
        com.vinda.vinda.model.enums.Weekday weekday =
                com.vinda.vinda.model.enums.Weekday.fromDayNumber(dayOfWeek.getValue());

        List<com.vinda.vinda.model.entity.ProfessionalSchedule> baseSchedules =
                scheduleRepository.findByProfessionalAndWeekdayAndIsActive(professional, weekday, true);

        if (baseSchedules.isEmpty()) {
            log.debug("No base schedules found for professional {} on {}", professional.getId(), weekday);
            return new ArrayList<>();
        }

        // Paso 2: excepciones de horario (incluye recurrentes que apliquen en `date`).
        // 2026-05-16 (GAP MEDIO #8c): findApplicableOnDate amplía el pre-filtro de BD para incluir
        // recurrentes activas; el helper aplica el patrón fino (weekday/dayOfMonth/biweekly).
        // Back-compat: recurrenceType NULL en BD se trata como NONE → comportamiento previo.
        List<ScheduleException> exceptions = exceptionRepository
                .findApplicableOnDate(professional, date).stream()
                .filter(e -> ScheduleExceptionRecurrenceHelper.appliesOnDate(e, date))
                .collect(Collectors.toList());

        List<ScheduleException> extraSlots = exceptions.stream()
                .filter(e -> e.getType() == ScheduleExceptionType.EXTRA_OPEN)
                .collect(Collectors.toList());

        List<ScheduleException> blockedSlots = exceptions.stream()
                .filter(e -> e.getType() == ScheduleExceptionType.BLOCKED)
                .collect(Collectors.toList());

        // Paso 3: combinar horarios base + extras
        // Guard: saltear registros con rango inválido (startTime >= endTime) para no romper
        // con datos degenerados provenientes de la BD, preservando el comportamiento previo.
        List<TimeRange> availableRanges = new ArrayList<>();
        for (com.vinda.vinda.model.entity.ProfessionalSchedule schedule : baseSchedules) {
            if (isValidRange(schedule.getStartTime(), schedule.getEndTime())) {
                availableRanges.add(new TimeRange(schedule.getStartTime(), schedule.getEndTime()));
            }
        }
        for (ScheduleException extra : extraSlots) {
            if (isValidRange(extra.getStartTime(), extra.getEndTime())) {
                availableRanges.add(new TimeRange(extra.getStartTime(), extra.getEndTime()));
            }
        }

        // Paso 1.5: intersecar con reglas de horario por servicio (granular dynamic slots).
        // ORDEN: después de construir los rangos disponibles (Paso 3) y antes de restar
        // BLOCKED (Paso 4) — ver Javadoc del método para razón del orden crítico.
        // Si professionalServiceId es null O el feature flag está desactivado → sin efecto
        // (backward compat: profesionales sin reglas configuradas ven el comportamiento actual).
        availableRanges = applyServiceScheduleRules(availableRanges, professionalServiceId, weekday);

        // Paso 4: restar excepciones bloqueadas
        for (ScheduleException blocked : blockedSlots) {
            if (isValidRange(blocked.getStartTime(), blocked.getEndTime())) {
                availableRanges = subtractTimeRange(
                        availableRanges, new TimeRange(blocked.getStartTime(), blocked.getEndTime()));
            }
        }

        // Paso 5 y 6: restar appointments ocupados
        List<Appointment> blockedAppointments = appointmentRepository
                .findByProfessionalAndDate(professional, date).stream()
                .filter(apt -> blockedStatuses.contains(apt.getStatus()))
                .collect(Collectors.toList());

        for (Appointment appointment : blockedAppointments) {
            if (isValidRange(appointment.getStartTime(), appointment.getEndTime())) {
                availableRanges = subtractTimeRange(
                        availableRanges, new TimeRange(appointment.getStartTime(), appointment.getEndTime()));
            }
        }

        // Paso 7: restar ausencias aprobadas del profesional (D1)
        List<TimeRange> absenceRanges = professionalAbsenceService.getAbsenceBlockedRanges(professional, date);
        for (TimeRange absenceRange : absenceRanges) {
            availableRanges = subtractTimeRange(availableRanges, absenceRange);
        }

        // Paso 8: restar eventos de Google Calendar del profesional (si tiene GCal conectado).
        // Conflict handling = BLOCK: any GCal event overlap removes the slot entirely.
        // Graceful degradation: if GCal API is down, fetchBusyRanges() returns empty list
        // and slot generation continues normally — professional is not penalized (review_criteria).
        availableRanges = subtractGCalEvents(professional, date, availableRanges);

        return availableRanges;
    }

    // ── Paso 1.5: intersección con reglas de horario por servicio ────────────────

    /**
     * Aplica las reglas de horario por servicio (ServiceScheduleRule) como intersección
     * sobre los rangos disponibles calculados en el Paso 3.
     *
     * Semántica B (restrictiva auto — CEO voto Q-SEMÁNTICA=B, 2026-05-17):
     *   - Si el ProfessionalService NO tiene NINGUNA regla activa en ningún día:
     *     → backward compat total: rangos sin cambio (Marta y Carla nunca pierden disponibilidad).
     *   - Si el ProfessionalService TIENE al menos 1 regla activa (en cualquier día):
     *     → semántica restrictiva: días sin reglas para este servicio = BLOQUEADOS (lista vacía).
     *     → días con reglas: rangos intersecados con los rangos de las reglas activas.
     *
     * Niveles de early-return (backward compat garantizada):
     * 1. Si {@code professionalServiceId} es null → sin efecto.
     * 2. Si el feature flag {@code granularDynamicSlotsEnabled} es false → sin efecto.
     * 3. Si el ProfessionalService no tiene NINGUNA regla activa → sin efecto (backward compat).
     *
     * @param weekday día de la semana ya calculado en Paso 1 del template method
     */
    private List<TimeRange> applyServiceScheduleRules(
            List<TimeRange> availableRanges,
            @Nullable Long professionalServiceId,
            com.vinda.vinda.model.enums.Weekday weekday) {

        if (professionalServiceId == null || !granularDynamicSlotsEnabled) {
            // Backward compat: sin serviceId o feature flag desactivado → rangos sin cambio
            return availableRanges;
        }

        // Semántica B — verificación en dos pasos:
        // Paso A: ¿tiene el servicio ALGUNA regla activa en algún día?
        // Si no tiene ninguna → backward compat (Marta y Carla, sin configuración = horario completo).
        // Si tiene al menos una → semántica restrictiva: días sin reglas = BLOQUEADOS.
        // RAZÓN: evitar que un servicio recién configurado bloquee días antes de que el owner
        // termine de configurar todos los días → el owner primero crea reglas, luego las activa.
        // El invariante "0 reglas = sin restricción" es el backward compat core (CEO Q3=A: 2026-05-17).
        boolean hasAnyRule = serviceScheduleRuleRepository
                .existsByProfessionalService_IdAndActiveTrue(professionalServiceId);

        if (!hasAnyRule) {
            // Backward compat invariant: sin reglas configuradas → horario completo del profesional
            log.debug("ProfessionalService={} has no active rules → backward compat (no restriction).",
                      professionalServiceId);
            return availableRanges;
        }

        // Paso B: tiene al menos 1 regla → semántica restrictiva.
        // Buscar reglas para este día específico.
        List<ServiceScheduleRule> rulesForDay = serviceScheduleRuleRepository
                .findByProfessionalService_IdAndWeekdayAndActiveTrue(professionalServiceId, weekday);

        if (rulesForDay.isEmpty()) {
            // Semántica B: tiene reglas en otros días pero NO en este día → servicio BLOQUEADO hoy.
            // Caso Laura: Consulta inicial tiene reglas lun-mié → viernes = 0 slots para Consulta inicial.
            log.debug("ProfessionalService={} has rules (in other days) but none for {}. " +
                      "Semántica B: day BLOCKED for this service.", professionalServiceId, weekday);
            return new ArrayList<>();
        }

        log.debug("Applying {} ServiceScheduleRules for professionalServiceId={} on {}",
                  rulesForDay.size(), professionalServiceId, weekday);
        return intersectWithServiceRules(availableRanges, rulesForDay);
    }

    /**
     * Interseca los rangos disponibles con las reglas de horario del servicio.
     *
     * Para cada regla que tenga rango definido (startTime/endTime non-null), calcula la
     * intersección con cada rango disponible. Si la regla es "todo el día" (null/null),
     * no restringe nada — el rango disponible pasa sin cambio.
     *
     * Las intersecciones de todas las reglas se unen y se fusionan (mergeOverlapping)
     * para eliminar duplicados cuando hay múltiples reglas para el mismo día.
     *
     * Ejemplo (caso Laura):
     *   disponible: [09:00-18:00]
     *   regla: [10:00-12:00]
     *   resultado: [10:00-12:00]
     *
     * Ejemplo multi-regla:
     *   disponible: [09:00-18:00]
     *   regla 1: [10:00-12:00], regla 2: [15:00-17:00]
     *   resultado: [10:00-12:00, 15:00-17:00]
     */
    private List<TimeRange> intersectWithServiceRules(
            List<TimeRange> availableRanges,
            List<ServiceScheduleRule> rules) {

        List<TimeRange> intersected = new ArrayList<>();

        for (ServiceScheduleRule rule : rules) {
            if (!rule.hasTimeRange()) {
                // Regla "todo el día" (null/null) → no restringe → pasar todos los rangos disponibles
                intersected.addAll(availableRanges);
                continue;
            }

            // Regla con rango: intersecar cada rango disponible con el rango de la regla
            TimeRange ruleRange = new TimeRange(rule.getStartTime(), rule.getEndTime());
            for (TimeRange available : availableRanges) {
                available.intersect(ruleRange).ifPresent(intersected::add);
            }
        }

        if (intersected.isEmpty()) {
            return new ArrayList<>();
        }

        // Fusionar rangos solapados/adyacentes para evitar duplicados cuando hay múltiples reglas
        return TimeRange.mergeOverlapping(intersected);
    }

    /**
     * Subtracts Google Calendar busy ranges from the available slots.
     *
     * Looks up all GCal tokens for this professional (one per connected company) and fetches
     * events for each. This avoids requiring companyId to propagate through the entire
     * availability call chain — the token rows themselves carry the company context (R-04).
     *
     * Conflict handling = BLOCK: any GCal event overlap removes that slot entirely.
     *
     * Graceful degradation: any exception returns the unmodified availableRanges so that
     * a GCal failure never blocks slot generation for the professional (review_criteria).
     */
    private List<TimeRange> subtractGCalEvents(ProfessionalProfile professional,
                                                LocalDate date,
                                                List<TimeRange> availableRanges) {
        List<TimeRange> gcalRanges = new ArrayList<>();
        try {
            // Load GCal tokens for this professional across all their companies.
            // Uses DB-level filtering (findAllByProfessional_Id) — never loads all tokens in the system.
            // R-04: each returned token carries its company_id so data is still company-scoped.
            var tokens = googleCalendarTokenRepository.findAllByProfessional_Id(professional.getId());

            if (tokens.isEmpty()) {
                // Fast path: most professionals will not have GCal connected
                return availableRanges;
            }

            for (var token : tokens) {
                // fetchBusyRanges() is already fail-safe and never throws (see service contract)
                List<TimeRange> ranges = googleCalendarService.fetchBusyRanges(
                        professional.getId(),
                        token.getCompany().getId(),
                        date
                );
                gcalRanges.addAll(ranges);
            }
        } catch (Exception e) {
            // Outer guard: if even the token lookup fails, degrade gracefully
            log.warn("GCal subtractGCalEvents unexpected error for professional={} date={}: {}. " +
                    "Slots generated without GCal exclusion.", professional.getId(), date, e.getMessage());
            return availableRanges;
        }

        // Subtract each GCal busy range from available slots (BLOCK conflict handling)
        List<TimeRange> result = availableRanges;
        for (TimeRange gcalRange : gcalRanges) {
            result = subtractTimeRange(result, gcalRange);
        }
        return result;
    }

    // ── Generadores de slots (paso 7 específico de cada método) ───────────────

    /**
     * Genera slots de duración fija desde un rango de tiempo.
     * Usado por {@link #getAvailableSlots}.
     */
    private List<AvailableSlotDTO> generateFixedSlots(TimeRange range, int slotMinutes) {
        List<AvailableSlotDTO> slots = new ArrayList<>();
        LocalTime current = range.start();

        while (!current.plusMinutes(slotMinutes).isAfter(range.end())) {
            LocalTime slotEnd = current.plusMinutes(slotMinutes);
            slots.add(AvailableSlotDTO.builder()
                    .startTime(current)
                    .endTime(slotEnd)
                    .build());
            current = slotEnd;
        }

        return slots;
    }

    /**
     * Genera slots dinámicos para un servicio específico desde una lista de rangos disponibles.
     * Usado por {@link #getDynamicAvailabilitySlotsForService} y la versión multi-servicio.
     *
     * Wave SD-AVAIL (2026-05-27): recibe la duración efectiva pre-resuelta por
     * {@link #resolveEffectiveDurationForDay} en lugar de usar service.getDurationMinutes() directamente.
     * Esto permite que el override per-rule (Q5=A) se aplique en la generación de slots.
     * Backward compat: si no hay override, effectiveDurationMinutes == service.getDurationMinutes().
     */
    private List<AvailableSlotDTO> generateDynamicSlots(List<TimeRange> availableRanges,
                                                         com.vinda.vinda.model.entity.Service service,
                                                         int effectiveDurationMinutes) {
        // Guard: duración degenerada devolvería infinite loop (R-phase Hallazgo 5, 2026-05-26)
        int duration = Math.max(1, effectiveDurationMinutes);
        List<AvailableSlotDTO> slots = new ArrayList<>();

        for (TimeRange range : availableRanges) {
            LocalTime current = range.start();
            while (!current.plusMinutes(duration).isAfter(range.end())) {
                LocalTime slotEnd = current.plusMinutes(duration);
                slots.add(AvailableSlotDTO.builder()
                        .startTime(current)
                        .endTime(slotEnd)
                        .serviceId(service.getId())
                        .serviceName(service.getName())
                        .build());
                current = slotEnd;
            }
        }

        slots.sort(Comparator.comparing(AvailableSlotDTO::getStartTime));
        return slots;
    }

    // ── Operaciones sobre rangos ──────────────────────────────────────────────

    /**
     * Indica si un par start/end forma un rango válido (ambos non-null y end estrictamente después de start).
     * Usado como guard para no crear TimeRange con datos degenerados de la BD.
     */
    private static boolean isValidRange(LocalTime start, LocalTime end) {
        return start != null && end != null && end.isAfter(start);
    }

    /**
     * Resta {@code toSubtract} de cada rango en {@code ranges}.
     * Devuelve los fragmentos resultantes (puede dividir un rango en dos).
     */
    private List<TimeRange> subtractTimeRange(List<TimeRange> ranges, TimeRange toSubtract) {
        List<TimeRange> result = new ArrayList<>();

        for (TimeRange range : ranges) {
            // Sin solapamiento: el rango no se ve afectado
            if (!range.start().isBefore(toSubtract.end()) ||
                !range.end().isAfter(toSubtract.start())) {
                result.add(range);
                continue;
            }

            // Parte izquierda (antes del bloqueo)
            if (range.start().isBefore(toSubtract.start())) {
                result.add(new TimeRange(range.start(), toSubtract.start()));
            }

            // Parte derecha (después del bloqueo)
            if (range.end().isAfter(toSubtract.end())) {
                result.add(new TimeRange(toSubtract.end(), range.end()));
            }
        }

        return result;
    }

    // ── Slots dinámicos con buffer ────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<AvailableSlotDTO> getDynamicSlotsWithBuffer(
            ProfessionalProfile professional,
            LocalDate date,
            com.vinda.vinda.model.entity.Service service,
            int bufferMinutes) {

        // FIX 3 (2026-05-17): resolver el professionalServiceId desde (professionalId, serviceId)
        // para propagar el ID al Paso 1.5. Sin esta resolución, el Paso 1.5 recibía null siempre
        // → la feature granular de slots era dead code en el flow de booking dinámico real (Laura).
        // Fallback graceful: si el ProfessionalService no existe (legacy / error) → null → backward compat.
        Long professionalServiceId = resolveProServiceId(professional.getId(), service.getId());

        List<TimeRange> availableRanges = buildAvailableRangesWithBuffer(
                professional, date, CONFIRMED_STATUSES, bufferMinutes, professionalServiceId);

        // SD-AVAIL fix: resolver duración efectiva per-rule (Q5=A) antes de generar slots
        com.vinda.vinda.model.enums.Weekday weekday =
                com.vinda.vinda.model.enums.Weekday.fromDayNumber(date.getDayOfWeek().getValue());
        int effectiveDuration = resolveEffectiveDurationForDay(professionalServiceId, weekday, service);
        return generateDynamicSlotsWithBuffer(availableRanges, service, bufferMinutes, effectiveDuration);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, List<AvailableSlotDTO>> getDynamicSlotsWithBufferForMultipleServices(
            ProfessionalProfile professional,
            LocalDate date,
            List<com.vinda.vinda.model.entity.Service> services,
            int bufferMinutes) {

        // FIX 3 (multi-service variant): para semántica B correcta, cada servicio necesita
        // su propio professionalServiceId porque puede tener reglas distintas (caso Laura: 3 servicios
        // con configuraciones diferentes en días diferentes). Calcular una vez por servicio.
        // Deuda V1.1: si hay muchos servicios (>10), pre-cargar en batch con findByProfessionalIdIn.
        //
        // Wave SD-AVAIL (2026-05-27): weekday calculado una sola vez (mismo date para todos los servicios)
        com.vinda.vinda.model.enums.Weekday weekday =
                com.vinda.vinda.model.enums.Weekday.fromDayNumber(date.getDayOfWeek().getValue());

        Map<Long, List<AvailableSlotDTO>> resultMap = new HashMap<>();
        for (com.vinda.vinda.model.entity.Service service : services) {
            // Resolver ID para este servicio específico (puede diferir por servicio — caso Laura)
            Long professionalServiceId = resolveProServiceId(professional.getId(), service.getId());
            List<TimeRange> availableRanges = buildAvailableRangesWithBuffer(
                    professional, date, CONFIRMED_STATUSES, bufferMinutes, professionalServiceId);
            // SD-AVAIL fix: duración efectiva per-rule (Q5=A) — mismo patrón que getDynamicAvailabilitySlotsForMultipleServices
            int effectiveDuration = resolveEffectiveDurationForDay(professionalServiceId, weekday, service);
            resultMap.put(service.getId(), generateDynamicSlotsWithBuffer(availableRanges, service, bufferMinutes, effectiveDuration));
        }
        return resultMap;
    }

    /**
     * Igual a {@link #buildAvailableRanges} pero extiende cada appointment restado
     * por {@code bufferMinutes} DESPUÉS del endTime. Esto garantiza que los slots generados
     * respeten el descanso entre turnos.
     *
     * @param professionalServiceId ID del ProfessionalService para aplicar reglas granulares,
     *                             o null para omitir la intersección (backward compat)
     */
    private List<TimeRange> buildAvailableRangesWithBuffer(
            ProfessionalProfile professional,
            LocalDate date,
            Set<AppointmentStatus> blockedStatuses,
            int bufferMinutes,
            @Nullable Long professionalServiceId) {

        DayOfWeek dayOfWeek = date.getDayOfWeek();
        com.vinda.vinda.model.enums.Weekday weekday =
                com.vinda.vinda.model.enums.Weekday.fromDayNumber(dayOfWeek.getValue());

        List<com.vinda.vinda.model.entity.ProfessionalSchedule> baseSchedules =
                scheduleRepository.findByProfessionalAndWeekdayAndIsActive(professional, weekday, true);

        if (baseSchedules.isEmpty()) {
            return new ArrayList<>();
        }

        // Mismo cambio que en buildAvailableRanges: ahora incluye excepciones recurrentes
        // que apliquen en `date` via el helper (GAP MEDIO #8c, 2026-05-16).
        List<ScheduleException> exceptions = exceptionRepository
                .findApplicableOnDate(professional, date).stream()
                .filter(e -> ScheduleExceptionRecurrenceHelper.appliesOnDate(e, date))
                .collect(Collectors.toList());

        List<ScheduleException> extraSlots = exceptions.stream()
                .filter(e -> e.getType() == ScheduleExceptionType.EXTRA_OPEN)
                .collect(Collectors.toList());

        List<ScheduleException> blockedSlots = exceptions.stream()
                .filter(e -> e.getType() == ScheduleExceptionType.BLOCKED)
                .collect(Collectors.toList());

        List<TimeRange> availableRanges = new ArrayList<>();
        for (com.vinda.vinda.model.entity.ProfessionalSchedule schedule : baseSchedules) {
            if (isValidRange(schedule.getStartTime(), schedule.getEndTime())) {
                availableRanges.add(new TimeRange(schedule.getStartTime(), schedule.getEndTime()));
            }
        }
        for (ScheduleException extra : extraSlots) {
            if (isValidRange(extra.getStartTime(), extra.getEndTime())) {
                availableRanges.add(new TimeRange(extra.getStartTime(), extra.getEndTime()));
            }
        }

        // Paso 1.5 (buffer variant): same service schedule intersection as non-buffer path.
        // Applied before BLOCKED subtraction for same ordering invariant reason.
        availableRanges = applyServiceScheduleRules(availableRanges, professionalServiceId, weekday);

        for (ScheduleException blocked : blockedSlots) {
            if (isValidRange(blocked.getStartTime(), blocked.getEndTime())) {
                availableRanges = subtractTimeRange(
                        availableRanges, new TimeRange(blocked.getStartTime(), blocked.getEndTime()));
            }
        }

        // Restar appointments con buffer: cada appointment ocupa [start, end + buffer]
        List<Appointment> blockedAppointments = appointmentRepository
                .findByProfessionalAndDate(professional, date).stream()
                .filter(apt -> blockedStatuses.contains(apt.getStatus()))
                .collect(Collectors.toList());

        for (Appointment appointment : blockedAppointments) {
            if (isValidRange(appointment.getStartTime(), appointment.getEndTime())) {
                LocalTime bufferedEnd = appointment.getEndTime().plusMinutes(bufferMinutes);
                // Clamp to max LocalTime to avoid overflow past midnight
                if (bufferedEnd.isBefore(appointment.getEndTime())) {
                    bufferedEnd = LocalTime.of(23, 59);
                }
                availableRanges = subtractTimeRange(
                        availableRanges, new TimeRange(appointment.getStartTime(), bufferedEnd));
            }
        }

        List<TimeRange> absenceRanges = professionalAbsenceService.getAbsenceBlockedRanges(professional, date);
        for (TimeRange absenceRange : absenceRanges) {
            availableRanges = subtractTimeRange(availableRanges, absenceRange);
        }

        // Paso 8 (buffer variant): also subtract GCal events — same logic as non-buffer path
        availableRanges = subtractGCalEvents(professional, date, availableRanges);

        return availableRanges;
    }

    /**
     * Genera slots dinámicos con buffer entre consecutivos.
     * El step es: duración del servicio + buffer. Pero el slot mostrado al cliente
     * es solo [start, start + duration] (sin el buffer — el buffer es "invisible").
     *
     * Wave SD-AVAIL (2026-05-27): recibe la duración efectiva pre-resuelta por
     * {@link #resolveEffectiveDurationForDay} — mismo patrón que generateDynamicSlots.
     * Backward compat: si no hay override, effectiveDurationMinutes == service.getDurationMinutes().
     */
    private List<AvailableSlotDTO> generateDynamicSlotsWithBuffer(
            List<TimeRange> availableRanges,
            com.vinda.vinda.model.entity.Service service,
            int bufferMinutes,
            int effectiveDurationMinutes) {

        // Guard: duración degenerada → infinite loop (R-phase Hallazgo 5, 2026-05-26)
        int duration = Math.max(1, effectiveDurationMinutes);
        int totalBlock = duration + bufferMinutes;
        List<AvailableSlotDTO> slots = new ArrayList<>();

        for (TimeRange range : availableRanges) {
            LocalTime current = range.start();
            // El servicio necesita 'duration' minutos, pero el bloque total ocupa 'totalBlock'.
            // Sin embargo, el ÚLTIMO slot del rango no necesita buffer después.
            while (!current.plusMinutes(duration).isAfter(range.end())) {
                LocalTime slotEnd = current.plusMinutes(duration);
                slots.add(AvailableSlotDTO.builder()
                        .startTime(current)
                        .endTime(slotEnd)
                        .serviceId(service.getId())
                        .serviceName(service.getName())
                        .build());
                // Avanzar por el bloque completo (duración + buffer)
                current = current.plusMinutes(totalBlock);
                // Overflow past midnight guard
                if (current.isBefore(range.start())) break;
            }
        }

        slots.sort(Comparator.comparing(AvailableSlotDTO::getStartTime));
        return slots;
    }

    // ── Helpers privados ──────────────────────────────────────────────────────

    /**
     * Resuelve el ID del ProfessionalService a partir del par (professionalId, serviceId).
     *
     * FIX 3 (2026-05-17): los métodos públicos que reciben Service (no ProfessionalService)
     * necesitan el professionalServiceId para propagar el Paso 1.5 (applyServiceScheduleRules).
     * Sin esta resolución, applyServiceScheduleRules siempre recibía null → feature dead code
     * en el flow de booking dinámico real (caso Laura).
     *
     * Fallback graceful: si el ProfessionalService no existe o está inactivo → Optional.empty()
     * → retorna null → backward compat invariant en applyServiceScheduleRules (Nivel 1 early-return).
     */
    private Long resolveProServiceId(Long professionalId, Long serviceId) {
        return professionalServiceRepository
                .findByProfessionalIdAndServiceId(professionalId, serviceId)
                .map(com.vinda.vinda.model.entity.ProfessionalService::getId)
                .orElse(null);
    }

    /**
     * Wave SD-AVAIL (2026-05-27): resuelve la duración efectiva del slot para un par
     * (professionalServiceId, weekday), aplicando el override per-rule (Q5=A) con fallback
     * al service global.
     *
     * Si hay múltiples rules para el día (ej: dos rangos horarios), usa el override de la primera
     * rule que tenga uno seteado. En V1.0-Laura todas las rules del mismo día tienen el mismo
     * override → correcto. Si no hay override en ninguna rule → fallback a service.durationMinutes.
     *
     * Backward compat (Q3arq=A NON-NEGOTIABLE):
     * - professionalServiceId null: retorna service.durationMinutes (sin query adicional)
     * - Sin rules en este día: retorna service.durationMinutes (ya manejado por applyServiceScheduleRules)
     * - Rules sin override: retorna service.durationMinutes via resolveEffectiveDurationMinutes fallback
     *
     * Complejidad: 1 query adicional en el hot path de generación de slots (solo cuando
     * professionalServiceId non-null y granularDynamicSlotsEnabled=true). Aceptable para V1.0.
     *
     * @param professionalServiceId ID del ProfessionalService (puede ser null → fallback directo)
     * @param weekday              día de la semana para filtrar rules
     * @param service              servicio con la duración global (fallback)
     * @return duración efectiva en minutos (siempre >= 1)
     */
    private int resolveEffectiveDurationForDay(Long professionalServiceId,
                                               com.vinda.vinda.model.enums.Weekday weekday,
                                               com.vinda.vinda.model.entity.Service service) {
        if (professionalServiceId == null || !granularDynamicSlotsEnabled) {
            // Backward compat: sin serviceId o feature flag desactivado → duración global del servicio
            return service.getDurationMinutes();
        }

        // Buscar rules del día para este ProfessionalService (misma query que applyServiceScheduleRules Paso B)
        // Solo llega acá si granularDynamicSlotsEnabled=true y professionalServiceId != null.
        // Query 1×por generación: rango de fechas → índice (professionalService_id, weekday, active).
        List<ServiceScheduleRule> rulesForDay = serviceScheduleRuleRepository
                .findByProfessionalService_IdAndWeekdayAndActiveTrue(professionalServiceId, weekday);

        // Backward compat: sin reglas para el día → usamos durationMinutes global del servicio.
        // No delegamos a dynamicSlotsService(null) para evitar call innecesaria y guardar backward compat
        // incluso cuando dynamicSlotsService no está stubeado en tests de Semántica B (TC-13/TC-15).
        if (rulesForDay.isEmpty()) {
            return service.getDurationMinutes();
        }

        // Usar el primer override encontrado (en V1.0 todas las rules del mismo día tienen el mismo override).
        // resolveEffectiveDurationMinutes: si override != null → override; null → service.durationMinutes (Q3arq=A).
        ServiceScheduleRule firstRule = rulesForDay.get(0);
        int duration = dynamicSlotsService.resolveEffectiveDurationMinutes(firstRule, service);

        log.debug("[SD-AVAIL] professionalServiceId={} weekday={} effectiveDuration={}min " +
                  "(override={}, serviceDuration={}min)",
                professionalServiceId, weekday, duration,
                firstRule != null ? firstRule.getSlotDurationOverrideMinutes() : null,
                service.getDurationMinutes());

        return duration;
    }
}
