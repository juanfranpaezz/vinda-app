package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.PaymentProvider;
import com.vinda.vinda.util.EncryptedStringConverter;
import com.vinda.vinda.utils.TimezoneUtils;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Stores OAuth credentials for a payment provider connected to a company.
 *
 * Each company can connect their own MercadoPago account (OAuth Marketplace model).
 * VINDA never touches the money — payments go directly to the company's MP account.
 *
 * D2: Pago directo al owner (OAuth Marketplace)
 * D3: Cada estudio conecta su propia cuenta MP
 */
@Entity
@Table(name = "payment_integrations",
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_payment_integration_company_provider",
                            columnNames = {"company_id", "provider"})
       },
       indexes = {
           @Index(name = "idx_payment_integration_company", columnList = "company_id"),
           @Index(name = "idx_payment_integration_active", columnList = "company_id,is_active")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company"})
public class PaymentIntegration {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Company that owns this integration. Each company has at most one
     * integration per provider (enforced by unique constraint above).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /**
     * Payment provider (e.g. MERCADOPAGO).
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PaymentProvider provider;

    /**
     * OAuth access token obtained after the company authorizes VINDA.
     * Used to create payment preferences on behalf of this company.
     * S-19: Stored AES-256-GCM encrypted when ENCRYPTION_KEY env var is set.
     * Format: "enc:BASE64(IV||CIPHERTEXT)" or plaintext if key not configured.
     */
    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "access_token", nullable = false, length = 800)
    private String accessToken;

    /**
     * OAuth refresh token for renewing the access token before expiry.
     * S-19: Stored AES-256-GCM encrypted when ENCRYPTION_KEY env var is set.
     */
    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "refresh_token", length = 800)
    private String refreshToken;

    /**
     * MercadoPago user ID of the connected account.
     * Used to verify webhook notifications and identify the seller.
     */
    @Column(name = "provider_user_id", length = 100)
    private String providerUserId;

    /**
     * Public key from MercadoPago (needed for frontend SDK initialization).
     * Read-only after OAuth; used by frontend to render MP components.
     */
    @Column(name = "public_key", length = 200)
    private String publicKey;

    /**
     * When the access token expires. Used to trigger proactive refresh.
     * If null, the token does not expire (some MP app types).
     */
    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    /**
     * Whether this integration is currently active.
     * FALSE = company disconnected MP; no new payments will be processed.
     */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Returns true if the access token is expired or will expire within the next 5 minutes.
     */
    public boolean isTokenExpired() {
        if (expiresAt == null) return false;
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        return TimezoneUtils.nowDateTimeFallback().isAfter(expiresAt.minusMinutes(5));
    }
}
