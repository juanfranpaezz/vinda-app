package com.vinda.vinda.service;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.dto.plan.PlanLimitsDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.SubscriptionPlan;

/**
 * Servicio que verifica y hace cumplir los límites de cada plan de suscripción.
 *
 * Planes:
 * - ESENCIAL   ($9.900):     1 profesional,   50 turnos/mes
 * - ASISTENTE  ($29.900):    3 profesionales, ilimitados
 * - SECRETARIA ($59.900):   10 profesionales, ilimitados
 * - OFICINA    ($99.900):   ilimitados,        ilimitados
 */
public interface PlanLimitService {

    /**
     * Valida que la empresa pueda agregar un profesional más según su plan.
     *
     * @param company Empresa a validar
     * @throws com.vinda.vinda.exception.BadRequestException si el límite fue alcanzado,
     *         con mensaje en español indicando cómo actualizarse.
     * @deprecated Pricing V4 D6.1 (2026-04-28): usar
     *     {@code EntitlementService.enforce(company, EntitlementType.ADD_PROFESSIONAL)}.
     *     Esta versión queda solo como referencia mientras otros callers WAB legacy
     *     no se migran. Sin callers internos restantes desde commit cp0-d-3.
     */
    @Deprecated(since = "D6.1", forRemoval = false)
    void validateProfessionalLimit(Company company);

    /**
     * Valida que la empresa pueda crear un turno más en el mes actual.
     *
     * @param company Empresa a validar
     * @throws com.vinda.vinda.exception.BadRequestException si el límite mensual fue alcanzado,
     *         con mensaje en español indicando cómo actualizarse.
     * @deprecated Pricing V4 D6.1 (2026-04-28): usar
     *     {@code EntitlementService.enforce(company, EntitlementType.CREATE_APPOINTMENT)}.
     *     Último caller interno migrado en cp0-d-4 (AppointmentServiceImpl:128).
     */
    @Deprecated(since = "D6.1", forRemoval = false)
    void validateAppointmentLimit(Company company);

    /**
     * Retorna el resumen del plan con uso actual vs límites.
     *
     * @param company Empresa
     * @return DTO con plan, límites y uso actual
     */
    PlanLimitsDTO getPlanLimits(Company company);

    /**
     * Indica si la empresa puede agregar un profesional más sin lanzar excepción.
     *
     * @param company Empresa
     * @return true si puede agregar
     */
    boolean canAddProfessional(Company company);

    /**
     * Retorna el máximo de profesionales permitidos para un plan dado.
     * Integer.MAX_VALUE = ilimitado.
     *
     * @param plan Plan de suscripción
     * @return Límite de profesionales
     */
    int getMaxProfessionals(SubscriptionPlan plan);

    /**
     * Retorna el máximo de turnos mensuales permitidos para un plan dado.
     * Integer.MAX_VALUE = ilimitado.
     *
     * @param plan Plan de suscripción
     * @return Límite de turnos por mes
     */
    int getMaxMonthlyAppointments(SubscriptionPlan plan);

    // ==================== WAB SESSION LIMITS (D 2026-04-19) ====================

    /**
     * Retorna el máximo de sesiones WAB (WhatsApp AI Booking) permitidas por mes para un plan.
     *
     * Límites WAB por plan (D 2026-04-19):
     *   ESENCIAL     → 0    (no participa en catálogo D — enrollment gate A-18)
     *   ASISTENTE    → 200  (~6-7 sesiones/día)
     *   SECRETARIA   → 500  (~16 sesiones/día)
     *   OFICINA      → 2000 (~66 sesiones/día)
     *
     * NOTA CEO: estos números son estimaciones AI basadas en D_EMPRESARIAL sección B
     * (4 convos/mes/consumer × consumers-por-negocio). Validar con datos reales post-launch.
     *
     * @param plan Plan de suscripción
     * @return límite de sesiones WAB por mes (0 = plan no habilitado para catálogo D)
     */
    int getMaxWabSessions(SubscriptionPlan plan);

    /**
     * Valida que la empresa pueda consumir una sesión WAB adicional este mes.
     * Tiene en cuenta el override manual (Company.wabSessionsLimitCurrentMonth) sobre el límite del plan.
     *
     * @param company Empresa a validar
     * @throws BadRequestException si el cupo mensual fue alcanzado, con mensaje en español
     *         indicando al consumidor que el negocio superó su cuota y cómo contactarlo directamente
     */
    void validateWabSessionAvailable(Company company);

    /**
     * Incrementa el contador de sesiones WAB usadas en el mes actual para una empresa.
     * Llamado por WabRateLimitAspect DESPUÉS de ejecutar exitosamente una acción de booking.
     * Operación atómica: usa query nativa vía CompanyConsumerLinkRepository para evitar race condition.
     *
     * @param company Empresa cuyo contador se incrementa
     */
    void incrementWabSessionsUsed(Company company);
}
