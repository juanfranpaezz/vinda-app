package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.FamilyRelationshipStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Relación M:N entre tutores y familiares dependientes.
 *
 * Un familiar puede tener múltiples tutores.
 * Ejemplo: Un hijo menor tiene a su padre y a su madre como tutores.
 *
 * isDependent = true  → el tutor puede reservar turnos y gestionar al familiar.
 * isDependent = false → el tutor solo puede VER el calendario del familiar.
 *
 * El flag isDependent se valida por el propio familiar si tiene cuenta VINDA
 * (status = ACCEPTED). Para familiares sin cuenta (status = DIRECT) el tutor
 * lo declara unilateralmente al crear el vínculo.
 *
 * @author VINDA Team
 * @since 2026-02-19 (V1.0 - #8 Hijos/Familiares)
 */
@Entity
@Table(
    name = "family_member_tutors",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_family_tutor",
            columnNames = {"family_member_id", "tutor_user_id"}
        )
    },
    indexes = {
        @Index(name = "idx_family_tutor_user",   columnList = "tutor_user_id"),
        @Index(name = "idx_family_tutor_family", columnList = "family_member_id"),
        @Index(name = "idx_family_tutor_status", columnList = "status")
    }
)
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"familyMember", "tutor"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FamilyMemberTutor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "family_member_id", nullable = false)
    private FamilyMember familyMember;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tutor_user_id", nullable = false)
    private UserAccount tutor;

    /** TRUE si es el tutor principal del familiar. */
    @Column(name = "is_primary", nullable = false)
    @Builder.Default
    private Boolean isPrimary = false;

    /**
     * TRUE  → el tutor tiene gestión completa:
     *         puede reservar turnos, cancelar y ver el calendario del familiar.
     * FALSE → el tutor solo puede VER el calendario (sin acciones).
     *
     * Para familiares sin cuenta (DIRECT): lo declara el tutor.
     * Para familiares con cuenta (ACCEPTED): lo confirma el propio familiar.
     */
    @Column(name = "is_dependent", nullable = false)
    @Builder.Default
    private Boolean isDependent = false;

    /**
     * TRUE  → modo privado: el tutor solo ve los horarios ocupados del familiar,
     *         pero NO los detalles del turno (servicio, profesional, notas, etc.).
     *         Equivale a un "calendario de disponibilidad anonimizado".
     *         Si isPrivate=true, isDependent se fuerza a false (no puede gestionar
     *         algo que no puede ver en detalle).
     * FALSE → el tutor ve los detalles completos del turno.
     *
     * Solo el familiar (linked user) puede activar/desactivar este modo.
     */
    @Column(name = "is_private", nullable = false)
    @Builder.Default
    private Boolean isPrivate = false;

    /**
     * Estado del vínculo.
     * - DIRECT   : familiar sin cuenta VINDA, vínculo activo inmediatamente.
     * - PENDING  : solicitud enviada a un familiar con cuenta, esperando respuesta.
     * - ACCEPTED : familiar con cuenta aceptó el vínculo.
     * - REJECTED : familiar con cuenta rechazó la solicitud.
     * - REVOKED  : familiar revocó un vínculo previamente aceptado.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private FamilyRelationshipStatus status = FamilyRelationshipStatus.DIRECT;

    /** Fecha en que el familiar confirmó (ACCEPTED) o revocó (REVOKED) el vínculo. */
    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "added_at")
    private LocalDateTime addedAt;

    /** Verifica si el vínculo está activo (DIRECT o ACCEPTED). */
    public boolean isActive() {
        return status == FamilyRelationshipStatus.DIRECT
            || status == FamilyRelationshipStatus.ACCEPTED;
    }
}
