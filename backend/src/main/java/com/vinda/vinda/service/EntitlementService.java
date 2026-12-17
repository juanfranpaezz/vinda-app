package com.vinda.vinda.service;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.dto.plan.EntitlementsSummaryDTO;
import com.vinda.vinda.model.entitlement.EntitlementCheckResult;
import com.vinda.vinda.model.entitlement.PlanCapacityLimits;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.EntitlementType;
import com.vinda.vinda.model.enums.SubscriptionPlan;

/**
 * Servicio central de gating de capacidades + features (Pricing V4 — D6.1 2026-04-28).
 *
 * <p>Punto único de verdad para "¿la empresa X puede hacer la operación Y bajo su plan?".
 * Reemplaza checks ad-hoc dispersos. {@code PlanLimitService} se mantiene para
 * compatibilidad y delega operaciones legacy (WAB sessions). En V1.5+
 * {@code PlanLimitService} probablemente se absorbe acá.
 *
 * <p>Características:
 * <ul>
 *   <li><b>Multi-tenant safe</b>: la empresa se pasa explícitamente como argumento;
 *       el caller debe haber resuelto el tenant antes (típicamente vía
 *       {@code UserCompanyContextService}). R-04.</li>
 *   <li><b>Override per-empresa</b>: si {@link Company#getCapacityLimitsOverrideJson()}
 *       está poblado, sus valores se aplican sobre los del plan default
 *       ({@link PlanCapacityLimits#forPlan}). Útil para clientes Enterprise pre-V1.5.</li>
 *   <li><b>Cache</b>: los límites estáticos por plan se cachean (no cambian sin deploy).
 *       El uso actual NUNCA se cachea (siempre fresh DB count).</li>
 * </ul>
 *
 * <p>Patrón de uso recomendado (inline en services, NO aspect — ver §4.4 plan PO):
 * <pre>
 * entitlementService.enforce(company, EntitlementType.ADD_PROFESSIONAL);
 * // si no lanzó → continuar con la lógica
 * </pre>
 */
public interface EntitlementService {

    /**
     * Pregunta si la empresa puede ejecutar la operación. Pure check, no side effects.
     *
     * @param company empresa (no-null) — caller debe garantizar que viene del JWT context (R-04)
     * @param type    operación / capacidad / feature a verificar
     * @return resultado con allowed + uso actual + límite + reason (si denied)
     */
    EntitlementCheckResult check(Company company, EntitlementType type);

    /**
     * Versión "throw-or-pass" del check: lanza {@link BadRequestException} si no permitido.
     * Use en services/controllers donde el deny debe abortar la transacción.
     *
     * @throws BadRequestException con mensaje en español si la operación no es permitida.
     */
    void enforce(Company company, EntitlementType type);

    /**
     * Atajo no-throwing para {@code check(company, type).allowed()}.
     * Útil para deshabilitar botones en UI sin necesidad de propagar el reason.
     */
    boolean isAllowed(Company company, EntitlementType type);

    /**
     * Devuelve el límite numérico aplicable a la empresa para una capacidad cuantitativa.
     *
     * <p>Para tipos cuantitativos ({@code MAX_*}): retorna el límite efectivo (override admin
     * sobre default del plan).
     *
     * <p>Para tipos {@code ADD_*} / {@code CREATE_*}: retorna el límite de la dimensión
     * subyacente.
     *
     * <p>Para tipos {@code FEATURE_*}: retorna {@link PlanCapacityLimits#UNLIMITED}
     * (semántica "feature está prendida, no hay tope").
     *
     * @return entero positivo o {@link PlanCapacityLimits#UNLIMITED}
     */
    int getLimit(Company company, EntitlementType type);

    /**
     * Resumen agregado de límites + uso actual de TODAS las dimensiones.
     * Endpoint UI: barras de progreso del panel del owner.
     */
    EntitlementsSummaryDTO getSummary(Company company);

    /**
     * Devuelve los límites efectivos del plan + override admin para la empresa.
     * Util para wizard de onboarding (preview lo que el usuario "compró").
     *
     * <p>Si {@code Company.capacityLimitsOverrideJson} está vacío, equivale a
     * {@link PlanCapacityLimits#forPlan(SubscriptionPlan) PlanCapacityLimits.forPlan(company.subscriptionPlan)}.
     */
    PlanCapacityLimits getEffectiveLimits(Company company);

    /**
     * Lookup cacheado de límites estáticos por plan.
     *
     * <p>Expuesto en la interface para que el self-proxy {@code @Autowired @Lazy}
     * en {@link com.vinda.vinda.service.impl.EntitlementServiceImpl} pueda invocarlo
     * pasando por el Spring AOP proxy (necesario para que {@code @Cacheable} funcione).
     * Las invocaciones directas via {@code this.capacityLimitsForPlan()} bypassarían el proxy.
     * (HIGH-4.21 fix — 2026-05-06)
     */
    PlanCapacityLimits capacityLimitsForPlan(SubscriptionPlan plan);
}
