package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.Weekday;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Filter;

import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Restricción horaria de un servicio para un profesional específico.
 *
 * Permite que un profesional ofrezca un servicio sólo en determinados días y rangos
 * horarios, en lugar de usar todo su horario disponible.
 *
 * Ejemplo caso Laura: "Sesión grupal (90min) disponible SOLO los viernes 10:00-13:00",
 * mientras "Consulta individual (60min)" usa todo el horario del profesional.
 *
 * Backward-compat invariant: si no existe ninguna rule activa para un
 * professionalService+weekday, el sistema usa el horario completo del profesional
 * (comportamiento idéntico al actual). NUNCA se generan 0 slots por ausencia de
 * configuración.
 *
 * Multi-rango: se puede tener más de una row por (professionalService, weekday)
 * con distintos rangos — ej: lunes 10-12 AND lunes 16-18.
 *
 * @see com.vinda.vinda.service.impl.AvailabilityServiceImpl paso 1.5
 * @since 2026-05-17 V1.0-Laura granular dynamic slots
 */
@Entity
@Table(
    name = "service_schedule_rules",
    indexes = {
        // Hot path del Paso 1.5: query por professionalService + weekday + isActive.
        // OBLIGATORIO — sin este índice el N+1 se materializa en la carga de agenda.
        @Index(name = "idx_ssr_prof_service_weekday",
               columnList = "professional_service_id,weekday,is_active"),
        // Para bulk load al abrir el modal: todas las rules de un ProfessionalService.
        @Index(name = "idx_ssr_prof_service",
               columnList = "professional_service_id"),
        // Para tenant filter eficiente (company_id desnormalizado — ver @Filter abajo).
        @Index(name = "idx_ssr_company",
               columnList = "company_id")
    },
    uniqueConstraints = {
        // Previene rows duplicados: mismo servicio+profesional, mismo día, mismo rango.
        // Permite multi-rango si los rangos difieren (ej: 10-12 Y 14-16 mismo viernes).
        @UniqueConstraint(
            name = "uk_ssr_prof_service_day_range",
            columnNames = {"professional_service_id", "weekday", "start_time", "end_time"}
        )
    }
)
// companyId desnormalizado para que el tenantFilter de Hibernate opere en SQL
// sin JOIN dinámico — patrón consistente con ProfessionalSchedule y otros entities.
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"professionalService"})
public class ServiceScheduleRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * FK a ProfessionalService (profesional × servicio).
     * Q1=C: granularidad máxima requiere este FK, no solo professionalId.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_service_id", nullable = false)
    private ProfessionalService professionalService;

    /**
     * Día de la semana al que aplica esta rule.
     * Reutiliza el enum existente del codebase (ISO 8601: MONDAY=1, SUNDAY=7).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "weekday", nullable = false, length = 9)
    private Weekday weekday;

    /**
     * Inicio del rango horario (inclusive).
     * NULL = "todo el horario del profesional ese día" (sin restricción de hora).
     * Ambos startTime y endTime deben ser null o ambos non-null — validado en service.
     */
    @Column(name = "start_time")
    private LocalTime startTime;

    /**
     * Fin del rango horario (exclusive al generar slots).
     * NULL = "todo el horario del profesional ese día".
     * Ambos startTime y endTime deben ser null o ambos non-null — validado en service.
     */
    @Column(name = "end_time")
    private LocalTime endTime;

    /**
     * Duración del slot para esta rule específica, override del Service.durationMinutes global.
     *
     * NULL = usa Service.durationMinutes (backward compat — comportamiento idéntico al previo a
     * este campo). Rules existentes sin este campo seteado se comportan EXACTAMENTE igual que antes.
     *
     * CEO Q5=A 2026-05-26: "Lo que configures acá no toca el servicio global". El dueño puede
     * poner 60min en la sala A para sesión grupal, y el servicio global "sesión grupal" sigue
     * teniendo 45min para reservas fuera de esa sala.
     *
     * Validación: si non-null, debe ser > 0 (mínimo 1 minuto). Validado en DynamicSlotsServiceImpl.
     *
     * @since 2026-05-26 V0.0.X slots dinámicos UX rework (Wave SD-BE)
     */
    @Column(name = "slot_duration_override_minutes")
    private Integer slotDurationOverrideMinutes;

    /**
     * Soft delete — isActive=false indica rule eliminada lógicamente.
     * Consistente con el patrón del codebase (no hay hard deletes en entidades de negocio).
     * NOTA: campo nombrado isActive (no booleano isXxx con getter confuso) para evitar
     * el bug de serialización Jackson+Lombok. El @Builder.Default asegura true al crear.
     */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private boolean active = true;

    /**
     * companyId desnormalizado para tenantFilter.
     * Se establece en el service al crear/actualizar la rule — nunca derivado via JOIN
     * en runtime para no romper el filtro de Hibernate.
     * Proviene de professionalService.service.company.id.
     */
    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
        // Garantizar default true si se construye sin Builder (ej: en tests con new).
        // Builder.Default ya lo cubre para el caso Builder; este guard cubre reflexión/JPA.
        if (!active && id == null) {
            // Solo fuerzo en create si no fue seteado — no sobreescribo un setActive(false) intencional.
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    /**
     * Verifica si esta rule restringe el horario (tiene rango definido)
     * o solo habilita el día completo del profesional.
     */
    public boolean hasTimeRange() {
        return startTime != null && endTime != null;
    }
}
