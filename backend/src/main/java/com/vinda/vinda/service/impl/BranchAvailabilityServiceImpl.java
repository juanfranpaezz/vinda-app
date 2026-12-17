package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.availability.AvailabilitySlotDTO;
import com.vinda.vinda.model.dto.availability.AvailableProfessionalDTO;
import com.vinda.vinda.model.dto.availability.BranchServiceAvailabilityDTO;
import com.vinda.vinda.model.dto.professional.ProfessionalBasicDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.ScheduleExceptionType;
import com.vinda.vinda.model.enums.Weekday;
import com.vinda.vinda.model.value.TimeRange;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.BranchAvailabilityService;
import com.vinda.vinda.service.ProfessionalAbsenceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Implementación del servicio de disponibilidad agregada para sucursales.
 * 
 * Calcula disponibilidad SIN exponer salas individuales, solo mostrando
 * el número de opciones (profesional+sala) disponibles por slot.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class BranchAvailabilityServiceImpl implements BranchAvailabilityService {

    private final BranchRepository branchRepository;
    private final ServiceRepository serviceRepository;
    private final ProfessionalScheduleRepository professionalScheduleRepository;
    private final ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;
    private final com.vinda.vinda.service.ProfessionalServiceService professionalServiceService;
    private final AppointmentRepository appointmentRepository;
    private final RoomRepository roomRepository;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final ProfessionalAbsenceService professionalAbsenceService;
    private final com.vinda.vinda.service.DynamicSlotsService dynamicSlotsService;
    // FIX-5 (2026-04-11): Added to filter BLOCKED schedule exceptions from public branch slots.
    // Without this, a professional with a manually BLOCKED exception still appears available
    // in the branch public availability endpoint (/public/availability/branch/...).
    private final ScheduleExceptionRepository scheduleExceptionRepository;
    // FIX B2 (2026-05-16): Google Calendar busy ranges para consistencia con
    // AvailabilityServiceImpl. Ambos servicios calculan disponibilidad y el cliente puede
    // entrar por endpoints distintos; deben restar las mismas fuentes de busy. Inyectados
    // como opcionales para no romper tests / arranques sin GCal configurado.
    private final com.vinda.vinda.service.GoogleCalendarService googleCalendarService;
    private final com.vinda.vinda.repository.GoogleCalendarTokenRepository googleCalendarTokenRepository;

    // GAP 2 FIX (2026-05-17): semántica B granular en ruta Branch.
    // Sin estos repositorios, un cliente que reserva via sucursal ve slots disponibles
    // para "Consulta inicial" en viernes aunque Laura solo atiende lun-mié para ese servicio.
    // La inconsistencia entre rutas (profesional directo vs branch) produce experiencia rota.
    private final ServiceScheduleRuleRepository serviceScheduleRuleRepository;
    private final ProfessionalServiceRepository professionalServiceRepository;

    /**
     * Feature flag compartido con AvailabilityServiceImpl para consistencia entre rutas.
     * Aplica la semántica B (restrictiva auto) en BranchAvailabilityServiceImpl exactamente
     * igual que en el motor principal. Desactivable con GRANULAR_DYNAMIC_SLOTS_ENABLED=false.
     */
    @Value("${vinda.features.granular-dynamic-slots:true}")
    private boolean granularDynamicSlotsEnabled;

    @Override
    @Transactional(readOnly = true)
    public BranchServiceAvailabilityDTO getAggregatedAvailability(
            Long branchId,
            Long serviceId,
            Long professionalId,
            LocalDate startDate,
            LocalDate endDate
    ) {
        log.info("[INFO][AVAILABILITY] Calculating aggregated availability: branch={}, service={}, professional={}, range={} to {}",
                 branchId, serviceId, professionalId, startDate, endDate);

        // Validar entidades
        Branch branch = branchRepository.findById(branchId)
                .orElseThrow(() -> new EntityNotFoundException("Branch", branchId));
        
        com.vinda.vinda.model.entity.Service service = serviceRepository.findById(serviceId)
                .orElseThrow(() -> new EntityNotFoundException("Service", serviceId));

        // Obtener profesionales que pueden ofrecer este servicio en esta sucursal
        List<ProfessionalProfile> eligibleProfessionals = getEligibleProfessionals(
                branch, service, professionalId);

        if (eligibleProfessionals.isEmpty()) {
            log.warn("[WARN] [AVAILABILITY] No eligible professionals found");
            return BranchServiceAvailabilityDTO.builder()
                    .slots(Collections.emptyList())
                    .build();
        }

        // Calcular slots disponibles para cada profesional
        Map<String, List<SlotOption>> slotOptionsMap = new HashMap<>();
        
        for (ProfessionalProfile professional : eligibleProfessionals) {
            List<ProfessionalSchedule> schedules = professionalScheduleRepository
                    .findByProfessionalAndIsActive(professional, true);

            for (LocalDate date = startDate; !date.isAfter(endDate); date = date.plusDays(1)) {
                List<SlotOption> dailySlots = calculateDailySlotsForProfessional(
                        professional, schedules, date, service);
                
                for (SlotOption slotOption : dailySlots) {
                    String key = date + "_" + slotOption.getTime();
                    slotOptionsMap.computeIfAbsent(key, k -> new ArrayList<>()).add(slotOption);
                }
            }
        }

        // Convertir a DTO agregado
        List<AvailabilitySlotDTO> aggregatedSlots = slotOptionsMap.entrySet().stream()
                .map(entry -> {
                    String[] parts = entry.getKey().split("_");
                    LocalDate date = LocalDate.parse(parts[0]);
                    LocalTime time = LocalTime.parse(parts[1]);
                    List<SlotOption> options = entry.getValue();

                    // Obtener profesionales únicos para este slot
                    List<AvailableProfessionalDTO> availableProfessionals = options.stream()
                            .map(SlotOption::getProfessionalId)
                            .distinct()
                            .map(profId -> professionalProfileRepository.findById(profId))
                            .filter(Optional::isPresent)
                            .map(Optional::get)
                            .map(prof -> AvailableProfessionalDTO.builder()
                                    .id(prof.getId())
                                    .fullName(prof.getFullName())
                                    .bio(prof.getBio())
                                    .profilePictureUrl(prof.getAvatarUrl())
                                    .build())
                            .toList();

                    return AvailabilitySlotDTO.builder()
                            .date(date)
                            .time(time)
                            .durationMinutes(service.getDurationMinutes())
                            .availableCount(options.size())
                            .isAggregated(options.size() > 1)
                            .availableProfessionals(availableProfessionals)
                            // Multi-TZ V1.0: emit the branch's IANA TZ so frontend can render dual
                            // ("15:00 BA = 13:00 NY") when the client browser TZ differs.
                            // Captured from the outer `branch` (same branch for the whole aggregation).
                            .branchTimezone(branch.getTimezone())
                            .build();
                })
                .sorted(Comparator.comparing(AvailabilitySlotDTO::getDate)
                        .thenComparing(AvailabilitySlotDTO::getTime))
                .collect(Collectors.toList());

        log.info("[INFO][AVAILABILITY] Calculated {} aggregated slots", aggregatedSlots.size());

        return BranchServiceAvailabilityDTO.builder()
                .slots(aggregatedSlots)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProfessionalBasicDTO> getProfessionalsForService(Long branchId, Long serviceId) {
        log.info("[INFO][AVAILABILITY] Getting professionals: branch={}, service={}", branchId, serviceId);

        Branch branch = branchRepository.findById(branchId)
                .orElseThrow(() -> new EntityNotFoundException("Branch", branchId));
        
        com.vinda.vinda.model.entity.Service service = serviceRepository.findById(serviceId)
                .orElseThrow(() -> new EntityNotFoundException("Service", serviceId));

        List<ProfessionalProfile> professionals = getEligibleProfessionals(branch, service, null);

        return professionals.stream()
                .map(prof -> ProfessionalBasicDTO.builder()
                        .id(prof.getId())
                        .fullName(prof.getFullName())
                        .avatarUrl(prof.getAvatarUrl())
                        .build())
                .collect(Collectors.toList());
    }

    /**
     * Obtiene los profesionales que pueden ofrecer un servicio en una sucursal.
     */
    private List<ProfessionalProfile> getEligibleProfessionals(
            Branch branch,
            com.vinda.vinda.model.entity.Service service,
            Long specificProfessionalId
    ) {
        log.info("[INFO][ELIGIBLE] Getting professionals for company {}, specific: {}", 
                 branch.getCompany().getId(), specificProfessionalId);
        
        // Obtener profesionales asignados a la empresa/sucursal
        List<ProfessionalCompanyAssignment> assignments;
        
        if (specificProfessionalId != null) {
            // Filtrar por profesional específico
            assignments = professionalCompanyAssignmentRepository
                    .findByCompanyAndIsActiveTrue(branch.getCompany()).stream()
                    .filter(a -> a.getProfessional().getId().equals(specificProfessionalId))
                    .collect(Collectors.toList());
            log.info("[INFO][ELIGIBLE] Found {} assignments for professional {}", 
                     assignments.size(), specificProfessionalId);
        } else {
            // Todos los profesionales de la empresa
            assignments = professionalCompanyAssignmentRepository
                    .findByCompanyAndIsActiveTrue(branch.getCompany());
            log.info("[INFO][ELIGIBLE] Found {} total assignments for company", assignments.size());
        }

        // Filtrar por calificaciones (si el servicio requiere alguna)
        List<ProfessionalProfile> professionals = assignments.stream()
                .map(ProfessionalCompanyAssignment::getProfessional)
                .filter(prof -> hasRequiredQualifications(prof, service, branch.getCompany()))
                .distinct()
                .collect(Collectors.toList());
        
        log.info("[INFO][ELIGIBLE] Returning {} eligible professionals", professionals.size());
        
        return professionals;
    }

    /**
     * Verifica si un profesional tiene el servicio asignado (V17).
     */
    private boolean hasRequiredQualifications(
            ProfessionalProfile professional,
            com.vinda.vinda.model.entity.Service service,
            Company company
    ) {
        // ✅ V17: Verificar que el profesional tenga el servicio asignado
        return professionalServiceService.isProfessionalQualifiedForService(professional, service);
    }

    /**
     * Calcula los slots disponibles de un profesional para un día específico.
     *
     * FIX-5 (2026-04-11): Now queries ScheduleExceptionRepository to filter BLOCKED exceptions.
     * Before this fix, a professional with a manually BLOCKED schedule exception on a date
     * would still appear available in the branch public endpoint — leaking "phantom" slots
     * that clients could attempt to book but would fail at checkout (or produce invalid bookings).
     */
    private List<SlotOption> calculateDailySlotsForProfessional(
            ProfessionalProfile professional,
            List<ProfessionalSchedule> schedules,
            LocalDate date,
            com.vinda.vinda.model.entity.Service service
    ) {
        var absenceRanges = professionalAbsenceService.getAbsenceBlockedRanges(professional, date);
        if (!absenceRanges.isEmpty()) {
            var first = absenceRanges.get(0);
            if (first.start().equals(java.time.LocalTime.MIN)
                    && first.end().equals(java.time.LocalTime.of(23, 59))) {
                return Collections.emptyList();
            }
        }

        // FIX-5: Load BLOCKED schedule exceptions for this professional/date.
        // These are manual blocks added by owner/professional (e.g. personal appointments,
        // equipment maintenance). ScheduleExceptionType.BLOCKED means the time range is
        // unavailable regardless of the base weekly schedule.
        //
        // 2026-05-16 (GAP MEDIO #8c): switched to findApplicableOnDateByType + helper filter
        // to include recurrent BLOCKED exceptions (WEEKLY/BIWEEKLY/MONTHLY). The helper applies
        // the precise recurrence pattern (weekday / dayOfMonth / parity); the DB query is the
        // cheap pre-filter that bounds the row scan. Back-compat preserved: rows with
        // recurrenceType NULL behave exactly as before.
        List<ScheduleException> blockedExceptions = scheduleExceptionRepository
                .findApplicableOnDateByType(professional, ScheduleExceptionType.BLOCKED, date).stream()
                .filter(e -> com.vinda.vinda.service.schedule.ScheduleExceptionRecurrenceHelper
                        .appliesOnDate(e, date))
                .collect(Collectors.toList());

        DayOfWeek dayOfWeek = date.getDayOfWeek();
        Weekday weekday = convertDayOfWeekToWeekday(dayOfWeek);

        List<ProfessionalSchedule> daySchedules = schedules.stream()
                .filter(s -> s.getWeekday() == weekday)
                .collect(Collectors.toList());

        if (daySchedules.isEmpty()) {
            return Collections.emptyList();
        }

        // Resolver buffer dinámico: si el profesional tiene dynamic slots activos, usar buffer
        Long companyId = service.getCompany() != null ? service.getCompany().getId() : null;
        int bufferMinutes = 0;
        boolean isDynamic = false;
        if (companyId != null) {
            isDynamic = dynamicSlotsService.isDynamicSlotsEnabled(professional.getId(), companyId);
            if (isDynamic) {
                bufferMinutes = dynamicSlotsService.getBufferMinutes(professional.getId(), companyId);
            }
        }

        // Wave SD-AVAIL (2026-05-27): resolver duración efectiva per-rule (Q5=A).
        // En modo DINÁMICO, el override por regla debe aplicarse al tamaño del slot; en modo
        // CLÁSICO no hay rules de slots dinámicos → usa siempre el global del servicio.
        // resolveEffectiveDurationForBranch hace la misma lógica que AvailabilityServiceImpl
        // pero via el repositorio ya disponible en esta clase.
        int duration;
        if (isDynamic && granularDynamicSlotsEnabled) {
            duration = resolveEffectiveDurationForBranch(professional.getId(), service.getId(), weekday, service);
        } else {
            duration = service.getDurationMinutes();
        }
        int stepMinutes = isDynamic ? duration + bufferMinutes : duration;

        // FIX B3 (2026-05-16): en modo CLÁSICO con pre-generación, solo son reservables los
        // horarios donde existe un Appointment con status=AVAILABLE pre-generado por el owner.
        // Sin este filtro, este servicio mostraba "phantom slots" — horarios libres del schedule
        // sin appointment AVAILABLE detrás, generando que el cliente intentara reservar y fallara
        // al confirmar.
        //
        // Comportamiento condicional:
        //   - Modo DINÁMICO: no hay AVAILABLE pre-generados (se borran al activar). Disponibilidad
        //     se mide solo por schedule + buffer + ausencias + bloqueos + GCal.
        //   - Modo CLÁSICO con AVAILABLE pre-generados: restringir a esos start times.
        //   - Modo CLÁSICO sin AVAILABLE pre-generados (empresa que aún no generó turnos del
        //     periodo, o caso degenerado): comportamiento legacy = generar slots según schedule.
        //     Preserva comportamiento previo a este fix en empresas que no usan pre-generación.
        final Set<LocalTime> classicAvailableStartTimes;
        if (!isDynamic) {
            Set<LocalTime> startTimes = appointmentRepository
                    .findByProfessionalAndDateBetween(professional, date, date).stream()
                    .filter(apt -> apt.getStatus() == AppointmentStatus.AVAILABLE
                                && apt.getCurrentParticipants() != null
                                && apt.getCurrentParticipants() <
                                        (apt.getMaxCapacity() != null ? apt.getMaxCapacity() : 1))
                    .map(Appointment::getStartTime)
                    .collect(Collectors.toSet());
            // Si no hay NINGÚN AVAILABLE pre-generado, caemos al comportamiento legacy (generar
            // por schedule) para no quebrar empresas que aún no migraron a pre-generación.
            // Si hay al menos uno, asumimos que el owner está usando pre-generación y aplicamos
            // el filtro estricto.
            classicAvailableStartTimes = startTimes.isEmpty() ? null : startTimes;
        } else {
            classicAvailableStartTimes = null;
        }

        // FIX B2 (2026-05-16): incluir Google Calendar busy ranges en modo
        // sucursal-multi-profesional para consistencia con AvailabilityServiceImpl.
        // Sin este filtro, un profesional con GCal sincronizado que tiene un evento personal
        // aparecía libre en el endpoint /public/availability/branch/... pero ocupado en
        // /api/professionals/{id}/availability/slots — discrepancia entre endpoints.
        // Deuda V1.1: las 3 implementaciones de availability comparten lógica suficiente
        // para un Template Method común; refactor diferido por scope V1.0.
        final List<TimeRange> gcalBusyRanges =
                fetchGCalBusyRangesSafe(professional, date);

        // GAP 2 FIX (2026-05-17): aplicar semántica B (granular dynamic slots) en ruta Branch.
        // Antes de este fix, el cliente que reservaba via sucursal veía slots para "Consulta
        // inicial" en viernes aunque Laura solo atiende ese servicio lun-mié — inconsistencia
        // con la ruta directa (profesional endpoint) que sí aplicaba semántica B.
        // Los allowedRanges son:
        //   - null:       feature flag desactivado O sin reglas → sin restricción adicional
        //   - empty list: servicio tiene reglas pero NO para este día → día BLOQUEADO (0 slots)
        //   - non-empty:  rangos permitidos para este día → filtrar cada slot por overlap
        // ORDEN: calculado una sola vez por par (profesional, fecha), antes del loop de slots.
        final List<TimeRange> serviceAllowedRanges =
                resolveServiceAllowedRanges(professional.getId(), service.getId(), weekday);

        // Semántica B: día bloqueado → retornar vacío sin entrar al loop
        if (serviceAllowedRanges != null && serviceAllowedRanges.isEmpty()) {
            log.debug("[BRANCH-AVAIL][GRANULAR] professional={} service={} date={} weekday={}: " +
                      "service has rules in other days but none for this day → BLOCKED (Semántica B)",
                      professional.getId(), service.getId(), date, weekday);
            return Collections.emptyList();
        }

        List<SlotOption> slots = new ArrayList<>();

        for (ProfessionalSchedule schedule : daySchedules) {
            LocalTime currentTime = schedule.getStartTime();
            LocalTime endTime = schedule.getEndTime();

            while (!currentTime.plusMinutes(duration).isAfter(endTime)) {

                boolean isOccupied = isSlotOccupied(professional, schedule.getRoom(), date, currentTime, service);

                final LocalTime slotTime = currentTime;
                boolean isAbsent = absenceRanges.stream().anyMatch(r ->
                        !slotTime.isBefore(r.start()) && slotTime.isBefore(r.end()));

                // FIX-5: A slot is blocked if any BLOCKED exception overlaps with it.
                // Overlap condition: exception.startTime < slotEnd AND exception.endTime > slotStart
                final LocalTime slotEndTime = slotTime.plusMinutes(duration);
                boolean isBlocked = blockedExceptions.stream().anyMatch(ex ->
                        ex.getStartTime().isBefore(slotEndTime) && ex.getEndTime().isAfter(slotTime));

                // FIX B2: bloquear si solapa con evento GCal busy. Conflict handling = BLOCK
                // (consistente con AvailabilityServiceImpl.subtractGCalEvents).
                boolean isGCalBusy = gcalBusyRanges.stream().anyMatch(busy ->
                        busy.start().isBefore(slotEndTime) && busy.end().isAfter(slotTime));

                // FIX B3: en clásico, además filtrar por horarios con AVAILABLE pre-generado.
                boolean hasClassicAvailable = classicAvailableStartTimes == null
                        || classicAvailableStartTimes.contains(slotTime);

                // GAP 2: si hay allowedRanges (semántica B activa + día con reglas),
                // verificar que el slot solape con al menos un rango permitido.
                // null = sin restricción granular (backward compat).
                // La condición de overlap es: slotStart < rangeEnd && slotEnd > rangeStart.
                boolean isWithinServiceRule = serviceAllowedRanges == null
                        || serviceAllowedRanges.stream().anyMatch(allowed ->
                                slotTime.isBefore(allowed.end()) && slotEndTime.isAfter(allowed.start()));

                if (!isOccupied && !isAbsent && !isBlocked && !isGCalBusy
                        && hasClassicAvailable && isWithinServiceRule) {
                    slots.add(SlotOption.builder()
                            .professionalId(professional.getId())
                            .roomId(schedule.getRoom() != null ? schedule.getRoom().getId() : null)
                            .time(currentTime)
                            .build());
                }

                currentTime = currentTime.plusMinutes(stepMinutes);
                if (currentTime.isBefore(schedule.getStartTime())) break;
            }
        }

        return slots;
    }

    /**
     * Wave SD-AVAIL (2026-05-27): resuelve la duración efectiva del slot para la ruta Branch,
     * aplicando el override per-rule (Q5=A) con fallback al global del servicio.
     *
     * Replica la lógica de AvailabilityServiceImpl.resolveEffectiveDurationForDay pero adaptada
     * a BranchAvailabilityServiceImpl (repositorios ya inyectados, misma semántica).
     *
     * Backward compat (Q3arq=A):
     * - Sin ProfessionalService → service.durationMinutes (no query adicional)
     * - Sin rules para el día → service.durationMinutes (el día ya estaba BLOQUEADO por semántica B)
     * - Rules sin override → service.durationMinutes via resolveEffectiveDurationMinutes fallback
     *
     * @return duración en minutos (siempre >= 1, guard contra degenerado)
     */
    private int resolveEffectiveDurationForBranch(Long professionalId, Long serviceId,
                                                   Weekday weekday,
                                                   com.vinda.vinda.model.entity.Service service) {
        Long professionalServiceId = professionalServiceRepository
                .findByProfessionalIdAndServiceId(professionalId, serviceId)
                .map(ProfessionalService::getId)
                .orElse(null);

        if (professionalServiceId == null) {
            return service.getDurationMinutes();
        }

        List<ServiceScheduleRule> rulesForDay = serviceScheduleRuleRepository
                .findByProfessionalService_IdAndWeekdayAndActiveTrue(professionalServiceId, weekday);

        // Usar primer override encontrado (en V1.0 las rules del mismo día tienen el mismo override)
        ServiceScheduleRule firstRule = rulesForDay.isEmpty() ? null : rulesForDay.get(0);
        int duration = dynamicSlotsService.resolveEffectiveDurationMinutes(firstRule, service);
        return Math.max(1, duration); // guard contra degenerado (R-phase Hallazgo 5, 2026-05-26)
    }

    /**
     * GAP 2 FIX (2026-05-17): resuelve los rangos de tiempo permitidos para un servicio
     * en un día específico, aplicando la misma semántica B que AvailabilityServiceImpl.
     *
     * Retorna:
     *   - {@code null}       → sin restricción granular (feature flag off, no existe ProfessionalService,
     *                          o ProfessionalService sin ninguna regla activa). Backward compat total.
     *   - lista vacía         → el servicio tiene reglas activas (en otros días) pero no en este día
     *                          → Semántica B: día BLOQUEADO para este servicio.
     *   - lista non-empty     → rangos permitidos para este día (slots deben intersectar alguno).
     *
     * CRÍTICO: retornar null ≠ retornar lista vacía. Null = sin restricción. Vacía = bloqueado.
     * El caller verifica {@code != null && isEmpty()} para el early return del día bloqueado.
     *
     * Replica la lógica de AvailabilityServiceImpl.applyServiceScheduleRules pero devuelve
     * rangos en lugar de modificar la lista, porque BranchAvailability itera slot-por-slot
     * (no por rangos contiguos).
     */
    private List<TimeRange> resolveServiceAllowedRanges(Long professionalId, Long serviceId, Weekday weekday) {
        if (!granularDynamicSlotsEnabled) {
            return null; // feature flag off → backward compat
        }

        // Resolver professionalServiceId (mismo helper semántico que AvailabilityServiceImpl)
        Long professionalServiceId = professionalServiceRepository
                .findByProfessionalIdAndServiceId(professionalId, serviceId)
                .map(ProfessionalService::getId)
                .orElse(null);

        if (professionalServiceId == null) {
            return null; // ProfessionalService no existe o inactivo → backward compat
        }

        // Paso A: ¿tiene el servicio ALGUNA regla activa? (copia de applyServiceScheduleRules Paso A)
        boolean hasAnyRule = serviceScheduleRuleRepository
                .existsByProfessionalService_IdAndActiveTrue(professionalServiceId);

        if (!hasAnyRule) {
            return null; // 0 reglas → backward compat (Marta/Carla no pierden disponibilidad)
        }

        // Paso B: buscar reglas para este día específico (copia de applyServiceScheduleRules Paso B)
        List<ServiceScheduleRule> rulesForDay = serviceScheduleRuleRepository
                .findByProfessionalService_IdAndWeekdayAndActiveTrue(professionalServiceId, weekday);

        if (rulesForDay.isEmpty()) {
            // Semántica B: tiene reglas en otros días pero no en este → BLOQUEADO
            // Devolver lista VACÍA (no null) para que el caller sepa que es "bloqueado"
            return Collections.emptyList();
        }

        // Construir rangos permitidos a partir de las reglas del día
        List<TimeRange> allowedRanges = new ArrayList<>();
        for (ServiceScheduleRule rule : rulesForDay) {
            if (rule.getStartTime() == null || rule.getEndTime() == null) {
                // Regla "todo el día" → sin restricción → retornar null (mismo comportamiento que
                // intersectWithServiceRules con regla null/null: pasa todos los rangos disponibles)
                return null;
            }
            allowedRanges.add(new TimeRange(rule.getStartTime(), rule.getEndTime()));
        }
        return allowedRanges;
    }

    /**
     * FIX B2 (2026-05-16): obtiene rangos GCal busy del profesional para una fecha.
     *
     * Replica el algoritmo de AvailabilityServiceImpl.subtractGCalEvents pero retorna los
     * rangos (no resta directamente sobre TimeRange[] porque el algoritmo de
     * BranchAvailability itera slot-por-slot, no por rangos contiguos).
     *
     * Graceful degradation: cualquier error retorna lista vacía → el profesional no queda
     * penalizado por una caída transitoria de GCal API. Misma semántica que
     * AvailabilityServiceImpl.
     *
     * Multi-tenant (R-04): los tokens cargan su companyId desde el row; no se asume el
     * companyId del request. Consistente con AvailabilityServiceImpl que también deriva
     * companyId del token, no del request.
     */
    private List<com.vinda.vinda.model.value.TimeRange> fetchGCalBusyRangesSafe(
            ProfessionalProfile professional, LocalDate date) {
        if (googleCalendarTokenRepository == null || googleCalendarService == null) {
            return Collections.emptyList();
        }
        try {
            var tokens = googleCalendarTokenRepository.findAllByProfessional_Id(professional.getId());
            if (tokens.isEmpty()) {
                return Collections.emptyList();
            }
            List<com.vinda.vinda.model.value.TimeRange> all = new ArrayList<>();
            for (var token : tokens) {
                List<com.vinda.vinda.model.value.TimeRange> ranges =
                        googleCalendarService.fetchBusyRanges(
                                professional.getId(),
                                token.getCompany().getId(),
                                date);
                if (ranges != null) {
                    all.addAll(ranges);
                }
            }
            return all;
        } catch (Exception e) {
            log.warn("[GCAL][BRANCH-AVAIL] failed for prof={} date={}: {} → slots generated without GCal exclusion",
                    professional.getId(), date, e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * Convierte DayOfWeek de Java a Weekday del modelo.
     */
    private Weekday convertDayOfWeekToWeekday(DayOfWeek dayOfWeek) {
        return switch (dayOfWeek) {
            case MONDAY -> Weekday.MONDAY;
            case TUESDAY -> Weekday.TUESDAY;
            case WEDNESDAY -> Weekday.WEDNESDAY;
            case THURSDAY -> Weekday.THURSDAY;
            case FRIDAY -> Weekday.FRIDAY;
            case SATURDAY -> Weekday.SATURDAY;
            case SUNDAY -> Weekday.SUNDAY;
        };
    }

    /**
     * Verifica si un slot está ocupado por un turno existente.
     */
    private boolean isSlotOccupied(
            ProfessionalProfile professional,
            Room room,
            LocalDate date,
            LocalTime time,
            com.vinda.vinda.model.entity.Service service
    ) {
        LocalTime endTime = time.plusMinutes(service.getDurationMinutes());

        // Buscar turnos del profesional en esa fecha que NO estén cancelados
        // IGNORAR appointments con status AVAILABLE (son slots disponibles, no ocupados)
        List<Appointment> existingAppointments = appointmentRepository
                .findByProfessionalAndDateBetween(professional, date, date).stream()
                .filter(apt -> apt.getStatus() != AppointmentStatus.CANCELLED 
                            && apt.getStatus() != AppointmentStatus.AVAILABLE)
                .collect(Collectors.toList());

        for (Appointment apt : existingAppointments) {
            LocalTime aptStart = apt.getStartTime();
            LocalTime aptEnd = apt.getEndTime();

            // Detectar superposición
            if (time.isBefore(aptEnd) && endTime.isAfter(aptStart)) {
                return true;
            }
        }

        return false;
    }

    @Override
    @Transactional(readOnly = true)
    public com.vinda.vinda.model.dto.availability.AggregatedScheduleDTO getAggregatedSchedules(
            Long branchId,
            Long serviceId,
            Long professionalId
    ) {
        log.info("[INFO][SCHEDULE] Getting aggregated schedules: branch={}, service={}, professional={}",
                 branchId, serviceId, professionalId);

        // Validar entidades
        Branch branch = branchRepository.findById(branchId)
                .orElseThrow(() -> new EntityNotFoundException("Branch", branchId));
        
        com.vinda.vinda.model.entity.Service service = serviceRepository.findById(serviceId)
                .orElseThrow(() -> new EntityNotFoundException("Service", serviceId));

        log.info("[INFO][SCHEDULE] Branch {} belongs to company {}", branchId, branch.getCompany().getId());

        // Obtener profesionales que pueden ofrecer este servicio
        List<ProfessionalProfile> eligibleProfessionals = getEligibleProfessionals(
                branch, service, professionalId);

        log.info("[INFO] [SCHEDULE] Found {} eligible professionals", eligibleProfessionals.size());

        if (eligibleProfessionals.isEmpty()) {
            log.warn("[WARN] [SCHEDULE] No eligible professionals found");
            return com.vinda.vinda.model.dto.availability.AggregatedScheduleDTO.builder()
                    .schedules(Collections.emptyList())
                    .build();
        }

        // Agrupar horarios por día de la semana
        // Map<weekday, List<horarios>>
        Map<Integer, List<com.vinda.vinda.model.dto.availability.WeekdayScheduleDTO>> schedulesByWeekday = new HashMap<>();

        for (ProfessionalProfile professional : eligibleProfessionals) {
            // Obtener horarios activos del profesional en esta sucursal/empresa
            List<ProfessionalSchedule> allSchedules = professionalScheduleRepository
                    .findByProfessionalAndIsActive(professional, true);
            
            log.info("[INFO][SCHEDULE] Professional {} has {} active schedules",
                     professional.getId(), allSchedules.size());
            
            List<ProfessionalSchedule> schedules = allSchedules.stream()
                    .filter(schedule -> {
                        // Filtrar por empresa de la sucursal
                        if (schedule.getCompany() != null) {
                            boolean matches = schedule.getCompany().getId().equals(branch.getCompany().getId());
                            log.info("[INFO][SCHEDULE] Schedule {} has company {}, branch company {}, matches: {}",
                                     schedule.getId(), schedule.getCompany().getId(), 
                                     branch.getCompany().getId(), matches);
                            return matches;
                        }
                        // Si no tiene company, puede ser profesional independiente
                        // Verificar si tiene asignación a esta empresa
                        boolean hasAssignment = professionalCompanyAssignmentRepository
                                .findByProfessionalAndCompanyAndIsActiveTrue(
                                        professional, branch.getCompany())
                                .isPresent();
                        log.info("[INFO][SCHEDULE] Schedule {} has no company, professional has assignment: {}",
                                 schedule.getId(), hasAssignment);
                        return hasAssignment;
                    })
                    .collect(Collectors.toList());
            
            log.info("[INFO][SCHEDULE] Professional {} has {} filtered schedules for company {}",
                     professional.getId(), schedules.size(), branch.getCompany().getId());

            // Agregar horarios al mapa por día de la semana
            for (ProfessionalSchedule schedule : schedules) {
                Weekday weekday = schedule.getWeekday();
                int weekdayNum = weekday.getValue(); // 1=Lun, 7=Dom

                com.vinda.vinda.model.dto.availability.WeekdayScheduleDTO scheduleDTO =
                        com.vinda.vinda.model.dto.availability.WeekdayScheduleDTO.builder()
                                .weekday(weekdayNum)
                                .startTime(schedule.getStartTime())
                                .endTime(schedule.getEndTime())
                                .build();

                schedulesByWeekday.computeIfAbsent(weekdayNum, k -> new ArrayList<>())
                        .add(scheduleDTO);
            }
        }

        // Agregar horarios por día: calcular min start y max end
        List<com.vinda.vinda.model.dto.availability.WeekdayScheduleDTO> aggregatedSchedules = new ArrayList<>();

        for (Map.Entry<Integer, List<com.vinda.vinda.model.dto.availability.WeekdayScheduleDTO>> entry :
                schedulesByWeekday.entrySet()) {
            int weekday = entry.getKey();
            List<com.vinda.vinda.model.dto.availability.WeekdayScheduleDTO> daySchedules = entry.getValue();

            // Calcular min start y max end
            LocalTime minStart = daySchedules.stream()
                    .map(com.vinda.vinda.model.dto.availability.WeekdayScheduleDTO::getStartTime)
                    .min(LocalTime::compareTo)
                    .orElse(null);

            LocalTime maxEnd = daySchedules.stream()
                    .map(com.vinda.vinda.model.dto.availability.WeekdayScheduleDTO::getEndTime)
                    .max(LocalTime::compareTo)
                    .orElse(null);

            if (minStart != null && maxEnd != null) {
                aggregatedSchedules.add(
                        com.vinda.vinda.model.dto.availability.WeekdayScheduleDTO.builder()
                                .weekday(weekday)
                                .startTime(minStart)
                                .endTime(maxEnd)
                                .build()
                );
            }
        }

        // Ordenar por día de la semana
        aggregatedSchedules.sort(Comparator.comparing(
                com.vinda.vinda.model.dto.availability.WeekdayScheduleDTO::getWeekday));

        log.info("[INFO][SCHEDULE] Calculated {} aggregated schedule days", aggregatedSchedules.size());

        return com.vinda.vinda.model.dto.availability.AggregatedScheduleDTO.builder()
                .schedules(aggregatedSchedules)
                .build();
    }

    /**
     * Clase interna para representar una opción de slot (profesional + sala + hora).
     */
    @lombok.Data
    @lombok.Builder
    private static class SlotOption {
        private Long professionalId;
        private Long roomId;
        private LocalTime time;
    }
}

