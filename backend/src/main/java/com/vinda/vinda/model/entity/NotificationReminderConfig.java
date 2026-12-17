package com.vinda.vinda.model.entity;

import com.vinda.vinda.utils.TimezoneUtils;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Filter;

import java.time.LocalDateTime;

/**
 * Configuración de recordatorios automáticos por empresa.
 *
 * Cada registro define un recordatorio N horas antes del turno.
 * notifyClient y notifyProfessional controlan quién recibe el aviso.
 *
 * Valores por defecto al crear empresa:
 *  - 24h antes → cliente
 *  - 1h  antes → cliente + profesional
 */
@Entity
@Table(
    name = "notification_reminder_config",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_reminder_config_company_hours",
        columnNames = {"company_id", "hours_before"}
    ),
    indexes = @Index(name = "idx_reminder_config_company", columnList = "company_id")
)
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class NotificationReminderConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /** Cuántas horas antes del turno se envía este recordatorio. Mínimo 1. */
    @Column(name = "hours_before", nullable = false)
    private Integer hoursBefore;

    @Column(name = "is_enabled", nullable = false)
    @Builder.Default
    private Boolean isEnabled = true;

    /** Si este recordatorio notifica al CLIENTE. */
    @Column(name = "notify_client", nullable = false)
    @Builder.Default
    private Boolean notifyClient = true;

    /** Si este recordatorio también notifica al PROFESIONAL asignado al turno. */
    @Column(name = "notify_professional", nullable = false)
    @Builder.Default
    private Boolean notifyProfessional = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        this.createdAt = TimezoneUtils.nowDateTimeFallback();
        this.updatedAt = TimezoneUtils.nowDateTimeFallback();
    }

    @PreUpdate
    protected void onUpdate() {
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        this.updatedAt = TimezoneUtils.nowDateTimeFallback();
    }
}
