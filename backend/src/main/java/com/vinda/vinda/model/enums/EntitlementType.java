package com.vinda.vinda.model.enums;

/**
 * Tipos de operación que el {@code EntitlementService} sabe verificar contra el plan
 * de suscripción de una empresa (Pricing V4 — D6.1 2026-04-28).
 *
 * <p>Dos categorías:
 * <ul>
 *   <li><b>Capacidad cuantitativa</b>: consume un cupo numérico (sucursales, salas,
 *       profesionales, turnos por mes). El check compara uso actual vs límite del plan
 *       (con override admin opcional vía {@code Company.capacityLimitsOverrideJson}).</li>
 *   <li><b>Feature cualitativa</b>: switch on/off (WhatsApp AI, recordatorios, membresías…).
 *       En V1.0 (Variante A — Bloque B Decisiones CEO 2026-04-27) <b>todas son TRUE para los
 *       4 planes</b>, pero el enum se mantiene scaffolded para V1.5+ donde se diferenciarán.</li>
 * </ul>
 *
 * <p>Convenciones:
 * <ul>
 *   <li>{@code MAX_*} = límite numérico que un controller puede consultar para mostrar barra de uso.</li>
 *   <li>{@code ADD_*} / {@code CREATE_*} = acción inminente que el caller quiere validar
 *       (delega a la dimensión correspondiente: {@code ADD_BRANCH} verifica
 *       {@code MAX_SUCURSALES}).</li>
 *   <li>{@code FEATURE_*} = capability flag, retornan {@code allowed=true} en V1.0.</li>
 * </ul>
 */
public enum EntitlementType {

    // ─── Capacidades cuantitativas (límites numéricos) ──────────────────────────

    /** Máximo de sucursales (Branch) que el plan permite crear. */
    MAX_SUCURSALES,

    /** Máximo de salas (Room) por sucursal. El check evalúa contra la sucursal con más salas. */
    MAX_SALAS_POR_SUCURSAL,

    /** Máximo de profesionales activos asignados a la empresa (count distintos). */
    MAX_PROFESIONALES,

    /** Máximo de turnos por mes calendario (limita ESENCIAL = 50, otros ilimitado). */
    MAX_TURNOS_POR_MES,

    // ─── Acciones inminentes (caller pide validar antes de mutar) ───────────────

    /** Crear una nueva Branch — delega a {@link #MAX_SUCURSALES}. */
    ADD_BRANCH,

    /** Crear una nueva Room dentro de una Branch — delega a {@link #MAX_SALAS_POR_SUCURSAL}. */
    ADD_ROOM_TO_BRANCH,

    /** Asignar nuevo profesional a la empresa — delega a {@link #MAX_PROFESIONALES}. */
    ADD_PROFESSIONAL,

    /** Crear nuevo turno (Appointment no AVAILABLE) — delega a {@link #MAX_TURNOS_POR_MES}. */
    CREATE_APPOINTMENT,

    // ─── Features cualitativas (V1.0: TRUE en todos los planes — Variante A) ────
    // V1.5+: el mapping per-plan vivirá en EntitlementServiceImpl. Mantener enum scaffolded
    // evita romper callers cuando se diferencien.

    FEATURE_WHATSAPP_AI,
    FEATURE_RECORDATORIOS,
    FEATURE_MEMBRESIAS,
    FEATURE_LOYALTY,
    FEATURE_REPORTS,
    FEATURE_DYNAMIC_SLOTS
}
