package com.vinda.vinda.model.dto.consumer;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO para la vista completa del consumer sobre su link con una empresa.
 * Usado en endpoint C.1.a (GET /api/consumer/links) y C.1.b (GET /api/consumer/links/{linkId}).
 *
 * Expone TODOS los permisos del PermissionProfile porque el consumidor tiene derecho
 * a ver qué permisos otorgó a cada negocio (Q4 permisos granulares).
 *
 * NO expone información cross-tenant (el consumidor no ve si otros negocios existen).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsumerLinkDTO {

    private Long id;

    // ==================== COMPANY INFO ====================

    /**
     * ID del negocio al que pertenece este link.
     */
    private Long companyId;

    /**
     * Nombre del negocio (ej: "Estudio Palermo Pilates").
     */
    private String companyName;

    /**
     * Username único del negocio para deep-links (ej: "palermopilates").
     * Usado en deep-links como vinda://permissions/@palermopilates
     */
    private String companyUsername;

    /**
     * URL del logo del negocio (puede ser null).
     */
    private String companyLogoUrl;

    // ==================== PERMISSION PROFILE (7 booleans) ====================

    /**
     * Permite reserva directa sin confirmación del negocio.
     */
    private Boolean allowDirectBooking;

    /**
     * Permite que la IA proponga turnos en nombre del consumidor.
     */
    private Boolean allowAiPropose;

    /**
     * Permite cancelar turnos a través de VINDA.
     */
    private Boolean allowCancel;

    /**
     * Permite reprogramar turnos a través de VINDA.
     */
    private Boolean allowReschedule;

    /**
     * Permite que el negocio acceda al historial de visitas para personalización.
     */
    private Boolean allowShareHistory;

    /**
     * Permite recibir recordatorios de turno vía WhatsApp.
     */
    private Boolean allowReminderSend;

    /**
     * Permite cobros a través de VINDA.
     */
    private Boolean allowPaymentCollection;

    // ==================== METADATA ====================

    /**
     * Cantidad total de visitas del consumidor en este negocio.
     */
    private Integer visitCount;

    /**
     * Fecha de la última visita del consumidor en este negocio.
     */
    private LocalDateTime lastVisitAt;

    /**
     * Versión de consent activa (ej: "v1.0"). Null = sin consentimiento activo.
     */
    private String activeConsentVersion;

    /**
     * Indica si el link está bloqueado (self-revoked, auto-revoked, o bloqueado por negocio).
     */
    private Boolean isBlocked;

    /**
     * Motivo del bloqueo si isBlocked=true.
     */
    private String blockedReason;
}
