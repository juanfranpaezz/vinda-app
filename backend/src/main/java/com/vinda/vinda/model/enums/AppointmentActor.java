package com.vinda.vinda.model.enums;

/**
 * Quién ejecutó una acción sobre un turno (cancelar / reagendar).
 *
 * Refactor 2026-04-27 (REFACTOR_ROLES_PLAN_2026-04-27 Fase 7): introducido para
 * preservar la semántica que antes vivía en {@link UserRole} (CLIENT/OWNER/PROFESSIONAL).
 * El valor {@code CLIENT} no existe más en UserRole — pero el dominio "el cliente
 * final canceló su turno" sigue siendo distinto a "el negocio lo canceló". Este enum
 * captura esa distinción sin acoplarse a roles intra-empresa.
 *
 * Reglas de negocio asociadas (ver CancelAppointmentCommand + RescheduleAppointmentCommand):
 * - Si CLIENT: chequea ventanas de cancelación/reschedule, aplica strikes, no devuelve
 *   créditos en cancelación tardía, etc.
 * - Si OWNER/PROFESSIONAL: cancela sin penalty al cliente, devuelve créditos siempre.
 */
public enum AppointmentActor {
    /** El cliente final que tenía el turno. */
    CLIENT,
    /** El owner de la empresa. */
    OWNER,
    /** El profesional asignado al turno. */
    PROFESSIONAL,
    /** Acción automática del sistema (scheduler, hard-delete, etc). */
    SYSTEM
}
