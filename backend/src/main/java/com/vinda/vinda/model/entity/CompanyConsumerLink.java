package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Relación tenant-scoped entre un negocio (Company) y un consumidor (UserAccount).
 *
 * Esta entidad reemplaza el concepto de "ConsumerProfile separada" — ver D_IMPLEMENTATION_PLAN K.5.
 * La privacidad Q6 (aislamiento total entre negocios) se enforza aquí:
 *   - @Filter tenantFilter: toda query de negocio solo ve sus propios links (R-04).
 *   - Los endpoints business-facing stripean campos que podrían revelar si el consumidor
 *     también visita otros negocios (no se expone listado cross-tenant).
 *
 * PermissionProfile está embebido aquí como campos Boolean (no entity separada).
 * Razón: menos indirección = menos surface de bugs; privacidad equivalente vía app-layer checks.
 *
 * Estados del link (5 estados D GHOST_DATA_MODEL_PRESENCIAL W2):
 *   PENDING     → link creado (walk-in o WA init), sin consentimiento activo aún
 *   ACTIVE      → tiene ConsentRecord action=GRANT vigente y activeConsentVersion != null
 *   REVOKED     → consumidor revocó explícitamente (isBlocked=true, blockedReason="self-revoked")
 *   AUTO_REVOKED → sistema revocó por inactividad >72h (isBlocked=true, blockedReason="auto-revoked")
 *   BLOCKED     → negocio bloqueó al consumidor (isBlocked=true, blockedReason != "self/auto-revoked")
 *
 * AUTO_REVOKED es estado final en V1: re-engagement requiere nuevo link (no reactivar el existente).
 * Razón: evitar que negocios "reactiven" consents sin acción explícita del consumidor (Ley 25.326 Art. 8).
 */
@Entity
@Table(
    name = "company_consumer_links",
    indexes = {
        @Index(name = "idx_ccl_company",     columnList = "company_id"),
        @Index(name = "idx_ccl_user",        columnList = "user_account_id"),
        @Index(name = "idx_ccl_phone",       columnList = "pending_phone"),
        @Index(name = "idx_ccl_last_visit",  columnList = "last_visit_at")
    },
    uniqueConstraints = {
        // Un consumidor registrado solo puede tener un link activo por empresa
        @UniqueConstraint(name = "uk_ccl_company_user",  columnNames = {"company_id", "user_account_id"}),
        // Un teléfono pendiente solo puede estar en un link por empresa (evita duplicados ghost)
        @UniqueConstraint(name = "uk_ccl_company_phone", columnNames = {"company_id", "pending_phone"})
    }
)
// @FilterDef declarado a nivel package en package-info.java (R-04 multi-tenant)
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company", "userAccount"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CompanyConsumerLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    // ==================== RELACIONES ====================

    /**
     * Negocio propietario del link.
     * Nunca null: cada link pertenece exactamente a un negocio.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /**
     * Cuenta del consumidor registrado. NULL para cuentas ghost (solo phone como identificador).
     *
     * Constraint de dominio: (userAccount IS NOT NULL) OR (pendingPhone IS NOT NULL).
     * Un link debe tener al menos uno de los dos. Validado en service layer (no DDL para
     * mantener compatibilidad ddl-update sin constraints complejos — ver K.3 D_IMPLEMENTATION_PLAN).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_account_id", nullable = true)
    private UserAccount userAccount;

    /**
     * Teléfono en formato E.164 para cuentas ghost (sin UserAccount vinculada).
     * Se usa como clave de búsqueda cuando llega una reserva walk-in o un mensaje WA
     * de un número que aún no tiene cuenta registrada en VINDA.
     * Se limpia (null) cuando el ghost se convierte a cuenta registrada.
     */
    @Column(name = "pending_phone", length = 30)
    private String pendingPhone;

    // ==================== PERMISSION PROFILE (embedded) ====================

    /**
     * El consumidor permite que el negocio reserve turnos directamente (sin seña/confirmación).
     * Default: true (flujo estándar de reserva sin fricción).
     */
    @Column(name = "allow_direct_booking", nullable = false)
    @Builder.Default
    private Boolean allowDirectBooking = true;

    /**
     * El consumidor permite que la IA proponga turnos en su nombre para este negocio.
     * Default: true (core feature del catálogo D).
     */
    @Column(name = "allow_ai_propose", nullable = false)
    @Builder.Default
    private Boolean allowAiPropose = true;

    /**
     * El consumidor permite cancelar turnos a través de VINDA (WA o app).
     * Default: true.
     */
    @Column(name = "allow_cancel", nullable = false)
    @Builder.Default
    private Boolean allowCancel = true;

    /**
     * El consumidor permite reprogramar turnos a través de VINDA.
     * Default: true.
     */
    @Column(name = "allow_reschedule", nullable = false)
    @Builder.Default
    private Boolean allowReschedule = true;

    /**
     * El consumidor permite que el negocio acceda al historial de visitas para personalización.
     * Default: false (opt-out por defecto — Ley 25.326 principio de minimización de datos).
     *
     * NOTA: aunque esté en false, el negocio siempre puede ver sus PROPIAS reservas del consumidor.
     * Este flag aplica a analytics avanzados o personalización que requieren historial.
     */
    @Column(name = "allow_share_history", nullable = false)
    @Builder.Default
    private Boolean allowShareHistory = false;

    /**
     * El consumidor acepta recibir recordatorios de turno vía WA desde este negocio.
     * Default: true.
     */
    @Column(name = "allow_reminder_send", nullable = false)
    @Builder.Default
    private Boolean allowReminderSend = true;

    /**
     * El consumidor permite que el negocio gestione cobros a través de VINDA.
     * Default: false (requiere consentimiento explícito para operaciones financieras).
     */
    @Column(name = "allow_payment_collection", nullable = false)
    @Builder.Default
    private Boolean allowPaymentCollection = false;

    // ==================== METADATA DE RELACIÓN ====================

    /**
     * Fecha de primer contacto del consumidor con este negocio (walk-in o primer mensaje WA).
     */
    @Column(name = "first_contact_at")
    private LocalDateTime firstContactAt;

    /**
     * Fecha de la última visita o reserva del consumidor en este negocio.
     * Usado para auto-revocar links inactivos >72h (D scheduler).
     */
    @Column(name = "last_visit_at")
    private LocalDateTime lastVisitAt;

    /**
     * Cantidad total de visitas o reservas del consumidor en este negocio.
     * Incrementado en cada reserva completada (no en cancelaciones).
     */
    @Column(name = "visit_count", nullable = false)
    @Builder.Default
    private Integer visitCount = 0;

    /**
     * Si true, el consumidor está bloqueado para este negocio.
     * El motivo determina el tipo de bloqueo (self-revoked, auto-revoked, o bloqueado por negocio).
     */
    @Column(name = "is_blocked", nullable = false)
    @Builder.Default
    private Boolean isBlocked = false;

    /**
     * Motivo del bloqueo. Valores esperados:
     *   "self-revoked"  → consumidor revocó voluntariamente
     *   "auto-revoked"  → sistema revocó por inactividad (estado final V1)
     *   texto libre     → negocio bloqueó al consumidor (ej: "comportamiento inapropiado")
     */
    @Column(name = "blocked_reason", length = 500)
    private String blockedReason;

    // ==================== CONSENT VERSION GATE (Ley 25.326) ====================

    /**
     * Versión de consent activa para este link (ej: "v1.0").
     * null = sin consentimiento activo (link en estado PENDING o REVOKED/AUTO_REVOKED).
     *
     * Cuando la Privacy Policy cambia de versión (v1.0 → v1.1), este campo se compara
     * contra la versión vigente del sistema. Si difieren, se fuerza re-consent al consumidor.
     * La lógica de re-consent es DEFERRED V1.1 — el campo existe ya para no migrar schema después.
     */
    @Column(name = "active_consent_version", length = 20)
    private String activeConsentVersion;

    /**
     * Fecha del último GRANT de consentimiento.
     * Null si nunca hubo un GRANT o si fue revocado.
     */
    @Column(name = "last_consent_granted_at")
    private LocalDateTime lastConsentGrantedAt;

    // ==================== AUDIT ====================

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    // ==================== DOMAIN METHODS ====================

    /**
     * Indica si el consumidor tiene una cuenta registrada en VINDA
     * (en contraposición a ser una cuenta ghost identificada solo por teléfono).
     */
    public boolean isRegistered() {
        return userAccount != null;
    }

    /**
     * Convierte este link ghost a un link vinculado a una cuenta registrada.
     * Solo aplica si el link es ghost (userAccount == null).
     *
     * @param account cuenta verificada del consumidor real
     */
    public void convertToRegistered(UserAccount account) {
        if (this.userAccount != null) {
            throw new IllegalStateException("Link ya está vinculado a una cuenta registrada");
        }
        this.userAccount = account;
        // pendingPhone se mantiene como referencia histórica; puede limpiarse en un job posterior
    }

    /**
     * Indica si el link tiene consentimiento activo (puede recibir acciones IA).
     * Equivalente al estado ACTIVE del link.
     */
    public boolean hasActiveConsent() {
        return activeConsentVersion != null && !Boolean.TRUE.equals(isBlocked);
    }

    /**
     * Marca el link como auto-revocado por inactividad.
     * Estado FINAL en V1: no se puede reactivar (requiere nuevo link).
     * Razón: evitar reactivación sin acción explícita del consumidor (Ley 25.326 Art. 8).
     */
    public void markAutoRevoked() {
        this.isBlocked = true;
        this.blockedReason = "auto-revoked";
        this.activeConsentVersion = null;
    }

    /**
     * Indica si el link fue auto-revocado por el sistema (estado final V1).
     */
    public boolean isAutoRevoked() {
        return Boolean.TRUE.equals(isBlocked) && "auto-revoked".equals(blockedReason);
    }
}
