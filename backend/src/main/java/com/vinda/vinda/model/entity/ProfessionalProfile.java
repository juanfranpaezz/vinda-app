package com.vinda.vinda.model.entity;

import com.vinda.vinda.util.EncryptedStringConverter;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Perfil del profesional (nutricionista, psicólogo, etc.).
 *
 * Actualizado para soportar sistema multi-empresa:
 * - Relación 1:1 con UserAccount de rol PROFESSIONAL (para profesionales independientes)
 * - isIndependent: true si no está asociado a empresa
 * - La relación con empresas se maneja vía ProfessionalCompanyAssignment
 *
 * Aplica Single Responsibility Principle - solo representa el perfil del profesional.
 */
@Entity
@Table(name = "professional_profiles",
       indexes = {
           @Index(name = "idx_professional_user_account", columnList = "user_account_id"),
           @Index(name = "idx_professional_independent", columnList = "is_independent"),
           @Index(name = "idx_professional_created_at", columnList = "created_at")
       })
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"userAccount"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @OneToOne
    @JoinColumn(name = "user_account_id", nullable = false, unique = true)
    private UserAccount userAccount;

    @Column(name = "is_independent", nullable = false)
    @Builder.Default
    private Boolean isIndependent = true;

    @Column(nullable = false, name = "full_name")
    private String fullName;

    @Column(name = "phone")
    private String phone;

    @Column(name = "bio", columnDefinition = "TEXT")
    private String bio;

    @Column(name = "avatar_url")
    private String avatarUrl;

    @Column(nullable = false, name = "default_slot_minutes")
    @Builder.Default
    private Integer defaultSlotMinutes = 45;

    @Column(nullable = false, name = "timezone")
    @Builder.Default
    private String timezone = "America/Argentina/Buenos_Aires";

    @Column(name = "min_hours_before_change_or_cancel")
    @Builder.Default
    private Integer minHoursBeforeChangeOrCancel = 24;

    @Column(name = "daily_briefing_email_enabled", nullable = false)
    @Builder.Default
    private Boolean dailyBriefingEmailEnabled = false;

    // ==================== MARKETPLACE API OAUTH (LF-6 2026-04-28) ====================

    /** S-19: AES-256-GCM encrypted. NULL = no OAuth configured (Camino A fallback). */
    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "mp_access_token", length = 800)
    private String mpAccessToken;

    /** S-19: AES-256-GCM encrypted. Tokens expire every 6 months (Riesgo R2). */
    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "mp_refresh_token", length = 800)
    private String mpRefreshToken;

    /** ProfessionalOAuthTokenRefreshScheduler renews 30d before expiry. */
    @Column(name = "mp_token_expires_at")
    private LocalDateTime mpTokenExpiresAt;

    /** MP collector_id. NULL until OAuth completed. */
    @Column(name = "mp_user_id", length = 100)
    private String mpUserId;

    /** Informative label (e.g. "barbie.psi"). NOT the real CBU alias. NOT hardcoded. */
    @Column(name = "payout_alias_label", length = 100)
    private String payoutAliasLabel;

    /**
     * TRUE = split activo para este profesional (usa mpAccessToken en cobros — Camino B).
     * FALSE = Camino A fallback (owner recibe todo).
     * Auto-set to TRUE on successful OAuth, reset to FALSE on disconnect.
     * (LF-6 2026-04-28 — feedback_no_hardcode_configurable.md)
     */
    @Column(name = "marketplace_split_active", nullable = false)
    @Builder.Default
    private Boolean marketplaceSplitActive = Boolean.FALSE;

    // ==================== PAYPAL POR PROFESIONAL (LF-7 2026-05-16, Q3=B) ====================
    // Modelo Laura: cada profesional empleada conecta su propia cuenta PayPal Business
    // pegando manualmente clientId + clientSecret (mismo patrón que Company.paypal*).
    // NO usa OAuth Connect porque requiere app PayPal certificada con scopes especiales
    // (proyecto en sí mismo, V1.5+). El modelo "pegar credenciales" replica funcionalmente
    // el comportamiento del split MP sin requerir OAuth real.

    /**
     * PayPal Business client_id del profesional (público).
     * Pegado por el owner desde el panel PayPal Developer del profesional.
     * NULL = profesional no configuró PayPal aún.
     */
    @Column(name = "paypal_client_id", length = 200)
    private String paypalClientId;

    /**
     * PayPal Business client_secret del profesional — encriptado AES-256-GCM.
     * Mismo converter que Company.paypalClientSecretEncrypted.
     * NUNCA loguear este valor. JPA aplica el converter al persistir/recuperar.
     */
    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "paypal_client_secret_encrypted", length = 500)
    private String paypalClientSecretEncrypted;

    /**
     * Modo PayPal del profesional: LIVE o SANDBOX.
     * Default LIVE (producción real). Si el owner activa SANDBOX el profesional debe
     * tener credenciales sandbox.
     */
    @Column(name = "paypal_mode", length = 10)
    @Builder.Default
    private String paypalMode = "LIVE";

    /**
     * PayPal merchant_id del profesional. Capturado trust-on-first-use al primer webhook
     * exitoso. NULL hasta que llegue el primer webhook.
     */
    @Column(name = "paypal_merchant_id", length = 50)
    private String paypalMerchantId;

    /**
     * Label informativo del PayPal del profesional (ej: "barbie@gmail.com").
     * NO es el merchant_id real ni el clientId completo — solo para mostrar al owner
     * "qué cuenta es esta" sin exponer credenciales.
     */
    @Column(name = "paypal_payout_alias_label", length = 100)
    private String paypalPayoutAliasLabel;

    /**
     * PayPal webhook_id del profesional — registrado por el owner en el panel
     * PayPal Developer de la app del profesional. Necesario para verificar firmas
     * de webhooks que vengan de pagos a la cuenta del profesional (split activo).
     *
     * <p>Sin este valor, los webhooks correspondientes al cobro split del profesional
     * NO se pueden verificar (fail-closed en {@link com.vinda.vinda.service.paypal.PaypalWebhookVerifier}).
     * Se persiste en TEXTO PLANO igual que {@code Company.paypalWebhookId} — no es
     * secreto (PayPal devuelve este valor al cliente al crear la suscripción de webhook).
     * NULL = no configurado todavía.
     */
    @Column(name = "paypal_webhook_id", length = 100)
    private String paypalWebhookId;

    /**
     * TRUE = split PayPal activo para este profesional (usa sus credenciales en cobros USD).
     * FALSE = todo al owner. Auto-set TRUE al guardar credenciales válidas, FALSE al disconnect.
     */
    @Column(name = "paypal_split_active", nullable = false)
    @Builder.Default
    private Boolean paypalSplitActive = Boolean.FALSE;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;
}
