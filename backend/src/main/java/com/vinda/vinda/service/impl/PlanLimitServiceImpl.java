package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.dto.plan.PlanLimitsDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.service.PlanLimitService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Implementación del servicio de límites por plan de suscripción.
 *
 * Lógica de negocio:
 * - Límites de profesionales: conteo de asignaciones activas (isActive=true).
 * - Límites de turnos: conteo de turnos no-AVAILABLE en el mes calendario actual.
 * - Mensajes de error en español con indicación del plan superior.
 *
 * Planes y límites:
 * - ESENCIAL    (free):       1 profesional,   50 turnos/mes
 * - ASISTENTE ($29.900):    3 profesionales, ilimitados
 * - SECRETARIA($59.900):   10 profesionales, ilimitados
 * - OFICINA   ($99.900):   ilimitados,       ilimitados
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlanLimitServiceImpl implements PlanLimitService {

    private final ProfessionalCompanyAssignmentRepository assignmentRepository;
    private final AppointmentRepository appointmentRepository;
    private final CompanyRepository companyRepository;

    // ──── Constantes de límites ────────────────────────────────────────────────

    private static final int ESENCIAL_MAX_PROFESSIONALS     = 1;
    private static final int ASISTENTE_MAX_PROFESSIONALS  = 3;
    private static final int SECRETARIA_MAX_PROFESSIONALS = 10;
    private static final int UNLIMITED = Integer.MAX_VALUE;

    private static final int ESENCIAL_MAX_MONTHLY_APPOINTMENTS = 50;

    // WAB session limits by plan (D 2026-04-19)
    // CEO NOTE: estas constantes son estimaciones AI (4 convos/mes/consumer × consumers/negocio).
    // Validar con datos reales post-launch y ajustar en V1.1 si el catálogo D muestra patrones distintos.
    // Variante A (CEO 2026-04-28, D6 HIGH-6 Opción A): ESENCIAL accede a catálogo D con límite = ASISTENTE.
    // Coherente con EntitlementService.FEATURE_WHATSAPP_AI = allowedUnlimited() para todos los planes.
    private static final int ESENCIAL_MAX_WAB_SESSIONS    = 200;  // Variante A: igual a ASISTENTE (D6 HIGH-6, 2026-04-28)
    private static final int ASISTENTE_MAX_WAB_SESSIONS   = 200;  // ~6-7 sesiones/día
    private static final int SECRETARIA_MAX_WAB_SESSIONS  = 500;  // ~16 sesiones/día
    private static final int OFICINA_MAX_WAB_SESSIONS     = 2000; // ~66 sesiones/día

    // ──── Límites por plan ─────────────────────────────────────────────────────

    @Override
    public int getMaxProfessionals(SubscriptionPlan plan) {
        return switch (plan) {
            case ESENCIAL     -> ESENCIAL_MAX_PROFESSIONALS;
            case ASISTENTE  -> ASISTENTE_MAX_PROFESSIONALS;
            case SECRETARIA -> SECRETARIA_MAX_PROFESSIONALS;
            case OFICINA    -> UNLIMITED;
        };
    }

    @Override
    public int getMaxMonthlyAppointments(SubscriptionPlan plan) {
        return switch (plan) {
            case ESENCIAL                          -> ESENCIAL_MAX_MONTHLY_APPOINTMENTS;
            case ASISTENTE, SECRETARIA, OFICINA  -> UNLIMITED;
        };
    }

    // ──── Validaciones (lanzan excepción si se supera el límite) ──────────────

    /**
     * @deprecated Pricing V4 D6.1 (2026-04-28): migrar a
     *     {@code EntitlementService.enforce(company, EntitlementType.ADD_PROFESSIONAL)}.
     */
    @Deprecated(since = "D6.1", forRemoval = false)
    @Override
    @Transactional(readOnly = true)
    public void validateProfessionalLimit(Company company) {
        int maxAllowed = getMaxProfessionals(company.getSubscriptionPlan());
        if (maxAllowed == UNLIMITED) {
            return;
        }

        int current = assignmentRepository.countByCompanyIdAndIsActive(company.getId(), true);
        if (current >= maxAllowed) {
            String errorMsg = buildProfessionalLimitMessage(company.getSubscriptionPlan(), maxAllowed, current);
            log.warn("[PlanLimit] Company {} (plan={}) reached professional limit: {}/{}",
                    company.getId(), company.getSubscriptionPlan(), current, maxAllowed);
            throw new BadRequestException(errorMsg);
        }
    }

    /**
     * @deprecated Pricing V4 D6.1 (2026-04-28): migrar a
     *     {@code EntitlementService.enforce(company, EntitlementType.CREATE_APPOINTMENT)}.
     *     Último caller interno: AppointmentServiceImpl (migrado cp0-d-4).
     */
    @Deprecated(since = "D6.1", forRemoval = false)
    @Override
    @Transactional(readOnly = true)
    public void validateAppointmentLimit(Company company) {
        int maxAllowed = getMaxMonthlyAppointments(company.getSubscriptionPlan());
        if (maxAllowed == UNLIMITED) {
            return;
        }

        int current = currentMonthlyAppointments(company.getId());
        if (current >= maxAllowed) {
            String errorMsg = buildAppointmentLimitMessage(company.getSubscriptionPlan(), maxAllowed, current);
            log.warn("[PlanLimit] Company {} (plan={}) reached monthly appointment limit: {}/{}",
                    company.getId(), company.getSubscriptionPlan(), current, maxAllowed);
            throw new BadRequestException(errorMsg);
        }
    }

    // ──── Consultas de estado ──────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public boolean canAddProfessional(Company company) {
        int maxAllowed = getMaxProfessionals(company.getSubscriptionPlan());
        if (maxAllowed == UNLIMITED) {
            return true;
        }
        int current = assignmentRepository.countByCompanyIdAndIsActive(company.getId(), true);
        return current < maxAllowed;
    }

    @Override
    @Transactional(readOnly = true)
    public PlanLimitsDTO getPlanLimits(Company company) {
        SubscriptionPlan plan = company.getSubscriptionPlan();
        int maxProf = getMaxProfessionals(plan);
        int maxAppts = getMaxMonthlyAppointments(plan);

        int currentProf = assignmentRepository.countByCompanyIdAndIsActive(company.getId(), true);
        int currentAppts = currentMonthlyAppointments(company.getId());

        return PlanLimitsDTO.builder()
                .plan(plan)
                .maxProfessionals(maxProf)
                .currentProfessionals(currentProf)
                .maxMonthlyAppointments(maxAppts)
                .currentMonthlyAppointments(currentAppts)
                .canAddProfessional(maxProf == UNLIMITED || currentProf < maxProf)
                .canCreateAppointment(maxAppts == UNLIMITED || currentAppts < maxAppts)
                .build();
    }

    // ──── Helpers privados ─────────────────────────────────────────────────────

    /**
     * Cuenta los turnos del mes calendario actual para una empresa.
     * Excluye los slots AVAILABLE (no reservados).
     */
    private int currentMonthlyAppointments(Long companyId) {
        LocalDate now = LocalDate.now();
        LocalDate startOfMonth = now.withDayOfMonth(1);
        LocalDate endOfMonth = now.withDayOfMonth(now.lengthOfMonth());

        long count = appointmentRepository.countScheduledByCompanyAndDateBetween(
                companyId, startOfMonth, endOfMonth, null);
        return (int) Math.min(count, Integer.MAX_VALUE);
    }

    private String buildProfessionalLimitMessage(SubscriptionPlan plan, int max, int current) {
        return switch (plan) {
            case ESENCIAL -> String.format(
                    "Tu plan Esencial permite máximo 1 profesional. " +
                    "Ya tenés %d profesional activo. " +
                    "Actualizá a Asistente para agregar hasta 3 profesionales.", current);
            case ASISTENTE -> String.format(
                    "Tu plan Asistente permite máximo 3 profesionales. " +
                    "Ya tenés %d profesionales activos. " +
                    "Actualizá a Secretaria para agregar hasta 10 profesionales.", current);
            case SECRETARIA -> String.format(
                    "Tu plan Secretaria permite máximo 10 profesionales. " +
                    "Ya tenés %d profesionales activos. " +
                    "Actualizá a Oficina para profesionales ilimitados.", current);
            default -> String.format(
                    "Límite de profesionales alcanzado (%d/%d).", current, max);
        };
    }

    private String buildAppointmentLimitMessage(SubscriptionPlan plan, int max, int current) {
        return switch (plan) {
            case ESENCIAL -> String.format(
                    "Tu plan Esencial permite máximo 50 turnos por mes. " +
                    "Ya tenés %d turnos este mes. " +
                    "Actualizá a Asistente para turnos ilimitados.", current);
            default -> String.format(
                    "Límite mensual de turnos alcanzado (%d/%d).", current, max);
        };
    }

    // ──── WAB Session Limits (D 2026-04-19) ───────────────────────────────────

    @Override
    public int getMaxWabSessions(SubscriptionPlan plan) {
        return switch (plan) {
            case ESENCIAL    -> ESENCIAL_MAX_WAB_SESSIONS;
            case ASISTENTE   -> ASISTENTE_MAX_WAB_SESSIONS;
            case SECRETARIA  -> SECRETARIA_MAX_WAB_SESSIONS;
            case OFICINA     -> OFICINA_MAX_WAB_SESSIONS;
        };
    }

    @Override
    @Transactional(readOnly = true)
    public void validateWabSessionAvailable(Company company) {
        // Override manual tiene prioridad sobre el límite del plan
        int limit = company.effectiveWabLimit(getMaxWabSessions(company.getSubscriptionPlan()));

        // Guarda defensiva: si override manual lleva el límite a 0 (o negativo), bloquear con mensaje claro.
        // Con Variante A (D6 HIGH-6 2026-04-28) ningún plan tiene límite 0 en la constante, pero un admin
        // podría setear un override manual a 0 para suspender acceso a catálogo D en un negocio específico.
        if (limit <= 0) {
            throw new BadRequestException(
                "Este negocio tiene acceso a WhatsApp AI suspendido por configuración. Contactá al soporte.");
        }

        int used = company.getWabSessionsUsedCurrentMonth();
        if (used >= limit) {
            log.warn("[WabLimit] Company {} (plan={}) reached WAB session limit: {}/{}",
                    company.getId(), company.getSubscriptionPlan(), used, limit);
            throw new BadRequestException(String.format(
                "Este negocio superó su cupo mensual de consultas automáticas por VINDA (%d/%d). " +
                "El cupo se renueva el día 1 del mes. " +
                "Podés contactar al negocio directamente en: %s",
                used, limit,
                company.getPhone() != null ? company.getPhone() : "el número publicado en su perfil"));
        }
    }

    @Override
    @Transactional
    public void incrementWabSessionsUsed(Company company) {
        // Atomic increment via native UPDATE — evita race condition cuando múltiples mensajes WA
        // llegan en paralelo para el mismo negocio (peak hours, campañas de recordatorio masivas)
        companyRepository.incrementWabSessionsUsed(company.getId());
        log.debug("[WabLimit] Incremented WAB sessions for company {} ({})",
                company.getId(), company.getName());
    }
}
