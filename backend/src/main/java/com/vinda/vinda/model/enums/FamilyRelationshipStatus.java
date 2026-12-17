package com.vinda.vinda.model.enums;

/**
 * Estado del vínculo tutor-familiar.
 *
 * Ciclo de vida:
 *  - DIRECT   → Familiar sin cuenta VINDA. No requiere confirmación.
 *               El tutor tiene los permisos que declaró al crear el vínculo.
 *  - PENDING  → Familiar con cuenta VINDA. Solicitud enviada, esperando respuesta.
 *  - ACCEPTED → Familiar con cuenta VINDA confirmó el vínculo.
 *  - REJECTED → Familiar con cuenta VINDA rechazó la solicitud.
 *  - REVOKED  → El vínculo fue aceptado, pero el familiar luego lo revocó.
 *
 * @author VINDA Team
 * @since 2026-02-19 (V1.0 - #8 Hijos/Familiares - Fase 1)
 */
public enum FamilyRelationshipStatus {

    /** Familiar sin cuenta — vínculo directo, sin confirmación necesaria. */
    DIRECT,

    /** Solicitud enviada al familiar (tiene cuenta). Esperando respuesta. */
    PENDING,

    /** El familiar aceptó el vínculo. */
    ACCEPTED,

    /** El familiar rechazó la solicitud. */
    REJECTED,

    /** El familiar aceptó pero luego revocó el acceso del tutor. */
    REVOKED
}

