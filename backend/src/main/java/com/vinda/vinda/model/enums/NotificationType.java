package com.vinda.vinda.model.enums;

/**
 * Tipos de notificaciones en el sistema.
 * 
 * Usado con Strategy Pattern - cada tipo tiene su propia estrategia de procesamiento.
 * Permite extensibilidad para agregar nuevos tipos de notificaciones sin modificar código existente.
 * 
 * Aplica Open/Closed Principle (SOLID).
 */
public enum NotificationType {
    /**
     * Invitación para ser profesional en una empresa.
     * Requiere acción del usuario (aceptar/rechazar).
     */
    PROFESSIONAL_INVITATION,
    
    /**
     * Invitación aceptada por el profesional.
     * Notifica al owner que el profesional aceptó unirse.
     */
    INVITATION_ACCEPTED,
    
    /**
     * Invitación rechazada por el profesional.
     * Notifica al owner que el profesional rechazó la invitación.
     */
    INVITATION_REJECTED,
    
    /**
     * Recordatorio de turno próximo.
     * Solo informativa, puede tener acción (ver turno).
     */
    APPOINTMENT_REMINDER,
    
    /**
     * Turno confirmado.
     * Solo informativa.
     */
    APPOINTMENT_CONFIRMED,
    
    /**
     * Turno cancelado.
     * Solo informativa.
     */
    APPOINTMENT_CANCELLED,
    
    /**
     * Cambio en horario de profesional.
     * Solo informativa para clientes con turnos afectados.
     */
    SCHEDULE_CHANGED,
    
    /**
     * Solicitud de cambio de horario por parte del owner.
     * Requiere acción del profesional (aprobar/rechazar).
     */
    SCHEDULE_CHANGE_REQUEST,
    
    /**
     * Professional aprobó cambio de horario.
     * Notifica al owner que el cambio fue aprobado y aplicado.
     */
    SCHEDULE_CHANGE_APPROVED,
    
    /**
     * Professional rechazó cambio de horario.
     * Notifica al owner que el cambio fue rechazado.
     */
    SCHEDULE_CHANGE_REJECTED,
    
    /**
     * Owner actualizó horarios directamente (con permisos completos).
     * Solo informativa para el profesional.
     */
    SCHEDULE_UPDATED_DIRECTLY,
    
    /**
     * Nueva asignación a sala.
     * Owner asignó al profesional a trabajar en una sala específica.
     * REQUIERE ACCIÓN: Profesional debe aceptar/rechazar.
     */
    ROOM_SCHEDULE_ASSIGNED,
    
    /**
     * Profesional aceptó asignación de sala.
     * Notifica al owner que el profesional aceptó y los horarios se sincronizaron.
     * Solo informativa para owner.
     */
    ROOM_ASSIGNMENT_ACCEPTED,
    
    /**
     * Profesional rechazó asignación de sala.
     * Notifica al owner que el profesional rechazó la asignación.
     * Solo informativa para owner.
     */
    ROOM_ASSIGNMENT_REJECTED,
    
    /**
     * Profesional solicitó cambio en asignación de sala.
     * Puede ser: cancelar, modificar horario, o remover día.
     * REQUIERE ACCIÓN: Owner debe aprobar/rechazar.
     */
    ROOM_ASSIGNMENT_CHANGE_REQUESTED,
    
    /**
     * Owner aprobó solicitud de cambio.
     * Notifica al profesional que su solicitud fue aprobada y aplicada.
     * Solo informativa para profesional.
     */
    ROOM_ASSIGNMENT_CHANGE_APPROVED,
    
    /**
     * Owner rechazó solicitud de cambio.
     * Notifica al profesional que su solicitud fue rechazada.
     * Solo informativa para profesional.
     */
    ROOM_ASSIGNMENT_CHANGE_REJECTED,
    
    /**
     * Mensaje del sistema.
     * Solo informativa.
     */
    SYSTEM_MESSAGE,

    // ── Hijos / Familiares (V1.0 #8 - Fase 3) ────────────────────────────────

    /**
     * Solicitud de tutela enviada a un familiar con cuenta VINDA.
     * El tutor quiere registrar al destinatario como su familiar dependiente.
     * REQUIERE ACCIÓN: aceptar o rechazar la solicitud.
     */
    FAMILY_TUTOR_REQUEST,

    /**
     * El familiar aceptó la solicitud de tutela.
     * Notifica al tutor que el vínculo fue confirmado.
     */
    FAMILY_REQUEST_ACCEPTED,

    /**
     * El familiar rechazó la solicitud de tutela.
     * Notifica al tutor que el vínculo fue rechazado.
     */
    FAMILY_REQUEST_REJECTED,

    /**
     * El familiar revocó el acceso del tutor.
     * Notifica al tutor que el familiar revocó un vínculo previamente aceptado.
     */
    FAMILY_ACCESS_REVOKED,

    // ── Muro de Empresa (Sprint 2 #10) ───────────────────────────────────────

    /**
     * La empresa publicó una novedad en su muro.
     * Notifica a todos los usuarios que tienen la empresa en favoritos.
     * Solo informativa.
     */
    COMPANY_UPDATE,

    // ── Recordatorios automáticos (Sprint 2 #4) ──────────────────────────────

    /**
     * Recordatorio de turno dirigido al PROFESIONAL.
     * Generado por el cron job de recordatorios.
     * Solo informativa.
     */
    PROFESSIONAL_APPOINTMENT_REMINDER,

    /**
     * Resumen diario de agenda para el OWNER.
     * Se envía cada mañana con el conteo de turnos del día siguiente.
     * Solo informativa.
     */
    OWNER_DAILY_SUMMARY,

    // ── Waitlist / Lista de espera (Sprint 2 #15-16) ─────────────────────────

    /**
     * Se liberó un turno disponible para un usuario en lista de espera.
     * Puede ser por cancelación o creación de nuevos turnos.
     * REQUIERE ACCIÓN: aceptar o rechazar el turno ofrecido.
     */
    WAITLIST_SLOT_AVAILABLE,

    // ── Ausencia de profesional (Sprint 3 #23, rediseño Sprint 4) ───────────────

    /**
     * El profesional registró una ausencia que afecta turnos confirmados del cliente.
     * REQUIERE ACCIÓN: reprogramar o cancelar.
     * Plazo configurable por empresa; pasado ese plazo el turno se cancela automáticamente.
     */
    PROFESSIONAL_ABSENCE,

    /** Profesional solicitó ausencia; notifica a owner/supervisor para aprobar o rechazar. */
    ABSENCE_REQUEST_PENDING,

    /** Owner/supervisor aprobó la solicitud de ausencia. Notifica al profesional. */
    ABSENCE_APPROVED,

    /** Owner/supervisor rechazó la solicitud de ausencia. Notifica al profesional. */
    ABSENCE_REJECTED,

    /** Owner/supervisor registró una ausencia en nombre del profesional. Notifica al profesional. */
    ABSENCE_REGISTERED_BY_OWNER,

    /** Turno cancelado automáticamente por timeout de ausencia. Notifica al cliente (informativa). */
    ABSENCE_AUTO_CANCELLED,

    // ── Chat (Sprint 4 #25 v2) ───────────────────────────────────────────────

    /** Nuevo mensaje en un chat. Notifica al destinatario (cliente o staff). Informativa. */
    CHAT_NEW_MESSAGE,

    // ── Membresía con créditos ─────────────────────────────────────────────

    /** Al cliente le quedan 2 créditos o menos. Informativa. */
    CREDIT_LOW,

    /** Los créditos del cliente vencen en 5 días. Informativa. */
    CREDIT_EXPIRING,

    /** Los créditos del cliente vencieron. Informativa. */
    CREDIT_EXPIRED,

    /** Se devolvieron créditos al cliente (cancelación por owner/profesional o en plazo). Informativa. */
    CREDIT_REFUNDED,

    // ── Clases fijas ───────────────────────────────────────────────────────

    /** Cliente se inscribió exitosamente a una clase fija. Informativa. */
    FIXED_CLASS_ENROLLED,

    /** Recordatorio de que el periodo de la clase fija está por terminar. Informativa. */
    FIXED_CLASS_RENEWAL_REMINDER,

    /** La inscripción a clase fija se renovó automáticamente. Informativa. */
    FIXED_CLASS_RENEWED,

    /** La inscripción a clase fija se canceló por no-pago. Informativa. */
    FIXED_CLASS_CANCELLED_NONPAYMENT,

    /** Una sesión de clase fija se canceló por ausencia del profesional sin suplente. Informativa. */
    FIXED_CLASS_SESSION_CANCELLED,

    // ── Calendario personal (cliente) ──────────────────────────────────────

    /** Recordatorio configurable de evento personal (agenda propia). Informativa. */
    PERSONAL_EVENT_REMINDER,

    // ── Amigos (Fase B) ─────────────────────────────────────────────────────

    /** Alguien te envió una solicitud de amistad. Requiere acción (aceptar/rechazar). */
    FRIEND_REQUEST_RECEIVED,

    /** Tu solicitud de amistad fue aceptada (o alguien usó tu enlace de invitación). Informativa. */
    FRIEND_REQUEST_ACCEPTED,

    // ── Coordinación de horarios (Fase C) ───────────────────────────────────

    COORDINATION_INVITE,
    COORDINATION_PROPOSAL,
    COORDINATION_COUNTER,
    COORDINATION_CONFIRMED,
    COORDINATION_CANCELLED,

    // ── Suplencia de profesional ───────────────────────────────────────────

    /** Un profesional suplente fue asignado a sesiones. Notifica a inscriptos. Informativa. */
    PROFESSIONAL_SUBSTITUTED,

    // ── Nuevas reservas (para profesional y owner) ─────────────────────────

    /**
     * Un cliente reservó un nuevo turno con el profesional.
     * Notifica al profesional asignado. Informativa.
     */
    NEW_APPOINTMENT_FOR_PROFESSIONAL,

    /**
     * Un cliente reservó un nuevo turno en la empresa.
     * Notifica al owner. Informativa.
     */
    NEW_APPOINTMENT_FOR_OWNER,

    // ── Pagos (MercadoPago) ────────────────────────────────────────────────

    /**
     * El pago del cliente fue confirmado por MercadoPago.
     * Notifica al cliente y al owner. Informativa.
     */
    PAYMENT_CONFIRMED,

    /**
     * El pago del cliente fue rechazado por MercadoPago.
     * Notifica al cliente. Informativa.
     */
    PAYMENT_FAILED,

    // ── Reagendamiento ─────────────────────────────────────────────────────

    /**
     * El turno fue reagendado (cliente, profesional u owner cambió fecha/hora).
     * Notifica al cliente, al profesional y al owner. Informativa.
     */
    APPOINTMENT_RESCHEDULED,

    // ── Reviews ────────────────────────────────────────────────────────────

    /**
     * Un cliente dejó una calificación negativa (1-2 estrellas).
     * Notifica al owner para que tome acción (responder, mejorar).
     * Solo informativa.
     */
    NEGATIVE_REVIEW_ALERT,

    // ── Briefing matutino (F2-4) ───────────────────────────────────────────

    /**
     * Briefing diario matutino para el profesional.
     * Incluye resumen de agenda del día con datos de clientes.
     * Enviado una vez por mañana a la hora configurada por la empresa.
     * Solo informativa.
     */
    DAILY_BRIEFING
}
