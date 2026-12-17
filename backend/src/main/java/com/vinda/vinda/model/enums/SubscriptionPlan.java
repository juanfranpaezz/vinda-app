package com.vinda.vinda.model.enums;

/**
 * Plan de suscripción de una empresa en VINDA (Pricing V3 — 2026-04-19).
 *
 * AGENDA fue renombrado a ESENCIAL. Precio nuevo: $9.900/mes (antes $0).
 * DB migration: UPDATE companies SET subscription_plan='ESENCIAL' WHERE subscription_plan='AGENDA'
 * (ejecutar manualmente en VPS al desplegar Fase A — ver DEPLOY_NOTES_2026-04-19.md).
 *
 * | Plan       | Precio      | Profesionales | Turnos/mes  | Features clave                                     |
 * |------------|-------------|---------------|-------------|-----------------------------------------------------|
 * | ESENCIAL   | $9.900/mes  | 1             | 50          | Calendario + reservas básicas + 30d trial           |
 * | ASISTENTE  | $29.900/mes | 3             | Ilimitados  | + IA (WA + app) + recordatorios + analytics básico  |
 * | SECRETARIA | $59.900/mes | 10            | Ilimitados  | + Gestión clientes + notas + membresías/créditos    |
 * | OFICINA    | $99.900/mes | Ilimitados    | Ilimitados  | + Finanzas + multi-sucursal + soporte prioritario   |
 */
public enum SubscriptionPlan {

    /**
     * Plan Esencial — $9.900/mes (renombrado desde AGENDA, D1 2026-04-19).
     * Máximo 1 profesional y 50 turnos por mes.
     * Incluye: calendario + reservas online básicas + 30 días de trial gratuito.
     */
    ESENCIAL,

    /**
     * Plan Asistente — $29.900/mes.
     * Máximo 3 profesionales, turnos ilimitados.
     * Incluye: asistente IA (WA + app), recordatorios automáticos, analytics básico.
     */
    ASISTENTE,

    /**
     * Plan Secretaria — $59.900/mes.
     * Máximo 10 profesionales, turnos ilimitados.
     * Incluye: gestión de clientes, notas, smart scheduling, membresías y créditos.
     */
    SECRETARIA,

    /**
     * Plan Oficina — $99.900/mes.
     * Profesionales y turnos ilimitados.
     * Incluye: módulo de finanzas, multi-sucursal, soporte prioritario, branding personalizado.
     */
    OFICINA
}
