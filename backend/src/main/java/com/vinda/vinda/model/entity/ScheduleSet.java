package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.FixedClassPeriodStartMode;
import com.vinda.vinda.model.enums.Weekday;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Conjunto de Horarios (Schedule Set).
 * 
 * V14 Refactor (2026-01-14):
 * - ELIMINADO deleted_at + @SQLDelete → usa isActive existente
 * - Soft delete ahora via isActive=false
 * 
 * Agrupa múltiples bloques de horario bajo un mismo identificador lógico,
 * con metadatos descriptivos y configuración compartida.
 * 
 * Ejemplo:
 * - Nombre: "Horario Verano 2026"
 * - Descripción: "Horario reducido Lun-Jue 8:00-14:00"
 * - Vigencia: 1 Jul 2026 - 31 Ago 2026
 * - 32 bloques generados
 * 
 * @author Staff Engineer
 * @since 2026-01-05
 */
@Entity
@Table(name = "schedule_sets",
       indexes = {
           @Index(name = "idx_schedule_set_professional", columnList = "professional_id"),
           @Index(name = "idx_schedule_set_company", columnList = "company_id"),
           @Index(name = "idx_schedule_set_active", columnList = "is_active"),
           @Index(name = "idx_schedule_set_dates", columnList = "valid_from,valid_until")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
// B6 F-10 fix (2026-04-25): @SQLRestriction soft-delete filter — every Spring Data
// finder hides isActive=false rows automatically. Replaces fragile manual isActive=true
// checks scattered across the repository. Native queries that need to bypass this
// (e.g. admin recovery views) must use @Query nativeQuery=true with explicit override.
@SQLRestriction("is_active = true")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"professional", "company", "weekdayEntities", "scheduleBlocks"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScheduleSet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    // ===== RELACIONES =====

    /**
     * Profesional al que pertenece el conjunto de horarios.
     * Obligatorio.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_id", nullable = false)
    private ProfessionalProfile professional;

    /**
     * Empresa a la que pertenece el conjunto (nullable).
     * Si es null, es profesional independiente.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id")
    private Company company;

    // ===== METADATOS DESCRIPTIVOS =====

    /**
     * Nombre descriptivo del conjunto.
     * Ejemplo: "Horario Verano 2026", "Horario Oficina Principal"
     */
    @Column(nullable = false, length = 100)
    private String name;

    /**
     * Descripción opcional del conjunto.
     * Ejemplo: "Horario reducido para época estival"
     */
    @Column(length = 500)
    private String description;

    // ===== CONFIGURACIÓN =====

    /**
     * Duración estándar de cada slot en minutos.
     * Ejemplo: 45, 60, 90
     * Máximo práctico: 240 minutos.
     * 
     * OPTIMIZACIÓN NIVEL 1: SMALLINT UNSIGNED (ahorra 2 bytes/registro)
     * Rango: 0-65535 (suficiente para minutos)
     */
    @Column(name = "slot_duration_minutes", columnDefinition = "SMALLINT UNSIGNED")
    private Integer slotDurationMinutes;

    // ===== RANGO DE VALIDEZ =====

    /**
     * Fecha desde la cual el conjunto es válido.
     * Nullable = válido desde siempre.
     */
    @Column(name = "valid_from")
    private LocalDate validFrom;

    /**
     * Fecha hasta la cual el conjunto es válido.
     * Nullable = válido indefinidamente.
     */
    @Column(name = "valid_until")
    private LocalDate validUntil;

    // ===== PATRÓN DE RECURRENCIA =====

    /**
     * Tipo de recurrencia.
     * Valores: WEEKLY, CUSTOM
     */
    @Column(name = "recurrence_type", length = 20)
    private String recurrenceType;

    /**
     * Días de la semana para recurrencia WEEKLY (NUEVO - optimizado).
     * Relación M:N con tabla intermedia.
     * 
     * FETCH: LAZY por defecto para evitar N+1 queries.
     */
    @OneToMany(mappedBy = "scheduleSet", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<ScheduleSetWeekday> weekdayEntities = new ArrayList<>();

    /**
     * @deprecated DEPRECATED: Use {@link #weekdayEntities} y {@link #getWeekdays()} instead.
     * 
     * Este campo almacenaba: "1,2,3,4,5" donde 1=Lunes, 7=Domingo
     * OPTIMIZACIÓN NIVEL 1: Marcado para eliminación, usar weekdayEntities
     * 
     * ⚠️ NO usar en nuevo código. Será eliminado en próxima versión.
     */
    @Deprecated(since = "2026-01-09", forRemoval = true)
    @Column(name = "days_of_week", length = 50)
    private String daysOfWeek;

    // ===== MODALIDADES DE RESERVA =====

    @Column(name = "allow_normal_booking", nullable = false)
    @Builder.Default
    private Boolean allowNormalBooking = true;

    @Column(name = "allow_membership", nullable = false)
    @Builder.Default
    private Boolean allowMembership = false;

    @Column(name = "allow_fixed_class", nullable = false)
    @Builder.Default
    private Boolean allowFixedClass = false;

    // ===== CONFIGURACIÓN CLASE FIJA =====

    @Column(name = "fixed_class_monthly_price", precision = 10, scale = 2)
    private BigDecimal fixedClassMonthlyPrice;

    @Column(name = "fixed_class_currency", length = 3)
    @Builder.Default
    private String fixedClassCurrency = "ARS";

    @Enumerated(EnumType.STRING)
    @Column(name = "fixed_class_period_start_mode", length = 30)
    private FixedClassPeriodStartMode fixedClassPeriodStartMode;

    /** Si se cobra proporcional cuando el cliente se inscribe a mitad de mes. */
    @Column(name = "fixed_class_prorated_late_join", nullable = false)
    @Builder.Default
    private Boolean fixedClassProratedLateJoin = false;

    /** Días de gracia para pagar antes de cancelar la inscripción. Null = sin gracia. */
    @Column(name = "fixed_class_grace_period_days")
    private Integer fixedClassGracePeriodDays;

    /** Si permite clase de prueba (máx 1/año/servicio/cliente). */
    @Column(name = "fixed_class_trial_enabled", nullable = false)
    @Builder.Default
    private Boolean fixedClassTrialEnabled = false;

    /** Capacidad máxima por sesión. 1 = individual, >1 = grupal. */
    @Column(name = "fixed_class_max_capacity", nullable = false)
    @Builder.Default
    private Integer fixedClassMaxCapacity = 1;

    /**
     * N-44: Nivel de dificultad/habilidad requerido para la clase.
     * Sugeridos: "Principiante", "Intermedio", "Avanzado".
     * Nullable — applies to dance/yoga/pilates style classes.
     */
    @Column(name = "level", length = 50)
    private String level;

    // ===== ESTADO =====

    /**
     * Indica si el conjunto está activo.
     * FALSE = desactivado (soft delete).
     */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    /**
     * Identificador único de batch para agrupar bloques.
     * Formato: "set-{timestamp}-{uuid}"
     * Generado automáticamente en @PrePersist.
     */
    @Column(name = "batch_id", length = 100, unique = true)
    private String batchId;

    // ===== TIMESTAMPS =====

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    // ===== RELACIÓN BIDIRECCIONAL =====

    /**
     * Bloques de horario pertenecientes a este conjunto.
     * Relación bidireccional con orphanRemoval para limpiar automáticamente.
     */
    @OneToMany(mappedBy = "scheduleSet", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<ProfessionalSchedule> scheduleBlocks = new ArrayList<>();

    // ===== MÉTODOS HELPER =====

    /**
     * Agrega un bloque de horario al conjunto.
     * Mantiene sincronizada la relación bidireccional.
     */
    public void addScheduleBlock(ProfessionalSchedule block) {
        scheduleBlocks.add(block);
        block.setScheduleSet(this);
    }

    /**
     * Remueve un bloque de horario del conjunto.
     * Mantiene sincronizada la relación bidireccional.
     */
    public void removeScheduleBlock(ProfessionalSchedule block) {
        scheduleBlocks.remove(block);
        block.setScheduleSet(null);
    }

    /**
     * Genera batchId único para este conjunto.
     * Formato: "set-{timestamp}-{randomUUID}"
     * Se ejecuta automáticamente antes de persistir.
     */
    @PrePersist
    public void generateBatchId() {
        if (batchId == null) {
            batchId = String.format("set-%d-%s",
                    System.currentTimeMillis(),
                    java.util.UUID.randomUUID().toString().substring(0, 8));
        }
    }

    /**
     * Verifica si el conjunto está vigente en una fecha específica.
     */
    public boolean isValidOn(LocalDate date) {
        if (!isActive) {
            return false;
        }
        if (validFrom != null && date.isBefore(validFrom)) {
            return false;
        }
        if (validUntil != null && date.isAfter(validUntil)) {
            return false;
        }
        return true;
    }
    
    // ===== MÉTODOS HELPER PARA WEEKDAYS =====
    
    /**
     * Obtiene la lista de días de la semana (Weekday enum).
     * Extrae de la relación M:N optimizada.
     */
    public List<Weekday> getWeekdays() {
        if (weekdayEntities == null || weekdayEntities.isEmpty()) {
            // Fallback a campo legacy si existe
            if (daysOfWeek != null && !daysOfWeek.isEmpty()) {
                return parseWeekdaysFromString(daysOfWeek);
            }
            return new ArrayList<>();
        }
        return weekdayEntities.stream()
                .map(ScheduleSetWeekday::getWeekday)
                .toList();
    }
    
    /**
     * Establece los días de la semana desde una lista de Weekday.
     * Actualiza la relación M:N.
     */
    public void setWeekdays(List<Weekday> weekdays) {
        // Limpiar entidades existentes
        if (weekdayEntities == null) {
            weekdayEntities = new ArrayList<>();
        }
        weekdayEntities.clear();
        
        // Crear nuevas entidades
        if (weekdays != null) {
            for (Weekday day : weekdays) {
                ScheduleSetWeekday entity = ScheduleSetWeekday.builder()
                        .scheduleSet(this)
                        .weekday(day)
                        .build();
                weekdayEntities.add(entity);
            }
        }
        
        // NO llenar el campo deprecated
        this.daysOfWeek = null;
    }
    
    /**
     * Añade un día de la semana al conjunto.
     */
    public void addWeekday(Weekday weekday) {
        if (weekdayEntities == null) {
            weekdayEntities = new ArrayList<>();
        }
        
        boolean exists = weekdayEntities.stream()
                .anyMatch(e -> e.getWeekday() == weekday);
        
        if (!exists) {
            ScheduleSetWeekday entity = ScheduleSetWeekday.builder()
                    .scheduleSet(this)
                    .weekday(weekday)
                    .build();
            weekdayEntities.add(entity);
        }
    }
    
    /**
     * Remueve un día de la semana del conjunto.
     */
    public void removeWeekday(Weekday weekday) {
        if (weekdayEntities != null) {
            weekdayEntities.removeIf(e -> e.getWeekday() == weekday);
        }
    }
    
    /**
     * Parser del formato legacy: "1,2,3,4,5" → List<Weekday>
     */
    private List<Weekday> parseWeekdaysFromString(String weekdaysStr) {
        if (weekdaysStr == null || weekdaysStr.trim().isEmpty()) {
            return new ArrayList<>();
        }
        
        return java.util.Arrays.stream(weekdaysStr.split(","))
                .map(String::trim)
                .map(Integer::parseInt)
                .map(Weekday::fromValue)
                .collect(Collectors.toList());
    }
    
    /**
     * Migración post-load: si hay datos en campo legacy y no en M:N, migrar.
     */
    @PostLoad
    private void migrateDeprecatedWeekdays() {
        if ((weekdayEntities == null || weekdayEntities.isEmpty()) 
            && daysOfWeek != null && !daysOfWeek.isEmpty()) {
            // Migrar de campo legacy a M:N
            setWeekdays(parseWeekdaysFromString(daysOfWeek));
        }
    }
}

