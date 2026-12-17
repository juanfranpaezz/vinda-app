package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.dto.plan.EntitlementsSummaryDTO;
import com.vinda.vinda.model.entitlement.EntitlementCheckResult;
import com.vinda.vinda.model.entitlement.PlanCapacityLimits;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.EntitlementType;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.RoomRepository;
import com.vinda.vinda.service.EntitlementService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Implementación de {@link EntitlementService} para Pricing V4.
 *
 * <p>Características de diseño:
 * <ul>
 *   <li>Stateless — solo dependencias de repos.</li>
 *   <li>Conteos siempre fresh (no cacheados); límites estáticos cacheados via
 *       {@link #getEffectiveLimits(Company)}.</li>
 *   <li>Override admin (Company.capacityLimitsOverrideJson) parseado lazy con manejo
 *       defensivo: si el JSON está corrupto, fallback a límites del plan.</li>
 *   <li>Mensajes de error en español listos-para-UI con sugerencia de upgrade.</li>
 * </ul>
 */
@Slf4j
@Service
public class EntitlementServiceImpl implements EntitlementService {

    private final BranchRepository branchRepository;
    private final RoomRepository roomRepository;
    private final ProfessionalCompanyAssignmentRepository assignmentRepository;
    private final AppointmentRepository appointmentRepository;
    private final ObjectMapper objectMapper;

    // Self-injection via @Lazy para que @Cacheable en capacityLimitsForPlan funcione
    // cuando se invoca desde getEffectiveLimits (misma clase). Spring AOP no intercepta
    // llamadas via "this" — solo intercepta via el proxy del bean. Con self-injection,
    // selfProxy.capacityLimitsForPlan() pasa por el proxy → @Cacheable funciona.
    // @Lazy evita circular dependency en el ApplicationContext (HIGH-4.21 fix, 2026-05-06).
    @Autowired @Lazy
    private EntitlementService selfProxy;

    // Constructor explícito (no @RequiredArgsConstructor): selfProxy no puede ser final
    // porque Spring la inyecta post-construcción via @Autowired @Lazy.
    public EntitlementServiceImpl(BranchRepository branchRepository,
                                  RoomRepository roomRepository,
                                  ProfessionalCompanyAssignmentRepository assignmentRepository,
                                  AppointmentRepository appointmentRepository,
                                  ObjectMapper objectMapper) {
        this.branchRepository = branchRepository;
        this.roomRepository = roomRepository;
        this.assignmentRepository = assignmentRepository;
        this.appointmentRepository = appointmentRepository;
        this.objectMapper = objectMapper;
    }

    // ─── Public API ─────────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public EntitlementCheckResult check(Company company, EntitlementType type) {
        Objects.requireNonNull(company, "company is required");
        Objects.requireNonNull(type, "type is required");

        return switch (type) {
            case MAX_SUCURSALES, ADD_BRANCH ->
                    checkBranches(company);
            case MAX_SALAS_POR_SUCURSAL, ADD_ROOM_TO_BRANCH ->
                    checkRoomsPerBranch(company);
            case MAX_PROFESIONALES, ADD_PROFESSIONAL ->
                    checkProfessionals(company);
            case MAX_TURNOS_POR_MES, CREATE_APPOINTMENT ->
                    checkMonthlyAppointments(company);
            // V1.0 (Bloque B Decisiones CEO 2026-04-27): todas las features cualitativas
            // están habilitadas para los 4 planes. Mantener este case explícito para que
            // un V1.5+ que diferencie WHATSAPP_AI por plan rompa compile y obligue a revisar.
            case FEATURE_WHATSAPP_AI,
                 FEATURE_RECORDATORIOS,
                 FEATURE_MEMBRESIAS,
                 FEATURE_LOYALTY,
                 FEATURE_REPORTS,
                 FEATURE_DYNAMIC_SLOTS ->
                    EntitlementCheckResult.allowedUnlimited();
        };
    }

    @Override
    @Transactional(readOnly = true)
    public void enforce(Company company, EntitlementType type) {
        EntitlementCheckResult result = check(company, type);
        if (!result.allowed()) {
            log.warn("[Entitlement] Company {} (plan={}) denied {}: {}/{}",
                    company.getId(), company.getSubscriptionPlan(), type,
                    result.currentUsage(), result.limit());
            throw new BadRequestException(result.reasonIfDenied());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isAllowed(Company company, EntitlementType type) {
        return check(company, type).allowed();
    }

    @Override
    @Transactional(readOnly = true)
    public int getLimit(Company company, EntitlementType type) {
        Objects.requireNonNull(company, "company is required");
        Objects.requireNonNull(type, "type is required");

        PlanCapacityLimits limits = getEffectiveLimits(company);
        return switch (type) {
            case MAX_SUCURSALES, ADD_BRANCH -> limits.maxBranches();
            case MAX_SALAS_POR_SUCURSAL, ADD_ROOM_TO_BRANCH -> limits.maxRoomsPerBranch();
            case MAX_PROFESIONALES, ADD_PROFESSIONAL -> limits.maxProfessionals();
            case MAX_TURNOS_POR_MES, CREATE_APPOINTMENT -> limits.maxMonthlyAppointments();
            // Features cualitativas: semánticamente "ilimitado" mientras estén habilitadas.
            case FEATURE_WHATSAPP_AI,
                 FEATURE_RECORDATORIOS,
                 FEATURE_MEMBRESIAS,
                 FEATURE_LOYALTY,
                 FEATURE_REPORTS,
                 FEATURE_DYNAMIC_SLOTS -> PlanCapacityLimits.UNLIMITED;
        };
    }

    @Override
    @Transactional(readOnly = true)
    public EntitlementsSummaryDTO getSummary(Company company) {
        Objects.requireNonNull(company, "company is required");
        PlanCapacityLimits limits = getEffectiveLimits(company);

        int currentBranches = (int) branchRepository.countByCompany_IdAndIsActiveTrue(company.getId());
        int currentMaxRooms = currentMaxRoomsInAnyBranch(company.getId());
        int currentProfessionals = assignmentRepository.countByCompanyIdAndIsActive(company.getId(), true);
        int currentMonthlyAppointments = currentMonthlyAppointments(company.getId());

        // HIGH-1 (D6 sec 4.4 fix 2026-04-28): UNLIMITED → null en DTO (cleaner contract).
        // Frontend: null = "∞". Antes: Integer.MAX_VALUE literal causaba dependencia frágil.
        return EntitlementsSummaryDTO.builder()
                .plan(company.getSubscriptionPlan())
                .maxBranches(limits.maxBranches() == PlanCapacityLimits.UNLIMITED ? null : limits.maxBranches())
                .currentBranches(currentBranches)
                .canAddBranch(canConsumeOne(currentBranches, limits.maxBranches()))
                .maxRoomsPerBranch(limits.maxRoomsPerBranch() == PlanCapacityLimits.UNLIMITED ? null : limits.maxRoomsPerBranch())
                .currentMaxRoomsAcrossBranches(currentMaxRooms)
                .canAddRoomToAnyBranch(canConsumeOne(currentMaxRooms, limits.maxRoomsPerBranch()))
                .maxProfessionals(limits.maxProfessionals() == PlanCapacityLimits.UNLIMITED ? null : limits.maxProfessionals())
                .currentProfessionals(currentProfessionals)
                .canAddProfessional(canConsumeOne(currentProfessionals, limits.maxProfessionals()))
                .maxMonthlyAppointments(limits.maxMonthlyAppointments() == PlanCapacityLimits.UNLIMITED ? null : limits.maxMonthlyAppointments())
                .currentMonthlyAppointments(currentMonthlyAppointments)
                .canCreateAppointment(canConsumeOne(currentMonthlyAppointments, limits.maxMonthlyAppointments()))
                // V1.0: TODAS true (Variante A — Bloque B). Cuando V1.5+ las diferencie por plan,
                // reemplazar literales por checks reales.
                .featureWhatsappAi(true)
                .featureRecordatorios(true)
                .featureMembresias(true)
                .featureLoyalty(true)
                .featureReports(true)
                .featureDynamicSlots(true)
                .build();
    }

    @Override
    public PlanCapacityLimits getEffectiveLimits(Company company) {
        Objects.requireNonNull(company, "company is required");
        // Invocar via selfProxy (no "this") para que Spring AOP intercepte @Cacheable.
        // Llamar this.capacityLimitsForPlan() bypassaría el proxy → cache no aplica.
        PlanCapacityLimits planDefault = selfProxy.capacityLimitsForPlan(company.getSubscriptionPlan());
        return applyOverride(planDefault, company.getCapacityLimitsOverrideJson());
    }

    // ─── Cached static lookup ───────────────────────────────────────────────────

    /**
     * Cache de límites estáticos por plan. Los valores no cambian sin redeploy del backend.
     * TTL específico en CacheConfig: 1h Redis / indefinido in-memory.
     *
     * <p><b>Self-invocation:</b> debe invocarse via {@code selfProxy.capacityLimitsForPlan()}
     * (inyectado en {@link #selfProxy}) para que el proxy AOP de Spring intercepte el
     * {@code @Cacheable}. Llamadas via {@code this.capacityLimitsForPlan()} bypassan el proxy.
     * (HIGH-4.21 fix — 2026-05-06)
     */
    @Override
    @Cacheable(value = "planCapacities", key = "#plan.name()")
    public PlanCapacityLimits capacityLimitsForPlan(SubscriptionPlan plan) {
        return PlanCapacityLimits.forPlan(plan);
    }

    // ─── Private check helpers ──────────────────────────────────────────────────

    private EntitlementCheckResult checkBranches(Company company) {
        PlanCapacityLimits limits = getEffectiveLimits(company);
        int max = limits.maxBranches();
        int current = (int) branchRepository.countByCompany_IdAndIsActiveTrue(company.getId());
        if (canConsumeOne(current, max)) {
            return EntitlementCheckResult.allowedWithUsage(current, max);
        }
        return EntitlementCheckResult.denied(current, max, buildBranchesDeniedMessage(company.getSubscriptionPlan(), max));
    }

    private EntitlementCheckResult checkRoomsPerBranch(Company company) {
        PlanCapacityLimits limits = getEffectiveLimits(company);
        int max = limits.maxRoomsPerBranch();
        int current = currentMaxRoomsInAnyBranch(company.getId());
        if (canConsumeOne(current, max)) {
            return EntitlementCheckResult.allowedWithUsage(current, max);
        }
        return EntitlementCheckResult.denied(current, max, buildRoomsDeniedMessage(company.getSubscriptionPlan(), max));
    }

    private EntitlementCheckResult checkProfessionals(Company company) {
        PlanCapacityLimits limits = getEffectiveLimits(company);
        int max = limits.maxProfessionals();
        int current = assignmentRepository.countByCompanyIdAndIsActive(company.getId(), true);
        if (canConsumeOne(current, max)) {
            return EntitlementCheckResult.allowedWithUsage(current, max);
        }
        return EntitlementCheckResult.denied(current, max, buildProfessionalsDeniedMessage(company.getSubscriptionPlan(), max));
    }

    private EntitlementCheckResult checkMonthlyAppointments(Company company) {
        PlanCapacityLimits limits = getEffectiveLimits(company);
        int max = limits.maxMonthlyAppointments();
        int current = currentMonthlyAppointments(company.getId());
        if (canConsumeOne(current, max)) {
            return EntitlementCheckResult.allowedWithUsage(current, max);
        }
        return EntitlementCheckResult.denied(current, max, buildAppointmentsDeniedMessage(company.getSubscriptionPlan(), max));
    }

    // ─── Helpers de conteo ──────────────────────────────────────────────────────

    private int currentMaxRoomsInAnyBranch(Long companyId) {
        List<Long> counts = roomRepository.activeRoomsCountPerBranchDesc(companyId);
        if (counts.isEmpty()) return 0;
        // El query ya viene ORDER BY DESC, primer elemento = max.
        return Math.toIntExact(Math.min(counts.get(0), Integer.MAX_VALUE));
    }

    private int currentMonthlyAppointments(Long companyId) {
        LocalDate now = LocalDate.now();
        LocalDate startOfMonth = now.withDayOfMonth(1);
        LocalDate endOfMonth = now.withDayOfMonth(now.lengthOfMonth());
        long count = appointmentRepository.countScheduledByCompanyAndDateBetween(
                companyId, startOfMonth, endOfMonth, null);
        return (int) Math.min(count, Integer.MAX_VALUE);
    }

    /** {@code true} si {@code current < max} o si {@code max == UNLIMITED}. */
    private static boolean canConsumeOne(int current, int max) {
        return max == PlanCapacityLimits.UNLIMITED || current < max;
    }

    // ─── Override JSON parsing ──────────────────────────────────────────────────

    /**
     * Aplica el override admin sobre los defaults del plan. Si el JSON está vacío/null/corrupto,
     * retorna {@code planDefault} sin override. NO loggea WARN en caso null/empty (caso normal);
     * SÍ loggea WARN si el JSON está corrupto (data drift que requiere atención).
     *
     * <p>Schema esperado del JSON:
     * <pre>
     * { "maxBranches": 5, "maxRoomsPerBranch": 10, "maxProfessionals": 25, "maxMonthlyAppointments": 9999 }
     * </pre>
     * Cualquier campo ausente NO se overridea (queda el default del plan).
     *
     * <p>HIGH-3 (D6 sec 4.6 fix 2026-04-28): validación defensiva R-19 style. Si un campo en el
     * JSON tiene valor < 1 (negativo o cero), se loggea WARN y se usa el default del plan en su lugar.
     * Previene que un admin accidentalmente setee '{"maxBranches": -5}' y bloquee a la empresa.
     */
    private PlanCapacityLimits applyOverride(PlanCapacityLimits planDefault, String overrideJson) {
        if (overrideJson == null || overrideJson.isBlank()) {
            return planDefault;
        }
        try {
            JsonNode node = objectMapper.readTree(overrideJson);
            int maxBranches = node.hasNonNull("maxBranches") ? node.get("maxBranches").asInt() : planDefault.maxBranches();
            int maxRooms = node.hasNonNull("maxRoomsPerBranch") ? node.get("maxRoomsPerBranch").asInt() : planDefault.maxRoomsPerBranch();
            int maxProfes = node.hasNonNull("maxProfessionals") ? node.get("maxProfessionals").asInt() : planDefault.maxProfessionals();
            int maxAppts = node.hasNonNull("maxMonthlyAppointments") ? node.get("maxMonthlyAppointments").asInt() : planDefault.maxMonthlyAppointments();

            // Validación defensiva: valores < 1 son inválidos → fallback a default del plan.
            if (maxBranches < 1) {
                log.warn("[Entitlement] capacityLimitsOverrideJson tiene maxBranches={} inválido, usando default del plan", maxBranches);
                maxBranches = planDefault.maxBranches();
            }
            if (maxRooms < 1) {
                log.warn("[Entitlement] capacityLimitsOverrideJson tiene maxRoomsPerBranch={} inválido, usando default del plan", maxRooms);
                maxRooms = planDefault.maxRoomsPerBranch();
            }
            if (maxProfes < 1) {
                log.warn("[Entitlement] capacityLimitsOverrideJson tiene maxProfessionals={} inválido, usando default del plan", maxProfes);
                maxProfes = planDefault.maxProfessionals();
            }
            if (maxAppts < 1) {
                log.warn("[Entitlement] capacityLimitsOverrideJson tiene maxMonthlyAppointments={} inválido, usando default del plan", maxAppts);
                maxAppts = planDefault.maxMonthlyAppointments();
            }

            return new PlanCapacityLimits(maxBranches, maxRooms, maxProfes, maxAppts);
        } catch (JsonProcessingException e) {
            // R-19 style defensive: bad data en DB no debe romper el flow del owner.
            // Fallback a defaults del plan + log para que se detecte data drift.
            log.warn("[Entitlement] capacityLimitsOverrideJson corrupted (falling back to plan defaults): {}",
                    e.getMessage());
            return planDefault;
        }
    }

    // ─── Mensajes en español listos-para-UI ─────────────────────────────────────

    private String buildBranchesDeniedMessage(SubscriptionPlan plan, int max) {
        return String.format(
                "Tu plan %s permite máximo %d sucursal%s. Actualizá tu plan desde /owner/billing para crear más.",
                planDisplayName(plan), max, max == 1 ? "" : "es");
    }

    private String buildRoomsDeniedMessage(SubscriptionPlan plan, int max) {
        return String.format(
                "Tu plan %s permite máximo %d sala%s por sucursal. Actualizá tu plan desde /owner/billing para sumar capacidad.",
                planDisplayName(plan), max, max == 1 ? "" : "s");
    }

    private String buildProfessionalsDeniedMessage(SubscriptionPlan plan, int max) {
        return String.format(
                "Tu plan %s permite máximo %d profesional%s. Actualizá tu plan desde /owner/billing para sumar más.",
                planDisplayName(plan), max, max == 1 ? "" : "es");
    }

    private String buildAppointmentsDeniedMessage(SubscriptionPlan plan, int max) {
        return String.format(
                "Tu plan %s permite máximo %d turnos por mes. Ya alcanzaste el cupo. Actualizá tu plan desde /owner/billing.",
                planDisplayName(plan), max);
    }

    /** Display name castellanizado del plan (Esencial / Asistente / Secretaria / Oficina). */
    private String planDisplayName(SubscriptionPlan plan) {
        return switch (plan) {
            case ESENCIAL -> "Esencial";
            case ASISTENTE -> "Asistente";
            case SECRETARIA -> "Secretaria";
            case OFICINA -> "Oficina";
        };
    }
}
