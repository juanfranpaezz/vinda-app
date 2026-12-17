package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.dynamicslots.DynamicSlotsConfigDTO;
import com.vinda.vinda.model.dto.dynamicslots.DynamicSlotsPreviewDTO;
import com.vinda.vinda.model.dto.dynamicslots.ProfessionalScheduleRulesDTO;
import com.vinda.vinda.model.dto.dynamicslots.ServiceScheduleRuleBatchRequestDTO;
import com.vinda.vinda.model.dto.dynamicslots.ServiceScheduleRuleDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ProfessionalSchedule;
import com.vinda.vinda.model.entity.ProfessionalService;
import com.vinda.vinda.model.entity.ServiceScheduleRule;
import com.vinda.vinda.model.enums.ScheduleSource;
import com.vinda.vinda.model.enums.Weekday;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalScheduleRepository;
import com.vinda.vinda.repository.ProfessionalServiceRepository;
import com.vinda.vinda.repository.ServiceScheduleRuleRepository;
import com.vinda.vinda.service.DynamicSlotsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class DynamicSlotsServiceImpl implements DynamicSlotsService {

    private final ProfessionalCompanyAssignmentRepository assignmentRepository;
    private final AppointmentRepository appointmentRepository;
    private final ProfessionalServiceRepository professionalServiceRepository;
    private final ServiceScheduleRuleRepository scheduleRuleRepository;
    // REFACTOR B-BE-1 (2026-05-29, Q1=A): inyectado para hacer upsert del horario base del
    // profesional (ProfessionalSchedule) derivado de las rules en saveScheduleRules. Sin este
    // upsert, buildAvailableRanges paso 1 retorna vacío para profesionales que recién activaron
    // dinámico → cero slots on-the-fly → cliente no ve disponibilidad aunque las rules existan.
    private final ProfessionalScheduleRepository professionalScheduleRepository;

    /**
     * Feature flag granular-dynamic-slots — debe ser el MISMO que AvailabilityServiceImpl usa para el
     * lado lectura. Si lectura y escritura no honran el mismo flag, se reintroduce el mismatch
     * slot-mostrado ≠ turno-creado (ese fue exactamente el bug Q5=A). Default true (V1.0-Laura mandatory).
     * Emergency disable: GRANULAR_DYNAMIC_SLOTS_ENABLED=false en .env + restart.
     */
    @Value("${vinda.features.granular-dynamic-slots:true}")
    private boolean granularDynamicSlotsEnabled;

    @Override
    @Transactional(readOnly = true)
    public DynamicSlotsPreviewDTO previewEnable(Long professionalId, Long companyId) {
        ProfessionalCompanyAssignment assignment = findAssignment(professionalId, companyId);
        ProfessionalProfile prof = assignment.getProfessional();

        long servicesWithDuration = professionalServiceRepository
                .findByProfessionalAndIsActive(prof, true).stream()
                .filter(ps -> ps.getService() != null
                        && ps.getService().getDurationMinutes() != null
                        && ps.getService().getDurationMinutes() > 0)
                .count();

        if (servicesWithDuration == 0) {
            throw new IllegalStateException(
                    "El profesional no tiene servicios activos con duración configurada. " +
                    "Configure al menos un servicio con duración antes de activar slots dinámicos.");
        }

        long count = appointmentRepository.countAvailableEmptyByProfessionalId(professionalId);

        // E-008 (2026-04-20): mensaje clarificado — diferencia slots de disponibilidad pre-generados
        // vs turnos confirmados con clientes. El owner no debe pensar que se cancelan turnos reales.
        return DynamicSlotsPreviewDTO.builder()
                .professionalId(professionalId)
                .professionalName(prof.getFullName())
                .availableAppointmentsToDelete(count)
                .message(count > 0
                        ? "Se eliminarán " + count + " slots de disponibilidad pre-generados (sin reserva de cliente). Los turnos confirmados con clientes NO se tocan."
                        : "No hay slots de disponibilidad pre-generados para eliminar.")
                .build();
    }

    @Override
    @Transactional
    public DynamicSlotsConfigDTO enable(Long professionalId, Long companyId, Integer bufferMinutes) {
        ProfessionalCompanyAssignment assignment = findAssignment(professionalId, companyId);

        if (Boolean.TRUE.equals(assignment.getIsDynamicSlots())) {
            throw new IllegalStateException("Los slots dinámicos ya están activados para este profesional.");
        }

        // Validate services
        previewEnable(professionalId, companyId);

        // FIX B5 (2026-05-16): soft-delete (is_active=false + active_slot_key=NULL) en lugar
        // de DELETE físico. Preserva los registros para auditoría y habilita "undo" V1.1
        // si el owner se arrepiente de activar dynamic. El @SQLRestriction filtra is_active=true
        // automáticamente, así que el resto del sistema NO ve los soft-deleted.
        // Por qué SQL nativo en el repo: el @PreUpdate de Appointment recomputa active_slot_key
        // y rompería el UNIQUE constraint al regenerar en el mismo slot. SQL nativo bypassa
        // @PreUpdate. Ver AppointmentRepository.softDeleteAppointmentsByIds para detalle.
        List<Appointment> toSoftDelete = appointmentRepository
                .findAvailableEmptyByProfessionalId(professionalId);
        if (!toSoftDelete.isEmpty()) {
            List<Long> ids = toSoftDelete.stream().map(Appointment::getId).toList();
            int affected = appointmentRepository.softDeleteAppointmentsByIds(ids);
            log.info("Soft-deleted {} empty AVAILABLE appointments for professional {} on dynamic slots activation (returned={})",
                    toSoftDelete.size(), professionalId, affected);
        }

        assignment.setIsDynamicSlots(true);
        assignment.setBufferMinutesBetweenAppointments(
                bufferMinutes != null && bufferMinutes >= 0 ? bufferMinutes : 0);
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        assignment.setDynamicSlotsActivatedAt(TimezoneUtils.nowDateTimeFallback());
        assignmentRepository.save(assignment);

        log.info("Dynamic slots ENABLED for professional {} in company {}. Buffer: {} min. Soft-deleted {} available appointments.",
                professionalId, companyId, assignment.getBufferMinutesBetweenAppointments(), toSoftDelete.size());

        return toConfigDTO(assignment);
    }

    @Override
    @Transactional
    public DynamicSlotsConfigDTO disable(Long professionalId, Long companyId) {
        ProfessionalCompanyAssignment assignment = findAssignment(professionalId, companyId);
        assignment.setIsDynamicSlots(false);
        assignmentRepository.save(assignment);

        log.info("Dynamic slots DISABLED for professional {} in company {}", professionalId, companyId);
        return toConfigDTO(assignment);
    }

    @Override
    @Transactional
    public DynamicSlotsConfigDTO updateBuffer(Long professionalId, Long companyId, Integer bufferMinutes) {
        ProfessionalCompanyAssignment assignment = findAssignment(professionalId, companyId);
        if (bufferMinutes == null || bufferMinutes < 0) {
            throw new IllegalArgumentException("Buffer debe ser >= 0");
        }
        assignment.setBufferMinutesBetweenAppointments(bufferMinutes);
        assignmentRepository.save(assignment);

        log.info("Buffer updated to {} min for professional {} in company {}", bufferMinutes, professionalId, companyId);
        return toConfigDTO(assignment);
    }

    @Override
    @Transactional(readOnly = true)
    public DynamicSlotsConfigDTO getConfig(Long professionalId, Long companyId) {
        return toConfigDTO(findAssignment(professionalId, companyId));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isDynamicSlotsEnabled(Long professionalId, Long companyId) {
        return assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(professionalId, companyId)
                .map(a -> Boolean.TRUE.equals(a.getIsDynamicSlots()))
                .orElse(false);
    }

    @Override
    @Transactional(readOnly = true)
    public int getBufferMinutes(Long professionalId, Long companyId) {
        return assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(professionalId, companyId)
                .map(a -> a.getBufferMinutesBetweenAppointments() != null ? a.getBufferMinutesBetweenAppointments() : 0)
                .orElse(0);
    }

    /**
     * E-001/E-005 fix (2026-04-20): resuelve el ÚNICO profesional con dynamic slots en la sucursal
     * que ofrece el servicio dado. Usado en ClientController cuando professionalId == null.
     *
     * Scope V1 (1×1): si hay exactamente 1 → retorna ese assignment.
     * Si hay 0 o 2+ → retorna Optional.empty() → ClientController cae a flujo clásico.
     * Con 2+ deja caer a clásico porque V1.1 será quien maneje multi-profesional dinámico.
     */
    @Override
    @Transactional(readOnly = true)
    public Optional<ProfessionalCompanyAssignment> resolveUniqueDynamicProfessional(Long branchId, Long serviceId) {
        List<ProfessionalCompanyAssignment> candidates =
                assignmentRepository.findDynamicProfessionalsByBranchAndService(branchId, serviceId);
        if (candidates.size() == 1) {
            log.info("[DYNAMIC-RESOLVE] Auto-assigning único profesional dinámico id={} para branchId={} serviceId={}",
                    candidates.get(0).getProfessional().getId(), branchId, serviceId);
            return Optional.of(candidates.get(0));
        }
        log.debug("[DYNAMIC-RESOLVE] {} candidatos dinámicos para branchId={} serviceId={} → caer a clásico",
                candidates.size(), branchId, serviceId);
        return Optional.empty();
    }

    // ── Granular schedule rules V1.0-Laura ───────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public ProfessionalScheduleRulesDTO getScheduleRules(Long professionalId, Long companyId) {
        ProfessionalCompanyAssignment assignment = findAssignment(professionalId, companyId);
        ProfessionalProfile prof = assignment.getProfessional();

        List<ProfessionalService> activeServices =
                professionalServiceRepository.findByProfessionalAndIsActive(prof, true);

        List<ProfessionalScheduleRulesDTO.ServiceRulesResponseItem> items = new ArrayList<>();
        for (ProfessionalService ps : activeServices) {
            if (ps.getService() == null) continue;

            List<ServiceScheduleRule> rules =
                    scheduleRuleRepository.findByProfessionalService_IdAndActiveTrue(ps.getId());

            List<ServiceScheduleRuleDTO> ruleDTOs = rules.stream()
                    .map(ServiceScheduleRuleDTO::fromEntity)
                    .collect(Collectors.toList());

            items.add(ProfessionalScheduleRulesDTO.ServiceRulesResponseItem.builder()
                    .professionalServiceId(ps.getId())
                    .serviceId(ps.getService().getId())
                    .serviceName(ps.getService().getName())
                    .serviceDurationMinutes(ps.getService().getDurationMinutes())
                    .scheduleRules(ruleDTOs)
                    .build());
        }

        return ProfessionalScheduleRulesDTO.builder()
                .professionalId(professionalId)
                .professionalName(prof.getFullName())
                .services(items)
                .build();
    }

    @Override
    @Transactional
    public ProfessionalScheduleRulesDTO saveScheduleRules(Long professionalId, Long companyId,
                                                           ServiceScheduleRuleBatchRequestDTO request) {
        // Validar que el profesional existe y pertenece a esta empresa
        ProfessionalCompanyAssignment assignment = findAssignment(professionalId, companyId);
        ProfessionalProfile prof = assignment.getProfessional();

        // Bug "solo el primer servicio persiste" (CEO 2026-05-29): log al INICIO con la cantidad
        // de items recibidos, para descartar in-situ que el frontend mande payload incompleto.
        // Sin este log es imposible distinguir, leyendo logs prod, si:
        //   (a) front mandó 3 items → backend procesó los 3 (rules ok, bug está en appointments cross-scope)
        //   (b) front mandó 1 item (mapping serviceId→psId incompleto) → backend solo persistió ese 1
        // El comportamiento del backend es CORRECTO en ambos casos; el log discrimina la raíz.
        int batchSize = request.getServices() != null ? request.getServices().size() : 0;
        log.info("saveScheduleRules batch start: professional={} company={} services_count={}",
                professionalId, companyId, batchSize);

        // Procesar cada servicio incluido en el batch
        for (ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem item : request.getServices()) {
            ProfessionalService ps = professionalServiceRepository.findById(item.getProfessionalServiceId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "ProfessionalService", "id", String.valueOf(item.getProfessionalServiceId())));

            // Tenant isolation: verificar que el ProfessionalService pertenece al profesional+empresa
            // CRÍTICO R-04: cross-tenant leak si no se verifica esta relación
            if (!ps.getProfessional().getId().equals(professionalId) ||
                    !ps.getService().getCompany().getId().equals(companyId)) {
                throw new IllegalArgumentException(
                        "El servicio no pertenece al profesional o empresa indicados");
            }

            // Validar rangos: no solapados + startTime < endTime + null coherence
            validateRanges(item.getScheduleRules());

            // SD-1 FIX 2026-05-28 (CEO: "slots dinámicos no quedan cargados bien en la DB"):
            // Upsert pasa de SOFT-DELETE+INSERT a HARD-DELETE+FLUSH+INSERT.
            //
            // Causa raíz: el @UniqueConstraint(professional_service_id, weekday, start_time, end_time)
            // en ServiceScheduleRule NO incluye is_active. Al re-guardar la misma rule (ej: dueño
            // edita override de 60→30 dejando lunes 10-12 igual), el flow viejo dejaba la row vieja
            // con active=false y la misma tupla, e intentaba INSERT con la misma tupla → UNIQUE
            // constraint violation → rollback silencioso → "data nunca queda en DB" (literal CEO).
            //
            // Por qué hard-delete es seguro:
            //  - findByProfessionalService_IdAndWeekdayAndActiveTrue (AvailabilityServiceImpl:378)
            //    es el ÚNICO consumer y ya filtra active=true → soft-deleted era dead-pattern.
            //  - El batch es REEMPLAZANTE (doc del controller PUT /schedule-rules).
            //  - No hay undo V1.1 a nivel rule (sólo a nivel assignment vía isDynamicSlots flag).
            //  - La auditoría se preserva en el log INFO con qué rules se eliminaron (R-46 justify).
            //
            // FLUSH explícito: Hibernate puede reordenar INSERT antes de DELETE en el mismo flush
            // (dirty checking, no orden FIFO garantizado). Forzar deleteAllInBatch+flush ANTES del
            // save de las nuevas elimina cualquier posibilidad de colisión de constraint por reordering.
            List<ServiceScheduleRule> existing =
                    scheduleRuleRepository.findByProfessionalService_IdAndActiveTrue(ps.getId());
            if (!existing.isEmpty()) {
                // Log auditoría ANTES de borrar (reemplaza la "auditoría" del soft-delete que nadie consumía)
                List<Long> deletedIds = existing.stream().map(ServiceScheduleRule::getId).toList();
                log.info("Hard-deleting {} existing schedule rules for professionalService={} (ids={}) before re-save (upsert reemplazante)",
                        existing.size(), ps.getId(), deletedIds);
                scheduleRuleRepository.deleteAllInBatch(existing);
                // FLUSH crítico: garantiza que el DELETE se ejecute en SQL antes del INSERT de las nuevas.
                // Sin esto, Hibernate puede emitir INSERT (con misma tupla del @UniqueConstraint) ANTES
                // del DELETE → constraint violation. Ver causa raíz en el comment superior.
                scheduleRuleRepository.flush();
            }

            // Crear las nuevas rules
            Long ruleCompanyId = ps.getService().getCompany().getId();
            List<ServiceScheduleRule> newRules = new ArrayList<>();
            for (ServiceScheduleRuleDTO ruleDTO : item.getScheduleRules()) {
                // Validar slotDurationOverrideMinutes si viene en el request.
                // null = backward compat (usa Service.durationMinutes global).
                // non-null = debe ser > 0. CEO Q5=A: el override no puede ser 0 o negativo.
                if (ruleDTO.getSlotDurationOverrideMinutes() != null
                        && ruleDTO.getSlotDurationOverrideMinutes() <= 0) {
                    throw new IllegalArgumentException(
                            "La duración del slot debe ser mayor a 0 minutos (valor: "
                            + ruleDTO.getSlotDurationOverrideMinutes() + ")");
                }
                ServiceScheduleRule rule = ServiceScheduleRule.builder()
                        .professionalService(ps)
                        .weekday(ruleDTO.getWeekday())
                        .startTime(ruleDTO.getStartTime())
                        .endTime(ruleDTO.getEndTime())
                        .active(true)
                        // companyId desnormalizado para tenantFilter de Hibernate (R-04)
                        .companyId(ruleCompanyId)
                        // Override de duración por rule. NULL = usa Service.durationMinutes (backward compat).
                        // Invariant Q5=A: el campo NO modifica el Service global, solo esta rule específica.
                        .slotDurationOverrideMinutes(ruleDTO.getSlotDurationOverrideMinutes())
                        .build();
                newRules.add(rule);
            }
            scheduleRuleRepository.saveAll(newRules);

            log.info("Saved {} schedule rules for professionalService={} (professional={}, company={})",
                    newRules.size(), ps.getId(), professionalId, companyId);
        }

        // REFACTOR B-BE-1 (Q1=A, 2026-05-29): pre-condición horario base.
        // En modo dinámico el motor on-the-fly (AvailabilityServiceImpl.buildAvailableRanges paso 1)
        // requiere al menos un ProfessionalSchedule activo para el día + profesional, sino retorna
        // lista vacía y el cliente NO ve slots aunque las rules existan. Antes este upsert lo hacía
        // como side-effect AppointmentGenerationServiceImpl.createProfessionalSchedules invocado
        // desde el loop generateRoomAppointments. Como el refactor saca ese loop en modo dinámico,
        // se mueve acá: cada save de rules garantiza que los ProfessionalSchedule base existan.
        //
        // Solo aplica en modo DINÁMICO. En modo clásico (assignment.isDynamicSlots=false) las rules
        // no se usan para slots dinámicos y el horario base sigue creándose por el flow legacy
        // (generateAppointments → createProfessionalSchedules). NO duplicamos lógica para clásico.
        if (Boolean.TRUE.equals(assignment.getIsDynamicSlots())) {
            ensureBaseSchedulesForDynamic(assignment, request);
        }

        // Retornar el estado actualizado
        return getScheduleRules(professionalId, companyId);
    }

    /**
     * REFACTOR B-BE-1 (Q1=A, 2026-05-29): garantiza que existan ProfessionalSchedule rows que
     * cubran la unión de los rangos de TODAS las ServiceScheduleRule del batch, por weekday.
     *
     * Por qué unión (en lugar de un row por rule): el motor on-the-fly aplica Paso 1.5
     * (applyServiceScheduleRules) que recorta la disponibilidad POR servicio. El paso 1 sólo
     * necesita declarar la "ventana de atención" del profesional (la unión de todos los
     * rangos donde podría atender). El recorte fino por servicio sucede después en el motor.
     *
     * Por qué room=null: el batch DTO no trae roomId. Como el filtro
     * findByProfessionalAndWeekdayAndIsActive ignora room, basta con un ProfessionalSchedule
     * cuya company sea la del assignment. branch del assignment se preserva para multi-branch.
     *
     * Upsert idempotente: para cada weekday cubierto por las rules,
     *   1. eliminamos cualquier ProfessionalSchedule pre-existente con source=ROOM_ASSIGNMENT
     *      en ese weekday + company (creados por save previo o por generate clásico).
     *   2. creamos UNO nuevo con startTime = MIN(rule.startTime) y endTime = MAX(rule.endTime)
     *      sobre TODAS las rules de ese weekday.
     * Si una rule no tiene rango (todo el día null/null) usamos 00:00-23:59 como envelope.
     *
     * Multi-tenant (R-04): se usa company del assignment para escribir el row + filtrar el delete.
     */
    private void ensureBaseSchedulesForDynamic(ProfessionalCompanyAssignment assignment,
                                                ServiceScheduleRuleBatchRequestDTO request) {
        ProfessionalProfile prof = assignment.getProfessional();
        Company company = assignment.getCompany();

        // Defense-in-depth: en producción assignment.company es @JoinColumn(nullable=false) → no debería
        // ser null jamás. Pero algunos tests legacy construyen mocks de ProfessionalCompanyAssignment
        // sin setear company (porque el flow viejo no la usaba), y un NPE acá rompe esos tests sin valor
        // de regresión real. Log a INFO para detectar si en producción aparece este caso (sería data corrupta).
        if (company == null || prof == null) {
            log.info("[REFACTOR-B-BE-1] Skipping base schedule upsert: assignment company/professional null (assignmentId={})",
                    assignment.getId());
            return;
        }

        // Recolectar rules vivas del batch (las que se acaban de persistir) agrupadas por weekday.
        // Importante: usamos el DTO entrante, no re-queryamos la DB — esto refleja exactamente
        // lo que el owner guardó en este request (incluso si todavía no commit del @Transactional).
        Map<Weekday, List<ServiceScheduleRuleDTO>> rulesByWeekday = new HashMap<>();
        for (ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem item : request.getServices()) {
            if (item.getScheduleRules() == null) continue;
            for (ServiceScheduleRuleDTO rule : item.getScheduleRules()) {
                if (rule.getWeekday() == null) continue;
                rulesByWeekday.computeIfAbsent(rule.getWeekday(), k -> new ArrayList<>()).add(rule);
            }
        }

        // Set de weekdays activos en este batch (lo que el dueño "abre" como ventana de la sala)
        Set<Weekday> activeWeekdays = new HashSet<>(rulesByWeekday.keySet());

        // Limpieza: soft-delete ProfessionalSchedule pre-existentes con source=ROOM_ASSIGNMENT del
        // profesional + company para los weekdays activos. Esto garantiza idempotencia cross-saves
        // (ej: dueño edita rules dos veces sin tocar otras cosas → no se acumulan rows fantasma).
        // No tocamos rows con source=MANUAL (esos son del propio profesional y no se deben sobrescribir).
        List<ProfessionalSchedule> existingForCompany = professionalScheduleRepository
                .findByProfessionalAndCompanyAndIsActive(prof, company, true);
        for (ProfessionalSchedule existing : existingForCompany) {
            if (existing.getSource() == ScheduleSource.ROOM_ASSIGNMENT
                    && activeWeekdays.contains(existing.getWeekday())) {
                existing.setIsActive(false);
                professionalScheduleRepository.save(existing);
            }
        }
        // Flush para que el unique-style lookup de abajo no compita con los recién soft-deleted
        professionalScheduleRepository.flush();

        // Crear el envelope por weekday: startTime=min, endTime=max sobre las rules de ese día.
        // Si alguna rule del día es "todo el día" (null/null) usamos el envelope 00:00-23:59.
        List<ProfessionalSchedule> toCreate = new ArrayList<>();
        for (Map.Entry<Weekday, List<ServiceScheduleRuleDTO>> entry : rulesByWeekday.entrySet()) {
            Weekday weekday = entry.getKey();
            List<ServiceScheduleRuleDTO> dayRules = entry.getValue();

            LocalTime envelopeStart = null;
            LocalTime envelopeEnd = null;
            boolean hasAllDayRule = false;

            for (ServiceScheduleRuleDTO rule : dayRules) {
                if (rule.getStartTime() == null || rule.getEndTime() == null) {
                    hasAllDayRule = true;
                    continue;
                }
                if (envelopeStart == null || rule.getStartTime().isBefore(envelopeStart)) {
                    envelopeStart = rule.getStartTime();
                }
                if (envelopeEnd == null || rule.getEndTime().isAfter(envelopeEnd)) {
                    envelopeEnd = rule.getEndTime();
                }
            }

            // Si la única rule del día es "todo el día" → envelope full day.
            // Si hay mix (alguna full-day + otras con rango) → ganar full-day (la más amplia).
            if (hasAllDayRule || envelopeStart == null) {
                envelopeStart = LocalTime.of(0, 0);
                envelopeEnd = LocalTime.of(23, 59);
            }

            ProfessionalSchedule schedule = ProfessionalSchedule.builder()
                    .professional(prof)
                    .company(company)
                    .branch(assignment.getBranch())
                    .room(null) // room=null porque el batch DTO no trae roomId — ver Javadoc del método
                    .weekday(weekday)
                    .startTime(envelopeStart)
                    .endTime(envelopeEnd)
                    .source(ScheduleSource.ROOM_ASSIGNMENT)
                    .isActive(true)
                    .isEditable(false) // generados por el batch, no editables manualmente
                    .build();
            toCreate.add(schedule);
        }

        if (!toCreate.isEmpty()) {
            professionalScheduleRepository.saveAll(toCreate);
            log.info("[REFACTOR-B-BE-1] Upsert {} ProfessionalSchedule rows (envelope union) for professional={} company={} weekdays={}",
                    toCreate.size(), prof.getId(), company.getId(), activeWeekdays);
        } else {
            log.info("[REFACTOR-B-BE-1] No active weekdays in batch — skipped base schedule upsert (profesional={}, company={})",
                    prof.getId(), company.getId());
        }
    }

    /**
     * Resuelve la duración efectiva del slot para una rule específica, aplicando el fallback
     * al servicio global cuando la rule no tiene un override configurado.
     *
     * Regla CEO Q5=A 2026-05-26: "Lo que configures acá no toca el servicio global".
     * - rule.slotDurationOverrideMinutes != null → usa el override (duración per-rule)
     * - rule.slotDurationOverrideMinutes == null → fallback a service.durationMinutes (global)
     *
     * Backward compat: rules existentes sin override siempre retornan service.durationMinutes,
     * comportamiento IDÉNTICO al previo a este campo (invariant Q3arq=A).
     *
     * Usado por AvailabilityServiceImpl para calcular la longitud del slot al generar disponibilidad.
     *
     * @param rule    la rule cuyo override se consulta (puede ser null → fallback directo)
     * @param service el servicio con la duración global (fuente de fallback)
     * @return duración en minutos (siempre positiva, garantizada por la validación en saveScheduleRules)
     */
    @Override
    public int resolveEffectiveDurationMinutes(ServiceScheduleRule rule,
                                                com.vinda.vinda.model.entity.Service service) {
        if (rule != null && rule.getSlotDurationOverrideMinutes() != null) {
            log.debug("[SLOT-DURATION] Rule id={} override={}min (service.durationMinutes={}min ignored)",
                    rule.getId(), rule.getSlotDurationOverrideMinutes(),
                    service.getDurationMinutes());
            return rule.getSlotDurationOverrideMinutes();
        }
        // Backward compat: sin override → duración global del servicio, idéntico al pre-campo
        return service.getDurationMinutes();
    }

    /**
     * Overload para el lado ESCRITURA (createDynamicAppointment): resuelve la duración efectiva
     * desde (professionalId, serviceId, date) haciendo el lookup completo de la rule del día.
     *
     * DEBE espejar exactamente AvailabilityServiceImpl.resolveEffectiveDurationForDay (lado lectura).
     * Cualquier divergencia entre estos dos métodos reintroduce el bug Q5=A (slot mostrado ≠ turno creado).
     */
    @Override
    @Transactional(readOnly = true)
    public int resolveEffectiveDurationMinutes(Long professionalId, Long serviceId,
                                               LocalDate date,
                                               com.vinda.vinda.model.entity.Service service) {
        // Backward compat: feature flag OFF → duración global (idéntico a hoy, igual que el lado lectura
        // que también cortocircuita con !granularDynamicSlotsEnabled).
        if (!granularDynamicSlotsEnabled) {
            return service.getDurationMinutes();
        }

        // Paso 1: resolver el professionalServiceId (mismo lookup que resolveProServiceId del lado lectura).
        // Fallback graceful: ProfessionalService inexistente/inactivo → null → duración global.
        Long professionalServiceId = professionalServiceRepository
                .findByProfessionalIdAndServiceId(professionalId, serviceId)
                .map(ProfessionalService::getId)
                .orElse(null);
        if (professionalServiceId == null) {
            return service.getDurationMinutes();
        }

        // Paso 2: derivar el weekday desde la fecha (misma conversión que el lado lectura).
        Weekday weekday = Weekday.fromDayNumber(date.getDayOfWeek().getValue());

        // Paso 3: buscar las rules activas del día (misma query/índice que resolveEffectiveDurationForDay).
        List<ServiceScheduleRule> rulesForDay = scheduleRuleRepository
                .findByProfessionalService_IdAndWeekdayAndActiveTrue(professionalServiceId, weekday);

        // Backward compat: sin rules para el día → duración global del servicio.
        if (rulesForDay.isEmpty()) {
            return service.getDurationMinutes();
        }

        // Usar el override de la primera rule del día (en V1.0 todas las rules del mismo día comparten
        // el mismo override). resolveEffectiveDurationMinutes(rule, service) aplica el fallback a global
        // si la rule no tiene override (Q3arq=A invariant).
        int duration = resolveEffectiveDurationMinutes(rulesForDay.get(0), service);
        log.debug("[SLOT-DURATION-CREATE] prof={} service={} weekday={} effectiveDuration={}min (serviceGlobal={}min)",
                professionalId, serviceId, weekday, duration, service.getDurationMinutes());
        return duration;
    }

    /**
     * Valida que los rangos horarios de un servicio no se solapen y sean coherentes.
     *
     * Reglas:
     * - startTime y endTime deben ser ambos null O ambos non-null (no mezclar)
     * - startTime < endTime (si non-null)
     * - Rangos del mismo día no se solapan entre sí
     *
     * Se llama antes de persistir para garantizar integridad de datos.
     * Mensaje de error en criollo para propagarse al owner en el frontend.
     */
    private void validateRanges(List<ServiceScheduleRuleDTO> rules) {
        if (rules == null || rules.isEmpty()) return;

        // Agrupar por día para detectar solapamientos dentro del mismo día
        Map<Weekday, List<ServiceScheduleRuleDTO>> byDay = rules.stream()
                .collect(Collectors.groupingBy(ServiceScheduleRuleDTO::getWeekday));

        for (Map.Entry<Weekday, List<ServiceScheduleRuleDTO>> entry : byDay.entrySet()) {
            Weekday day = entry.getKey();
            List<ServiceScheduleRuleDTO> dayRules = entry.getValue();

            for (ServiceScheduleRuleDTO rule : dayRules) {
                // Coherencia null: ambos null o ambos non-null
                if ((rule.getStartTime() == null) != (rule.getEndTime() == null)) {
                    throw new IllegalArgumentException(
                            "El horario de inicio y fin deben definirse juntos o dejarse vacíos para el día " +
                            day.getDisplayName());
                }

                // startTime < endTime
                if (rule.getStartTime() != null && !rule.getEndTime().isAfter(rule.getStartTime())) {
                    throw new IllegalArgumentException(
                            "El horario de fin debe ser posterior al de inicio para el día " +
                            day.getDisplayName() + " (" + rule.getStartTime() + " - " + rule.getEndTime() + ")");
                }
            }

            // Detectar solapamientos entre rangos del mismo día
            // Solo aplica si todos tienen rango (non-null) — los null-null no se solapan entre sí
            List<ServiceScheduleRuleDTO> withRange = dayRules.stream()
                    .filter(r -> r.getStartTime() != null)
                    .sorted((a, b) -> a.getStartTime().compareTo(b.getStartTime()))
                    .collect(Collectors.toList());

            for (int i = 0; i < withRange.size() - 1; i++) {
                LocalTime endI = withRange.get(i).getEndTime();
                LocalTime startNext = withRange.get(i + 1).getStartTime();
                if (endI.isAfter(startNext)) {
                    throw new IllegalArgumentException(
                            "Los rangos horarios del " + day.getDisplayName() +
                            " se solapan: " + withRange.get(i).getStartTime() + "-" + endI +
                            " y " + startNext + "-" + withRange.get(i + 1).getEndTime());
                }
            }
        }
    }

    private ProfessionalCompanyAssignment findAssignment(Long professionalId, Long companyId) {
        return assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(professionalId, companyId)
                .orElseThrow(() -> new EntityNotFoundException(
                        "ProfessionalCompanyAssignment",
                        "professionalId+companyId",
                        professionalId + "," + companyId));
    }

    private DynamicSlotsConfigDTO toConfigDTO(ProfessionalCompanyAssignment a) {
        return DynamicSlotsConfigDTO.builder()
                .assignmentId(a.getId())
                .professionalId(a.getProfessional().getId())
                .professionalName(a.getProfessional().getFullName())
                .branchId(a.getBranch() != null ? a.getBranch().getId() : null)
                .branchName(a.getBranch() != null ? a.getBranch().getName() : null)
                .isDynamicSlots(a.getIsDynamicSlots())
                .bufferMinutesBetweenAppointments(a.getBufferMinutesBetweenAppointments())
                .dynamicSlotsActivatedAt(a.getDynamicSlotsActivatedAt())
                .build();
    }
}
