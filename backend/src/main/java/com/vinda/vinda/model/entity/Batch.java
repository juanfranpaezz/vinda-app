package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.BatchType;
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
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Lote de Creación Masiva.
 * 
 * V14 Refactor (2026-01-14):
 * - ELIMINADO deleted_at + @SQLDelete → reemplazado por isActive boolean
 * - Soft delete ahora via isActive=false (consistente con resto del sistema)
 * 
 * OPTIMIZACIÓN NIVEL 2: Normalización 3FN
 * 
 * Centraliza metadata de lotes que antes estaba duplicada:
 * - appointments.batch_name (repetido N veces)
 * - room_schedule_templates.batch_name (repetido N veces)
 * 
 * Ahora UN registro en batches contiene el nombre y metadata,
 * y las entidades solo tienen FK batch_id.
 * 
 * BENEFICIOS:
 * - 3FN: batch_name no depende transitivamente de appointment_id
 * - Storage: ~30 bytes ahorrados × N entidades por lote
 * - Trazabilidad: Metadata centralizada (quién creó, cuándo, cuántas entidades)
 * - Integridad: Foreign keys garantizan consistencia
 * 
 * CASOS DE USO:
 * - Generar 100 appointments: 1 batch + 100 FK (vs 100× batch_name repetido)
 * - Eliminar lote completo: UPDATE batches SET isActive=false
 * - Auditoría: Ver todos los lotes creados por usuario/empresa/profesional
 * 
 * @author Staff Engineer
 * @since 2026-01-09 (NIVEL 2 Normalización)
 * @since 2026-01-14 (V14 Refactor - isActive)
 */
@Entity
@Table(name = "batches",
       indexes = {
           @Index(name = "idx_batch_type", columnList = "batch_type"),
           @Index(name = "idx_batch_created_by", columnList = "created_by_user_id"),
           @Index(name = "idx_batch_company", columnList = "company_id"),
           @Index(name = "idx_batch_professional", columnList = "professional_id"),
           @Index(name = "idx_batch_created_at", columnList = "created_at"),
           @Index(name = "idx_batch_type_company", columnList = "batch_type,company_id"),
           @Index(name = "idx_batch_professional_created", columnList = "professional_id,created_at")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
// B6 F-10 fix (2026-04-25): @SQLRestriction soft-delete filter — see ScheduleSet for rationale.
@SQLRestriction("is_active = true")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"createdBy", "company", "professional", "room"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Batch {

    /**
     * ID único del lote.
     * Formato: "set-{timestamp}-{uuid}" (generado en aplicación)
     */
    @Id
    @Column(length = 100)
    @EqualsAndHashCode.Include
    private String id;

    /**
     * Nombre descriptivo del lote.
     * Ejemplo: "Turnos Enero 2026", "Horarios Consultorio 1"
     */
    @Column(nullable = false, length = 255)
    private String name;

    /**
     * Tipo de entidades agrupadas en este lote.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "batch_type", nullable = false, length = 20)
    private BatchType batchType;

    /**
     * Cantidad de entidades en este lote.
     * Actualizado automáticamente por triggers en BD.
     */
    @Column(name = "entity_count", columnDefinition = "INT UNSIGNED DEFAULT 0")
    @Builder.Default
    private Integer entityCount = 0;

    /**
     * Usuario que creó el lote.
     * Nullable: puede ser generado por sistema o migración.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_user_id")
    private UserAccount createdBy;

    /**
     * Empresa asociada al lote (si aplica).
     * Nullable: profesionales independientes no tienen empresa.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id")
    private Company company;

    /**
     * Profesional asociado al lote (si aplica).
     * Usado en lotes de horarios (SCHEDULES).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_id")
    private ProfessionalProfile professional;

    /**
     * Sala asociada al lote (si aplica).
     * Usado en lotes de templates (TEMPLATES) y appointments.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "room_id")
    private Room room;

    /**
     * Indica si el lote está activo (soft delete).
     * FALSE = eliminado lógicamente.
     * 
     * V14 Refactor: Reemplaza deleted_at para consistencia.
     */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    /**
     * Configuración JSON de cómo se generó este batch.
     * Permite edición posterior con valores precargados.
     * 
     * V15 Feature (2026-01-17): Guardar "receta" de generación.
     * 
     * Estructura esperada:
     * {
     *   "daysOfWeek": ["MONDAY", "WEDNESDAY", "FRIDAY"],
     *   "startTime": "09:00",
     *   "endTime": "18:00",
     *   "slotDurationMinutes": 30,
     *   "validFrom": "2026-01-01",
     *   "validUntil": "2026-03-31",
     *   "professionalIds": [1, 2, 3]
     * }
     * 
     * Nullable: batches legacy no tienen config.
     */
    @Column(name = "config_json", columnDefinition = "TEXT")
    private String configJson;

    /**
     * Fecha de creación del lote.
     */
    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    /**
     * Fecha de última actualización.
     */
    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    // ===== HELPER METHODS =====

    /**
     * Incrementa el contador de entidades.
     * NOTA: En producción, esto lo hacen los triggers de BD.
     * Este método es útil para tests unitarios.
     */
    public void incrementCount() {
        if (entityCount == null) {
            entityCount = 0;
        }
        entityCount++;
    }

    /**
     * Decrementa el contador de entidades.
     * NOTA: En producción, esto lo hacen los triggers de BD.
     */
    public void decrementCount() {
        if (entityCount != null && entityCount > 0) {
            entityCount--;
        }
    }

    /**
     * Genera un ID único para el lote.
     * Formato: "batch-{timestamp}-{uuid}"
     * 
     * @return ID único
     */
    public static String generateBatchId() {
        return String.format("batch-%d-%s",
                System.currentTimeMillis(),
                java.util.UUID.randomUUID().toString().substring(0, 8));
    }

    /**
     * Verifica si el lote está vacío (sin entidades).
     */
    public boolean isEmpty() {
        return entityCount == null || entityCount == 0;
    }

    /**
     * Obtiene descripción legible del lote.
     * Ejemplo: "APPOINTMENTS: Turnos Enero 2026 (150 entidades)"
     */
    public String getDescription() {
        return String.format("%s: %s (%d entidades)",
                batchType != null ? batchType.name() : "UNKNOWN",
                name != null ? name : "Sin nombre",
                entityCount != null ? entityCount : 0);
    }
}

