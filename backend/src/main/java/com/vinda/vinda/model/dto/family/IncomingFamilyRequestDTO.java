package com.vinda.vinda.model.dto.family;

import com.vinda.vinda.model.enums.FamilyRelationship;
import com.vinda.vinda.model.enums.FamilyRelationshipStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO que representa una solicitud de tutela ENTRANTE.
 *
 * "Alguien quiere registrarte como su familiar dependiente en VINDA."
 *
 * Visto desde la perspectiva del FAMILIAR (linked user), no del tutor.
 *
 * @author VINDA Team
 * @since 2026-02-19 (V1.0 - #8 Hijos/Familiares - Fase 3)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class IncomingFamilyRequestDTO {

    /** ID de la relación FamilyMemberTutor — usado para aceptar/rechazar/revocar. */
    private Long tutorRelationId;

    // ── Datos del familiar (cómo el tutor te registró) ────────────────────────

    /** ID del FamilyMember creado por el tutor. */
    private Long familyMemberId;

    /** Nombre completo con que el tutor te registró. */
    private String registeredName;

    /** Relación declarada por el tutor. */
    private FamilyRelationship relationship;

    /** TRUE si el tutor te marcó como menor de edad. */
    private Boolean isMinor;

    // ── Datos del tutor ────────────────────────────────────────────────────────

    /** ID del usuario tutor. */
    private Long tutorId;

    /** Nombre completo del tutor. */
    private String tutorName;

    /** Email del tutor. */
    private String tutorEmail;

    // ── Datos del vínculo ──────────────────────────────────────────────────────

    /**
     * Lo que el tutor PIDIÓ originalmente.
     * TRUE  → el tutor pidió gestión completa (reservar, cancelar turnos).
     * FALSE → el tutor pidió solo poder ver tu calendario.
     */
    private Boolean isDependent;

    /**
     * Lo que el FAMILIAR efectivamente otorgó (puede diferir de isDependent si el familiar
     * aceptó pero cambió el nivel de acceso).
     * TRUE  → el tutor tiene gestión completa activa.
     * FALSE → el tutor tiene acceso de lectura (o privado si isPrivate=true).
     */
    private Boolean grantedManagement;

    /**
     * TRUE  → modo privado activo: el tutor solo ve horarios ocupados,
     *         sin detalles de los turnos (servicio, profesional, etc.).
     * FALSE → el tutor ve los detalles completos.
     */
    private Boolean isPrivate;

    /**
     * Estado actual del vínculo:
     * - PENDING  → esperando tu respuesta
     * - ACCEPTED → aceptaste
     * - REJECTED → rechazaste
     * - REVOKED  → revocaste un vínculo previamente aceptado
     */
    private FamilyRelationshipStatus status;

    /** Cuándo el tutor envió la solicitud. */
    private LocalDateTime requestedAt;

    /** Cuándo respondiste (aceptaste / rechazaste / revocaste). */
    private LocalDateTime respondedAt;
}

