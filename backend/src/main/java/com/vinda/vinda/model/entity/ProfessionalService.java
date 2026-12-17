package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;

import java.util.ArrayList;
import java.util.List;

import java.time.LocalDateTime;

/**
 * Asignación de un servicio a un profesional.
 * 
 * Relación M:N entre ProfessionalProfile y Service.
 * Un profesional puede ofrecer múltiples servicios, y un servicio puede 
 * ser ofrecido por múltiples profesionales.
 * 
 * Ejemplo:
 * - Dr. García puede ofrecer "Consulta Inicial" y "Consulta de Seguimiento"
 * - "Clase de Yoga" puede ser dada por múltiples instructores
 * 
 * Aplica Single Responsibility Principle - solo representa la asignación.
 * 
 * @author VINDA Team
 * @since 2026-01-19 (V17)
 */
@Entity
@Table(name = "professional_services",
       indexes = {
           @Index(name = "idx_prof_service_professional", columnList = "professional_id"),
           @Index(name = "idx_prof_service_service", columnList = "service_id"),
           @Index(name = "idx_prof_service_active", columnList = "professional_id,is_active")
       },
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_professional_service", 
                           columnNames = {"professional_id", "service_id"})
       })
@Filter(name = "tenantFilter", condition = "service_id IN (SELECT s.id FROM services s WHERE s.company_id = :companyId)")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"professional", "service", "assignedBy"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalService {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Profesional que puede ofrecer el servicio.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_id", nullable = false)
    private ProfessionalProfile professional;

    /**
     * Servicio que el profesional puede ofrecer.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_id", nullable = false)
    private Service service;

    /**
     * Usuario que asignó el servicio.
     * Puede ser:
     * - El owner (si el owner lo asignó)
     * - El mismo profesional (si se auto-asignó)
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_by_user_id", nullable = false)
    private UserAccount assignedBy;

    /**
     * Fecha en que se asignó el servicio.
     */
    @Column(name = "assigned_at", nullable = false, updatable = false)
    @CreationTimestamp
    private LocalDateTime assignedAt;

    /**
     * Indica si la asignación está activa (soft delete).
     * FALSE = servicio removido del profesional.
     */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    /**
     * Reglas de horario por servicio (granularidad fina V1.0-Laura).
     * Lazy load — sólo se accede cuando se necesita la configuración del modal
     * o en el Paso 1.5 de AvailabilityServiceImpl (via query directa al repo,
     * no via este campo para evitar N+1 en el hot path).
     *
     * Si esta lista está vacía → no hay restricción por servicio → backward-compat:
     * el profesional usa su horario completo para este servicio.
     */
    @OneToMany(mappedBy = "professionalService", fetch = FetchType.LAZY,
               cascade = CascadeType.ALL, orphanRemoval = false)
    @Builder.Default
    private List<ServiceScheduleRule> scheduleRules = new ArrayList<>();

    /**
     * Verifica si el servicio fue auto-asignado por el profesional.
     */
    public boolean isSelfAssigned() {
        return assignedBy != null && 
               professional != null && 
               professional.getUserAccount() != null &&
               assignedBy.getId().equals(professional.getUserAccount().getId());
    }
}

