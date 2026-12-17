package com.vinda.vinda.ai;

/**
 * Tipos de permisos granulares que un consumidor puede otorgar/denegar
 * a un negocio sobre sus datos (D-SEC-4 / Ley 25.326).
 *
 * Cada permiso se mapea a un campo booleano en CompanyConsumerLink.
 */
public enum PermissionType {
    /**
     * Permite al negocio reservar turnos directamente sin confirmación previa del consumidor.
     * Campo: CompanyConsumerLink.allowDirectBooking
     */
    DIRECT_BOOKING,

    /**
     * Permite a la IA proponer horarios o sugerencias al consumidor.
     * Campo: CompanyConsumerLink.allowAiPropose
     */
    AI_PROPOSE,

    /**
     * Permite cancelar turnos del consumidor.
     * Campo: CompanyConsumerLink.allowCancel
     */
    CANCEL,

    /**
     * Permite reprogramar turnos del consumidor.
     * Campo: CompanyConsumerLink.allowReschedule
     */
    RESCHEDULE,

    /**
     * Permite compartir historial de turnos/servicios del consumidor.
     * Campo: CompanyConsumerLink.allowShareHistory
     */
    SHARE_HISTORY,

    /**
     * Permite enviar mensajes de recordatorio al consumidor.
     * Campo: CompanyConsumerLink.allowReminderSend
     */
    REMINDER_SEND,

    /**
     * Permite gestionar cobros/pagos del consumidor.
     * Campo: CompanyConsumerLink.allowPaymentCollection
     */
    PAYMENT_COLLECTION,

    /**
     * Meta-permiso: verifica que todos los permisos por defecto estén otorgados
     * (DIRECT_BOOKING + AI_PROPOSE + CANCEL).
     * No tiene campo propio — es una validación compuesta.
     */
    ALL_DEFAULTS
}
