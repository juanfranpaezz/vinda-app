package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.ConsentAction;
import com.vinda.vinda.model.enums.ConsentChannel;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.Immutable;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Registro de auditoría inmutable de eventos de consentimiento.
 *
 * @Immutable: Hibernate previene cualquier UPDATE sobre esta entidad.
 * Cada cambio de consentimiento = INSERT de nueva fila (nunca UPDATE de fila existente).
 * Semántica de revocación: INSERT con action=REVOKE (no borrar el GRANT anterior).
 *
 * Requerido por Ley 25.326 Argentina:
 *   - Art. 6 (consentimiento libre, expreso, informado): ConsentChannel acredita el medio.
 *   - Art. 8 (revocación sin efecto retroactivo): el GRANT histórico permanece inmutable.
 *   - Art. 14 (derecho de acceso): el consumidor puede consultar su historial vía endpoint C.3.b.
 *
 * companyId está denormalizado (además de via FK companyConsumerLink.company.id)
 * para que el @Filter tenantFilter funcione eficientemente sin JOIN.
 * Patrón equivalente a otros entities con @Filter en el mismo package (R-04).
 */
@Entity
@Immutable
@Table(
    name = "consent_records",
    indexes = {
        @Index(name = "idx_cr_link",        columnList = "company_consumer_link_id"),
        @Index(name = "idx_cr_company",     columnList = "company_id"),
        @Index(name = "idx_cr_recorded_at", columnList = "recorded_at")
    }
)
// @FilterDef declarado a nivel package en package-info.java (R-04 multi-tenant)
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"companyConsumerLink"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ConsentRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Link al que corresponde este evento de consentimiento.
     *
     * FK nullable — Art. 8 immutability requirement: consent records are retained as an
     * anonymized legal audit trail even after the CompanyConsumerLink is hard-deleted
     * (Ley 25.326 Art. 8 — revocation non-retroactive). When HardDeleteScheduler deletes
     * the link, the DB FK cascades to SET NULL here (ON DELETE SET NULL on the FK constraint).
     * The record itself stays; companyId (denormalized column) still identifies the company.
     *
     * R-phase BLOCKER-1 (2026-04-24): previously nullable=false, which caused MySQL errno 1451
     * (FK constraint violation) whenever HardDeleteScheduler tried to delete a CompanyConsumerLink
     * that had associated ConsentRecords — preventing ALL Art. 16 hard-deletes from completing.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_consumer_link_id", nullable = true,
                foreignKey = @ForeignKey(name = "fk_cr_link",
                                         foreignKeyDefinition = "FOREIGN KEY (company_consumer_link_id) REFERENCES company_consumer_links(id) ON DELETE SET NULL"))
    private CompanyConsumerLink companyConsumerLink;

    /**
     * ID del negocio, denormalizado para eficiencia del @Filter tenantFilter.
     * Debe ser igual a companyConsumerLink.company.id — el service lo enforza al crear.
     */
    @Column(name = "company_id", nullable = false)
    private Long companyId;

    // ==================== ACCIÓN ====================

    /**
     * Tipo de acción de consentimiento (GRANT, REVOKE, UPDATE).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 20)
    private ConsentAction action;

    /**
     * Tipo de permiso afectado.
     * Valores esperados: "ALL_DEFAULTS" (consent inicial) | "DIRECT_BOOKING" |
     *   "AI_PROPOSE" | "CANCEL" | "RESCHEDULE" | "SHARE_HISTORY" |
     *   "REMINDER_SEND" | "PAYMENT_COLLECTION"
     * "ALL_DEFAULTS" se usa cuando el consumidor otorga/revoca el consentimiento completo.
     */
    @Column(name = "permission_type", nullable = false, length = 50)
    private String permissionType;

    /**
     * Valor anterior del permiso (null para primer GRANT, true para REVOKE o UPDATE desde activo).
     */
    @Column(name = "old_value")
    private Boolean oldValue;

    /**
     * Valor nuevo del permiso. Nunca null (false = revocado, true = activo).
     */
    @Column(name = "new_value", nullable = false)
    private Boolean newValue;

    // ==================== CANAL Y VERSIÓN ====================

    /**
     * Canal a través del cual se registró el evento de consentimiento.
     * Requerido por Ley 25.326 Art. 6 para acreditar el medio de obtención.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 20)
    private ConsentChannel channel;

    /**
     * Versión de Privacy Policy / T&C vigente al momento del consentimiento (ej: "v1.0").
     * Permite detectar si el consumidor necesita re-consent cuando se actualiza la policy.
     * Lógica de re-consent forzado = DEFERRED V1.1, pero el campo existe ya en V1.
     */
    @Column(name = "consent_version", nullable = false, length = 20)
    private String consentVersion;

    /**
     * Dirección IP del solicitante (IPv4 o IPv6, máx 45 chars).
     * Null para eventos SYSTEM (auto-revocación) o cuando no aplica (WA no tiene IP).
     */
    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    /**
     * User-agent del cliente al momento del consent.
     * Null para eventos SYSTEM o WA.
     */
    @Column(name = "user_agent", length = 500)
    private String userAgent;

    // ==================== TIMESTAMP ====================

    /**
     * Timestamp exacto del evento. Siempre NOT NULL.
     * Se establece en @PrePersist (no updatable al ser @Immutable).
     */
    @Column(name = "recorded_at", nullable = false, updatable = false)
    private LocalDateTime recordedAt;

    /**
     * ID del usuario que realizó la acción (JWT subject).
     * Null = acción del SYSTEM (auto-revocación, expiración, etc.).
     *
     * Nunca puede ser el ID del negocio: el service enforza que solo el consumidor
     * puede crear ConsentRecord (D-SEC-3). Ver endpoint C.3.a en D_IMPLEMENTATION_PLAN.
     */
    @Column(name = "recorded_by_user_id")
    private Long recordedByUserId;

    // ==================== LIFECYCLE ====================

    /**
     * Establece recordedAt al momento de la inserción.
     * @Immutable garantiza que no habrá updates posteriores.
     */
    @PrePersist
    void onPrePersist() {
        if (recordedAt == null) {
            // UTC explicit: avoids server-tz drift in immutable Ley 25.326 audit log (MF-5)
            recordedAt = LocalDateTime.now(ZoneOffset.UTC);
        }
    }
}
