package com.vinda.vinda.model.enums;

/**
 * Estado de la suscripción de una empresa en VINDA.
 *
 * Ciclo de vida:
 * - Toda empresa nueva arranca en TRIAL (30 días, D3 2026-04-19).
 * - Día 31 sin pago: TRIAL → SUSPENDED (scheduler diario, TrialExpiryScheduler).
 * - Owner paga: SUSPENDED/TRIAL → ACTIVE.
 * - Cobro falla: ACTIVE → PAST_DUE (reintentos); definitivamente: PAST_DUE → SUSPENDED.
 * - Owner cancela voluntariamente: ACTIVE → CANCELLED (acceso hasta fin de período pagado).
 *
 * TRIAL: empresa dentro del período gratuito de 30 días.
 * ACTIVE: trial terminó y está pagando — cobro recurrente exitoso.
 * PAST_DUE: último cobro falló, en período de reintento (post-launch con feature flag activo).
 * SUSPENDED: trial venció sin pago O cobros fallaron definitivamente — UI bloqueada modal.
 * CANCELLED: owner canceló, acceso vigente hasta fin de período pagado, luego SUSPENDED.
 */
public enum SubscriptionStatus {

    /**
     * Dentro del período de prueba gratuita (30 días desde subscriptionStartedAt).
     * Acceso completo al plan seleccionado.
     */
    TRIAL,

    /**
     * Pagando activamente. Cobro recurrente habilitado por feature flag.
     */
    ACTIVE,

    /**
     * Último cobro falló. Período de reintento activo.
     * Aplica solo cuando vinda.billing.auto-charge.enabled=true (post-monotributo).
     */
    PAST_DUE,

    /**
     * Cuenta suspendida: trial venció sin pago O cobros fallaron definitivamente.
     * Login permitido, pero UI principal bloqueada con modal "Reactivá tu cuenta".
     * Sin grace period (D3 2026-04-19).
     */
    SUSPENDED,

    /**
     * Owner canceló voluntariamente.
     * Acceso vigente hasta fin del período pagado, luego transiciona a SUSPENDED.
     */
    CANCELLED,

    /**
     * B04 transitional state (2026-04-21): reactivate initiated, MP preapproval POST in flight,
     * awaiting webhook confirmation before flipping to ACTIVE.
     *
     * State semantics: NO billing access granted yet — treated like SUSPENDED by SuspensionGateFilter
     * (blocked from /api/owner/** and /api/professional/** except whitelisted billing/auth paths).
     * Owner can still reach /api/owner/billing/** to see "Procesando pago..." UI.
     *
     * Transitions:
     *   SUSPENDED/CANCELLED + flag ON + hasCard -> PENDING_PAYMENT (reactivate endpoint, B04)
     *   PENDING_PAYMENT -> ACTIVE   (MP webhook: preapproval.authorized)
     *   PENDING_PAYMENT -> CANCELLED (MP webhook: preapproval.cancelled/rejected)
     *   PENDING_PAYMENT -> CANCELLED (PendingReactivationTimeoutScheduler: >24h stuck)
     *
     * References: B03_B04_ARCH_PLAN §C.2, B03_B04_BENCHMARK §B.1 (Stripe "processing" /
     * Chargebee "IN_PROGRESS" / MP "pending" analog).
     */
    PENDING_PAYMENT
}
