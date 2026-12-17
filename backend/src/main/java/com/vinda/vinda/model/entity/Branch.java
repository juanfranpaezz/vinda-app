package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Entidad que representa una sucursal de una empresa.
 * 
 * Una sucursal pertenece a una empresa y puede tener:
 * - Múltiples salones (Room)
 * - Múltiples profesionales trabajando en ella
 * - Horarios y turnos asociados
 * 
 * Aplica Single Responsibility Principle - solo representa la entidad sucursal.
 * 
 * Una sucursal puede ser:
 * - Presencial: isVirtual = false, tiene dirección física
 * - Virtual: isVirtual = true, no tiene dirección física
 */
@Entity
@Table(name = "branches",
       indexes = {
           @Index(name = "idx_branch_company", columnList = "company_id"),
           @Index(name = "idx_branch_company_active", columnList = "company_id,is_active"),
           @Index(name = "idx_branch_active", columnList = "is_active")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Branch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Empresa a la que pertenece la sucursal.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /**
     * Nombre de la sucursal.
     */
    @NotNull
    @Size(min = 1, max = 255)
    @Column(nullable = false)
    private String name;

    /**
     * Dirección física de la sucursal.
     * Opcional si es virtual.
     */
    private String address;

    /**
     * País donde se encuentra la sucursal.
     * Ejemplo: "Argentina", "Chile", "Uruguay"
     */
    private String country;

    /**
     * Provincia o estado donde se encuentra la sucursal.
     * Ejemplo: "Buenos Aires", "Córdoba", "Santa Fe"
     */
    private String state;

    /**
     * Ciudad donde se encuentra la sucursal.
     * Ejemplo: "CABA", "Rosario", "Mendoza"
     */
    private String city;

    /**
     * Teléfono de contacto de la sucursal.
     */
    private String phone;

    /**
     * Indica si la sucursal es virtual (sin ubicación física).
     */
    @Column(name = "is_virtual", nullable = false)
    @Builder.Default
    private Boolean isVirtual = false;

    /**
     * URL de la sesión virtual (Zoom, Meet, Teams) asociada a esta sucursal/sala virtual.
     * Solo aplica cuando isVirtual = true. El owner configura una URL única por sala virtual
     * (a diferencia del campo anterior en Service, que era por servicio).
     * Se copia automáticamente a Appointment.streamingUrl cuando se crea un turno VIRTUAL
     * en esta sucursal.
     * Nullable: sucursales presenciales no tienen URL de sesión.
     */
    @Column(name = "meeting_url", length = 500)
    private String meetingUrl;

    /**
     * Zona horaria de la sucursal.
     * Por defecto: America/Argentina/Buenos_Aires
     */
    @Column(name = "timezone", nullable = false)
    @Builder.Default
    private String timezone = "America/Argentina/Buenos_Aires";

    /**
     * Indica si la sucursal está activa.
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

    // ==================== COMPORTAMIENTO DE DOMINIO (GRASP: Information Expert) ====================

    /**
     * Indica si la sucursal tiene dirección física configurada.
     * Solo aplica a sucursales presenciales.
     */
    public boolean hasPhysicalAddress() {
        return !Boolean.TRUE.equals(isVirtual) && address != null && !address.isBlank();
    }

    /**
     * Indica si la sucursal está operativa y puede recibir turnos.
     */
    public boolean isOperational() {
        return Boolean.TRUE.equals(isActive);
    }

    /**
     * Indica si la sucursal es de tipo virtual (sin ubicación física).
     */
    public boolean isVirtualBranch() {
        return Boolean.TRUE.equals(isVirtual);
    }

    /**
     * Una sucursal virtual no puede tener dirección física configurada.
     * Una sucursal presencial no debe tener meetingUrl (aunque Hibernate no impone esto — es
     * una invariante de dominio que el controller debe hacer cumplir, no JPA constraint).
     *
     * Bug fix 2026-05-17: si address llega como "" (string vacío) desde frontends viejos,
     * lo normalizamos a null antes de validar. Antes esto tiraba IllegalArgumentException
     * cruda que el controller convertía en 500 silencioso.
     */
    @PrePersist
    @PreUpdate
    void validateVirtualBranch() {
        // Normalizar "" → null antes de validar (defensa frontend-agnostic).
        if (address != null && address.isBlank()) {
            address = null;
        }
        if (Boolean.TRUE.equals(isVirtual) && address != null && !address.isBlank()) {
            throw new IllegalArgumentException(
                "Virtual branches cannot have a physical address. Set address to null for virtual branches."
            );
        }
    }
}

