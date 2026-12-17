package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.UserRole;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Asignación de roles de usuario en contexto de empresa.
 * 
 * Permite que un usuario (CLIENT) tenga diferentes roles en diferentes empresas.
 * Por ejemplo:
 * - Usuario puede ser OWNER de Empresa A (si la creó)
 * - Usuario puede ser PROFESSIONAL en Empresa B
 * - Usuario puede ser SUPERVISOR en Empresa C
 * 
 * Todos los usuarios son CLIENT por defecto (no necesita asignación).
 * Solo se crean asignaciones para roles dentro de empresas (OWNER, SUPERVISOR, PROFESSIONAL).
 * 
 * Aplica Single Responsibility Principle - solo maneja asignación de roles dentro de empresas.
 * 
 * Relaciones:
 * - UserAccount: Usuario al que se asigna el rol (debe ser CLIENT)
 * - Company: Empresa en la que tiene el rol (NO nullable - siempre debe tener empresa)
 * - UserRole: El rol asignado (OWNER, SUPERVISOR, o PROFESSIONAL)
 */
@Entity
@Table(name = "user_role_assignments", 
       uniqueConstraints = {
           @UniqueConstraint(columnNames = {"user_account_id", "company_id", "role"})
       },
       indexes = {
           @Index(name = "idx_user_role_user_account", columnList = "user_account_id"),
           @Index(name = "idx_user_role_company", columnList = "company_id"),
           @Index(name = "idx_user_role_role", columnList = "role"),
           @Index(name = "idx_user_role_active", columnList = "is_active"),
           @Index(name = "idx_user_role_user_company_role", columnList = "user_account_id,company_id,role")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"userAccount", "company"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserRoleAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Usuario al que se asigna el rol.
     * Debe ser un usuario con role = CLIENT (todos los usuarios excepto administradores).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_account_id", nullable = false)
    private UserAccount userAccount;

    /**
     * Empresa en la que tiene el rol.
     * NO nullable - siempre debe tener una empresa asociada.
     * Los roles dentro de empresas siempre están vinculados a una empresa específica.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /**
     * Rol asignado al usuario en el contexto de la empresa.
     * Puede ser: OWNER (solo si creó la empresa), SUPERVISOR, o PROFESSIONAL.
     * El rol CLIENT no se asigna aquí (es el rol global por defecto).
     * El rol ADMINISTRATOR no se asigna aquí (es un rol global especial).
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserRole role;

    /**
     * Indica si la asignación está activa.
     * Permite desactivar roles sin eliminarlos (historial).
     */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;
}

