package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.FamilyRelationship;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Familiar dependiente gestionado por uno o más tutores.
 *
 * Permite a usuarios reservar turnos para sus familiares (hijos, padres, etc).
 *
 * Lifecycle:
 * 1. Tutor crea FamilyMember (sin linked_user_id)
 * 2. Si el familiar crea una cuenta, se linkea via email (linked_user_id)
 * 3. Una vez linkeado, el familiar puede ver su historial de turnos
 *
 * Límite: un tutor puede tener como máximo 10 familiares registrados.
 *
 * @author VINDA Team
 * @since 2026-02-19 (V1.0 - #8 Hijos/Familiares)
 */
@Entity
@Table(
    name = "family_members",
    indexes = {
        @Index(name = "idx_family_member_email",       columnList = "email"),
        @Index(name = "idx_family_member_linked_user", columnList = "linked_user_id")
    }
)
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"linkedUser"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FamilyMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Nombre ingresado por el tutor. Puede ser null cuando el familiar tiene
     * cuenta VINDA: en ese caso el nombre proviene del UserAccount vinculado.
     */
    @Column(nullable = true, length = 100)
    private String name;

    /** Apellido ingresado por el tutor. Puede ser null igual que name. */
    @Column(nullable = true, length = 100)
    private String surname;

    /** Email del familiar. Permite vincular una cuenta futura. */
    @Column(length = 255)
    private String email;

    @Column(length = 20)
    private String phone;

    @Column(name = "birthdate")
    private LocalDate birthdate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FamilyRelationship relationship;

    /**
     * TRUE si el familiar es menor de edad.
     * Puede ser marcado manualmente o inferido a partir de birthdate.
     */
    @Column(name = "is_minor", nullable = false)
    @Builder.Default
    private Boolean isMinor = false;

    /**
     * Si el familiar crea una cuenta en VINDA, se linkea aquí.
     * Permite al familiar ver su historial de turnos propio.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "linked_user_id")
    private UserAccount linkedUser;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    /** Obtiene el nombre completo. Maneja name/surname opcionales. */
    public String getFullName() {
        String n = name   != null ? name.trim()    : "";
        String s = surname != null ? surname.trim() : "";
        return (n + " " + s).trim();
    }

    /** Verifica si el familiar tiene una cuenta de VINDA vinculada. */
    public boolean hasLinkedAccount() {
        return linkedUser != null;
    }
}

