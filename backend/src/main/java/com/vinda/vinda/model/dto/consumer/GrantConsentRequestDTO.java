package com.vinda.vinda.model.dto.consumer;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body para POST /api/consumer/consents (endpoint F7-H2 grant-consent web).
 *
 * Permite que un consumer registrado otorgue consentimiento a una empresa
 * en un solo call: find-or-create CompanyConsumerLink + ConsentRecord(GRANT).
 *
 * Idempotency: si ya existe un link para (consumidor, companyId), se actualizan los
 * permisos y se crea un nuevo ConsentRecord(GRANT, reason=EXPLICIT_WEB).
 * Ley 25.326 Art. 14: el ConsentRecord SIEMPRE se crea en cada call (nunca se omite).
 *
 * D-SEC-3: companyId viene del body — el consumidor elige con qué empresa linkear.
 * El linkId se resuelve en server-side desde el JWT subject (nunca del cliente).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GrantConsentRequestDTO {

    /**
     * ID de la empresa a la que el consumidor quiere otorgar acceso.
     * El servidor verifica que la empresa exista; no requiere que el consumer ya tenga un link.
     */
    @NotNull(message = "companyId is required")
    private Long companyId;

    /**
     * Permisos granulares que el consumidor otorga explícitamente.
     * Si null, se aplican los defaults del sistema (ver CompanyConsumerLink defaults).
     */
    private GrantedPermissionsDTO permissions;

    /**
     * Versión de Privacy Policy vigente bajo la cual se otorga el consentimiento.
     * Si null o vacío, el sistema usa "v1.0" como default para V1.
     */
    private String consentVersion;

    // ==================== PERMISSIONS INNER DTO ====================

    /**
     * Subconjunto de permisos que el consumidor puede configurar en el flujo de grant-consent.
     * Mapea al contrato del caller mobile (canViewHistory, canReceiveNotifications, canReceiveMarketing).
     *
     * Los campos no presentes en este DTO (allowDirectBooking, allowAiPropose, allowCancel,
     * allowReschedule, allowPaymentCollection) se mantienen con sus defaults del sistema
     * para no abrumar al consumidor con 7 toggles en el primer onboarding.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GrantedPermissionsDTO {

        /**
         * Equivale a allowShareHistory — el consumidor permite que el negocio
         * vea su historial de visitas para personalización.
         * Ley 25.326 principio de minimización: default false (opt-in explícito).
         */
        private Boolean canViewHistory;

        /**
         * Equivale a allowReminderSend — el consumidor acepta recibir recordatorios
         * de turno vía WhatsApp / push notifications desde este negocio.
         */
        private Boolean canReceiveNotifications;

        /**
         * No tiene campo equivalente directo en V1 permission model.
         * Almacenado como allowPaymentCollection=false; reservado para V2 marketing consent.
         * Se ignora en V1 para no pollute el modelo de permisos existente.
         */
        private Boolean canReceiveMarketing;
    }
}
