package com.vinda.vinda.model.entity;

import com.vinda.vinda.utils.TimezoneUtils;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Entidad que representa la política unificada de turnos de una empresa.
 *
 * Define:
 * - Máximo de strikes permitidos antes de requerir aprobación manual
 * - Horas mínimas para cancelar sin penalización (días corridos u hábiles)
 * - Comportamiento al alcanzar el límite de strikes
 * - Política de reseteo de strikes (opcional)
 * - Límite de modificaciones por turno (#21)
 * - Si usar días hábiles (de la empresa) para el plazo de cancelación (#20)
 * - Timezone de la empresa para calcular plazos (#20)
 *
 * Cada empresa tiene una única política (relación 1:1).
 *
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 * @since 2026-02-21 (Sprint 3: useBusinessDays, timezone, maxChangesBeforeStrike)
 */
@Entity
@Table(name = "strike_policies",
       indexes = {
           @Index(name = "idx_strike_policy_company", columnList = "company_id")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StrikePolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Empresa a la que pertenece la política.
     * Relación 1:1 - una empresa tiene una única política.
     */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false, unique = true)
    private Company company;

    /**
     * Máximo de strikes permitidos antes de aprobación manual.
     * Default: 3
     */
    @Column(name = "max_strikes", nullable = false)
    @Builder.Default
    private Integer maxStrikes = 3;

    /**
     * Horas mínimas antes del turno para cancelar sin penalización.
     * Default: 24 horas
     */
    @Column(name = "min_hours_before_cancel", nullable = false)
    @Builder.Default
    private Integer minHoursBeforeCancel = 24;

    /**
     * Si TRUE, turnos de clientes con strikes >= maxStrikes pasan a PENDING_APPROVAL.
     * Si FALSE, se permiten reservas automáticas pero se alerta al owner.
     * Default: TRUE
     */
    @Column(name = "auto_pending_approval", nullable = false)
    @Builder.Default
    private Boolean autoPendingApproval = true;

    /**
     * Días después de los cuales se resetean los strikes.
     * NULL = nunca se resetean automáticamente.
     * Ejemplo: 90 = cada 3 meses se resetean
     */
    @Column(name = "reset_strikes_after_days")
    private Integer resetStrikesAfterDays;

    // ==================== SPRINT 3: CANCELACIÓN Y CAMBIOS ====================

    /**
     * Si TRUE, el plazo mínimo de cancelación se mide en días hábiles de la empresa.
     * Día hábil = día en que la empresa tiene turnos generados.
     * Si FALSE (default), se mide en horas corridas.
     *
     * Ejemplo con useBusinessDays=true y minHoursBeforeCancel=48 (2 días):
     * - Si la empresa trabaja lunes/miércoles/viernes y el turno es el viernes,
     *   el cliente debe cancelar antes del lunes de esa misma semana.
     */
    @Column(name = "use_business_days", nullable = false)
    @Builder.Default
    private Boolean useBusinessDays = false;

    /**
     * Timezone de la empresa para calcular plazos de cancelación.
     * Default: America/Argentina/Buenos_Aires
     */
    @Column(name = "timezone", length = 60)
    @Builder.Default
    private String timezone = "America/Argentina/Buenos_Aires";

    /**
     * Máximo de modificaciones (reagendamientos) gratuitas por turno.
     * NULL = sin límite.
     * Al superar este límite, el sistema asigna un strike al cliente.
     */
    @Column(name = "max_changes_before_strike")
    private Integer maxChangesBeforeStrike;

    /**
     * Horas que tiene el cliente para reprogramar o cancelar cuando un profesional registra ausencia.
     * Pasado este plazo, el turno se cancela automáticamente sin penalidad.
     * Default: 24. (#23 rediseño)
     */
    @Column(name = "absence_response_hours", nullable = false)
    @Builder.Default
    private Integer absenceResponseHours = 24;

    /**
     * Si TRUE, cancelar fuera de plazo un turno pagado con créditos de membresía genera strike.
     * FALSE (default): solo pierde el crédito, sin strike adicional.
     */
    @Column(name = "membership_cancellation_causes_strike", nullable = false)
    @Builder.Default
    private Boolean membershipCancellationCausesStrike = false;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Validación de negocio.
     */
    @PrePersist
    @PreUpdate
    private void validate() {
        if (maxStrikes != null && maxStrikes <= 0) {
            throw new IllegalArgumentException("maxStrikes must be greater than 0");
        }
        
        if (minHoursBeforeCancel != null && minHoursBeforeCancel < 0) {
            throw new IllegalArgumentException("minHoursBeforeCancel must be >= 0");
        }
        
        if (resetStrikesAfterDays != null && resetStrikesAfterDays <= 0) {
            throw new IllegalArgumentException("resetStrikesAfterDays must be greater than 0 or NULL");
        }

        if (maxChangesBeforeStrike != null && maxChangesBeforeStrike < 0) {
            throw new IllegalArgumentException("maxChangesBeforeStrike must be >= 0 or NULL");
        }

        if (absenceResponseHours != null && (absenceResponseHours < 1 || absenceResponseHours > 168)) {
            throw new IllegalArgumentException("absenceResponseHours must be between 1 and 168");
        }
    }

    /**
     * Verifica si una cantidad de strikes alcanza el límite.
     */
    public boolean isStrikeLimitReached(int strikeCount) {
        return maxStrikes != null && strikeCount >= maxStrikes;
    }

    /**
     * Verifica si se debe resetear los strikes basado en última fecha.
     */
    public boolean shouldResetStrikes(LocalDateTime lastStrikeAt) {
        if (resetStrikesAfterDays == null || lastStrikeAt == null) {
            return false;
        }
        
        LocalDateTime resetDate = lastStrikeAt.plusDays(resetStrikesAfterDays);
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        return TimezoneUtils.nowDateTimeFallback().isAfter(resetDate);
    }
}

