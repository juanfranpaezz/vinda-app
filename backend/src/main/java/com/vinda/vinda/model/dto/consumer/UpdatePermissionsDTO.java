package com.vinda.vinda.model.dto.consumer;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para actualizar permisos del PermissionProfile (endpoint C.2.a).
 * Todos los campos son opcionales (null = no cambiar).
 *
 * D-SEC-2: Este endpoint SOLO es llamable por el consumer (hasRole('CLIENT') + @consumerSecurity.isOwnLink).
 * El negocio NO puede modificar estos permisos.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdatePermissionsDTO {

    /**
     * Permite reserva directa sin confirmación del negocio.
     * null = no cambiar.
     */
    private Boolean allowDirectBooking;

    /**
     * Permite que la IA proponga turnos en nombre del consumidor.
     * null = no cambiar.
     */
    private Boolean allowAiPropose;

    /**
     * Permite cancelar turnos a través de VINDA.
     * null = no cambiar.
     */
    private Boolean allowCancel;

    /**
     * Permite reprogramar turnos a través de VINDA.
     * null = no cambiar.
     */
    private Boolean allowReschedule;

    /**
     * Permite que el negocio acceda al historial de visitas para personalización.
     * null = no cambiar.
     */
    private Boolean allowShareHistory;

    /**
     * Permite recibir recordatorios de turno vía WhatsApp.
     * null = no cambiar.
     */
    private Boolean allowReminderSend;

    /**
     * Permite cobros a través de VINDA.
     * null = no cambiar.
     */
    private Boolean allowPaymentCollection;
}
