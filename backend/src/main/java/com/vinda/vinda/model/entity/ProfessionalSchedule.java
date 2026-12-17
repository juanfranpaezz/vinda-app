package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.ScheduleSource;
import com.vinda.vinda.model.enums.Weekday;
import jakarta.persistence.*;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.SQLRestriction;

import java.time.LocalTime;

/**
 * Horarios de atención del profesional.
 * 
 * V14 Refactor (2026-01-14):
 * - ELIMINADO deleted_at + @SQLDelete → reemplazado por isActive boolean existente
 * - isActive ahora controla TANTO activación manual COMO eliminación lógica
 * 
 * Actualizado para soportar sistema multi-empresa y tracking de origen:
 * - Puede tener múltiples bloques por día de la semana
 * - Puede estar asociado a una empresa/sucursal/salón (nullable para profesionales independientes)
 * - weekday: MONDAY, TUESDAY, ..., SUNDAY (Weekday enum)
 * - source: indica si el horario fue creado manualmente o proviene de una asignación de sala
 * 
 * ORIGEN DE HORARIOS:
 * - MANUAL: Profesional creó el horario directamente (isEditable = true)
 * - ROOM_ASSIGNMENT: Horario sincronizado desde ProfessionalRoomAssignment (isEditable = false)
 * 
 * Lógica:
 * - Si companyId es null: profesional independiente
 * - Si companyId no es null: horario específico de empresa/sucursal/salón
 * - Si source = ROOM_ASSIGNMENT: vinculado a roomAssignmentId, no editable directamente
 * 
 * Aplica Single Responsibility Principle - solo representa horarios del profesional.
 */
@Entity
@Table(name = "professional_schedules",
       indexes = {
           @Index(name = "idx_schedule_professional", columnList = "professional_id"),
           @Index(name = "idx_schedule_company", columnList = "company_id"),
           @Index(name = "idx_schedule_branch", columnList = "branch_id"),
           @Index(name = "idx_schedule_weekday", columnList = "weekday"),
           @Index(name = "idx_schedule_professional_weekday", columnList = "professional_id,weekday"),
           @Index(name = "idx_schedule_company_weekday", columnList = "company_id,weekday")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
// B6 F-10 fix (2026-04-25): @SQLRestriction soft-delete filter — see ScheduleSet for rationale.
// All existing query methods accept isActive=Boolean param; callers pass true everywhere
// (verified via grep 2026-04-25). The added SQL clause is functionally redundant with
// `isActive=true` derived params but protects new finders from forgetting the filter.
@SQLRestriction("is_active = true")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"professional", "company", "branch", "room", "scheduleSet", "batch"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalSchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Profesional al que pertenece el horario.
     * Obligatorio.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_id", nullable = false)
    private ProfessionalProfile professional;

    /**
     * Empresa a la que pertenece el horario (nullable).
     * Si es null, es profesional independiente.
     * Si no es null, el horario es específico de la empresa.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id")
    private Company company;

    /**
     * Sucursal específica (nullable).
     * Si tiene valor, el horario es específico de esa sucursal.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    /**
     * Salón específico (nullable).
     * Si tiene valor, el horario es específico de ese salón.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "room_id")
    private Room room;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Weekday weekday; // MONDAY, TUESDAY, ..., SUNDAY

    @Column(nullable = false, name = "start_time")
    private LocalTime startTime;

    @Column(nullable = false, name = "end_time")
    private LocalTime endTime;

    @Column(nullable = false, name = "is_active")
    @Builder.Default
    private Boolean isActive = true;

    /**
     * Origen del horario.
     * OPTIMIZACIÓN: ENUM en lugar de VARCHAR(50) ahorra ~15 bytes/registro.
     * MySQL almacena ENUMs como TINYINT (1 byte) en vez de strings repetidos.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 20)
    @Builder.Default
    private ScheduleSource source = ScheduleSource.MANUAL;

    /**
     * ID de la asignación de sala que generó este horario (si source = ROOM_ASSIGNMENT).
     * Permite tracking bidireccional: Assignment → Schedule.
     */
    @Column(name = "room_assignment_id")
    private Long roomAssignmentId;

    /**
     * Indica si el profesional puede editar este horario directamente.
     * FALSE si proviene de ROOM_ASSIGNMENT (debe solicitar cambio vía ScheduleChangeRequest).
     * TRUE si es MANUAL.
     */
    @Column(name = "is_editable", nullable = false)
    @Builder.Default
    private Boolean isEditable = true;

    /**
     * Conjunto de horarios al que pertenece este bloque (nullable).
     * Si es null, es un bloque "suelto" (legacy o manual).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "schedule_set_id")
    private ScheduleSet scheduleSet;

    /**
     * Lote de creación masiva (NIVEL 2: Normalizado).
     * 
     * Antes: batch_id (String sin FK)
     * Ahora: Relación ManyToOne a Batch (normalización 3FN)
     * 
     * Beneficio: Integridad referencial garantizada.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "batch_id")
    private Batch batch;

    /**
     * Validación: endTime debe ser mayor que startTime
     */
    @PrePersist
    @PreUpdate
    private void validateTimeRange() {
        if (endTime != null && startTime != null && !endTime.isAfter(startTime)) {
            throw new IllegalArgumentException(
                String.format("endTime must be greater than startTime for weekday %d", weekday)
            );
        }
    }

    /**
     * Helpers para origen de horario.
     */
    public boolean isFromRoomAssignment() {
        return source == ScheduleSource.ROOM_ASSIGNMENT;
    }

    public boolean isManual() {
        return source == ScheduleSource.MANUAL;
    }

    public boolean canBeEditedByProfessional() {
        return isEditable != null && isEditable;
    }

    /**
     * Verifica si este bloque pertenece a un conjunto de horarios.
     */
    public boolean belongsToScheduleSet() {
        return scheduleSet != null || batch != null;
    }

    /**
     * Obtiene el identificador del conjunto al que pertenece.
     * @return "SET-{id}" si tiene scheduleSet, batch.getId() si lo tiene, o "LOOSE" si es suelto
     */
    public String getScheduleSetIdentifier() {
        if (scheduleSet != null) {
            return "SET-" + scheduleSet.getId();
        }
        return batch != null ? batch.getId() : "LOOSE";
    }
}

