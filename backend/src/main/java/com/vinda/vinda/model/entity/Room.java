package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Entidad que representa un salón o espacio físico/virtual dentro de una sucursal.
 * 
 * Un salón pertenece a una sucursal y puede tener:
 * - Capacidad (para turnos grupales)
 * - Equipamiento (almacenado como JSON)
 * - Horarios y turnos asociados
 * 
 * Aplica Single Responsibility Principle - solo representa la entidad salón.
 * 
 * Los salones son útiles para:
 * - Turnos grupales (capacidad > 1)
 * - Diferentes espacios con diferentes equipamientos
 * - Organización de turnos por ubicación física
 */
@Entity
@Table(name = "rooms")
@Filter(name = "tenantFilter", condition = "branch_id IN (SELECT b.id FROM branches b WHERE b.company_id = :companyId)")
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"branch"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Room {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Sucursal a la que pertenece el salón.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", nullable = false)
    private Branch branch;

    /**
     * Nombre del salón.
     */
    @Column(nullable = false)
    private String name;

    /**
     * Descripción del salón.
     * Puede incluir información sobre el espacio, características, etc.
     */
    @Column(columnDefinition = "TEXT")
    private String description;

    /**
     * Capacidad del salón (número de personas).
     * Importante para turnos grupales.
     * Si es null, capacidad ilimitada o no aplica.
     */
    private Integer capacity;

    /**
     * Equipamiento del salón en formato JSON.
     * Opcional. Puede contener información sobre equipos, características, etc.
     * Ejemplo: {"equipment": ["proyector", "pizarra"], "features": ["aire_acondicionado"]}
     */
    @Column(columnDefinition = "TEXT")
    private String equipment;

    /**
     * Indica si el salón está activo.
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

