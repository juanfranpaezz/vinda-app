package com.vinda.vinda.model.dto.family;

import com.vinda.vinda.model.enums.FamilyRelationship;
import com.vinda.vinda.model.enums.FamilyRelationshipStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * DTO de respuesta para FamilyMember.
 * Evita la exposición directa de la entidad (evita LazyInitializationException).
 *
 * @author VINDA Team
 * @since 2026-02-19 (V1.0 - #8 Hijos/Familiares)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FamilyMemberResponseDTO {

    private Long id;
    private String name;
    private String surname;
    private String fullName;
    private String email;
    private String phone;
    private LocalDate birthdate;
    private FamilyRelationship relationship;
    private Boolean isMinor;

    /** TRUE si el familiar tiene una cuenta de VINDA vinculada. */
    private Boolean hasLinkedAccount;

    /** Si hay cuenta vinculada, el email de esa cuenta. */
    private String linkedUserEmail;

    // ── Datos del vínculo tutor-familiar (contexto del usuario que consulta) ──

    /**
     * TRUE  → el usuario autenticado tiene gestión completa sobre el familiar
     *         (puede reservar turnos, cancelar, ver calendario).
     * FALSE → solo puede ver el calendario (o modo privado si isPrivate=true).
     * NULL  → se desconoce (el contexto del tutor no se incluyó en la consulta).
     */
    private Boolean isDependent;

    /**
     * TRUE  → modo privado: el tutor solo ve los horarios ocupados/libres,
     *         sin detalles (servicio, profesional, notas). Sin posibilidad de gestionar.
     * FALSE → el tutor ve los detalles completos.
     * NULL  → se desconoce.
     */
    private Boolean isPrivate;

    /**
     * Estado del vínculo: DIRECT, PENDING, ACCEPTED, REJECTED, REVOKED.
     * NULL si no se incluyó el contexto del tutor.
     */
    private FamilyRelationshipStatus status;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

