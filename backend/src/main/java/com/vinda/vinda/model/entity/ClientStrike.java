package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import com.vinda.vinda.utils.TimezoneUtils;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Entidad que representa el contador de strikes de un cliente en una empresa.
 * 
 * Un cliente tiene un contador de strikes POR EMPRESA (multi-tenant).
 * Los strikes se acumulan cuando:
 * - Cancela un turno fuera del tiempo permitido
 * - No se presenta (NO_SHOW)
 * - Cancela repetidamente
 * 
 * Cuando se alcanza el límite definido en StrikePolicy:
 * - Próximas reservas requieren aprobación manual (PENDING_APPROVAL)
 * - Owner puede ver historial de strikes
 * - Owner decide si acepta o rechaza la reserva
 * 
 * Los strikes pueden resetearse:
 * - Manualmente por el owner
 * - Automáticamente según política (reset_strikes_after_days)
 * - Al eliminar la cuenta (CASCADE)
 * 
 * Relación 1:1 por (cliente, empresa) - unique constraint.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Entity
@Table(name = "client_strikes",
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_client_company_strike", 
                           columnNames = {"client_id", "company_id"})
       },
       indexes = {
           @Index(name = "idx_client_strike_client", columnList = "client_id"),
           @Index(name = "idx_client_strike_company", columnList = "company_id"),
           @Index(name = "idx_client_strike_client_company", columnList = "client_id,company_id"),
           @Index(name = "idx_client_strike_count", columnList = "company_id,strike_count")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"client", "company", "familyMember"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientStrike {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Optimistic locking version (B6 F-06 2026-04-25).
     * Defense-in-depth complementing native atomic UPDATE in repository.
     * Catches concurrent read-modify-write paths that bypass the atomic UPDATE
     * (e.g. resetStrikes via service, manual count adjustments via annulStrikeEvent).
     */
    @Version
    @Column(name = "version", nullable = false)
    @Builder.Default
    private Long version = 0L;

    /**
     * Cliente que tiene los strikes.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id", nullable = false)
    private ClientProfile client;

    /**
     * Empresa en la que tiene los strikes.
     * Scoped por empresa (multi-tenant).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /**
     * Cantidad actual de strikes.
     * Se incrementa con cada penalización.
     * Debe ser >= 0.
     */
    @Column(name = "strike_count", nullable = false)
    @Builder.Default
    private Integer strikeCount = 0;

    /**
     * Fecha y hora del último strike registrado.
     * Usado para calcular reseteo automático.
     */
    @Column(name = "last_strike_at")
    private LocalDateTime lastStrikeAt;

    /**
     * Razón del último strike.
     * Ejemplo: "Canceló con 2 horas de anticipación"
     */
    @Column(name = "last_strike_reason", length = 500)
    private String lastStrikeReason;

    /**
     * Contador específico de inasistencias (NO_SHOW) del cliente en esta empresa.
     * Subconjunto de strikeCount — permite reportería diferenciada.
     * Se incrementa cada vez que un profesional u owner marca NO_SHOW.
     */
    @Column(name = "no_show_count", nullable = false)
    @Builder.Default
    private Integer noShowCount = 0;

    /**
     * Notas adicionales sobre el historial de strikes.
     * Puede incluir observaciones del owner o contexto especial.
     */
    @Column(columnDefinition = "TEXT")
    private String notes;

    /**
     * Familiar al que se le asigna el strike (si la cancelación/no-show fue para un familiar).
     * CONSTRAINT lógico: O tiene client_id (turno propio) O family_member_id (turno familiar).
     * Validación en service layer.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "family_member_id")
    private FamilyMember familyMember;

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
        if (strikeCount != null && strikeCount < 0) {
            throw new IllegalArgumentException("strikeCount must be >= 0");
        }
    }

    /**
     * Incrementa el contador de strikes.
     *
     * @param reason Razón del strike
     */
    public void addStrike(String reason) {
        if (strikeCount == null) strikeCount = 0;
        strikeCount++;
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        lastStrikeAt = TimezoneUtils.nowDateTimeFallback();
        lastStrikeReason = reason;
    }

    /**
     * Incrementa el contador de strikes Y el de inasistencias (NO_SHOW).
     * Usar cuando el cliente no se presenta a su turno.
     *
     * @param reason Razón del strike
     */
    public void addNoShowStrike(String reason) {
        addStrike(reason);
        if (noShowCount == null) noShowCount = 0;
        noShowCount++;
    }

    /**
     * Resetea el contador de strikes.
     * 
     * @param reason Razón del reseteo (opcional)
     */
    public void resetStrikes(String reason) {
        strikeCount = 0;
        noShowCount = 0;
        lastStrikeAt = null;
        lastStrikeReason = null;
        if (reason != null) {
            notes = (notes != null ? notes + "\n" : "") + 
                    // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
                    "[" + TimezoneUtils.nowDateTimeFallback() + "] Reset: " + reason;
        }
    }

    /**
     * Verifica si el cliente ha alcanzado el límite según la política.
     */
    public boolean hasReachedLimit(StrikePolicy policy) {
        return policy != null && policy.isStrikeLimitReached(strikeCount);
    }

    /**
     * Verifica si se debe resetear automáticamente según política.
     */
    public boolean shouldAutoReset(StrikePolicy policy) {
        return policy != null && policy.shouldResetStrikes(lastStrikeAt);
    }
}

