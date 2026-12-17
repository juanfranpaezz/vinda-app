package com.vinda.vinda.model.entity;

import com.vinda.vinda.util.EncryptedStringConverter;
import jakarta.persistence.*;
import lombok.*;
import com.vinda.vinda.utils.TimezoneUtils;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Stores OAuth2 tokens for the Google Calendar integration per professional+company.
 *
 * Multi-tenant: every row is scoped by companyId (R-04).
 * The @Filter enforces tenant isolation when Hibernate filters are active.
 *
 * Security: accessToken and refreshToken are encrypted at rest using AES-256-GCM
 * via EncryptedStringConverter (A-03 TIER-A fix 2026-05-26).
 * Migration strategy: encrypt-on-write going forward. Tokens already in DB without
 * the "enc:" prefix are returned as-is by the converter (backward-compatible read),
 * and automatically encrypted on the next save (token refresh, typically within hours
 * for Google OAuth access tokens which expire every ~60 minutes).
 *
 * Scope requested: calendar.readonly ONLY (F-03 fix 2026-04-18).
 *   calendar.events (write) was removed — only read is needed for slot exclusion.
 */
@Entity
@Table(
    name = "google_calendar_tokens",
    indexes = {
        @Index(name = "idx_gcal_professional_company", columnList = "professional_id,company_id", unique = true),
        @Index(name = "idx_gcal_company", columnList = "company_id")
    }
)
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"accessToken", "refreshToken"}) // never log tokens
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GoogleCalendarToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * The professional who connected their Google Calendar.
     * One professional can only have one token per company (unique index above).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_id", nullable = false)
    private ProfessionalProfile professional;

    /**
     * Company scope — multi-tenant isolation (R-04).
     * Cannot be null: independent professionals are not supported in phase 1.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /**
     * Short-lived Google OAuth2 access token — AES-256-GCM encrypted at rest (S-19, A-03).
     * The converter transparently encrypts on write and decrypts on read.
     * Legacy plaintext values (pre-2026-05-26) are returned as-is and re-encrypted on next save.
     */
    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "access_token", nullable = false, columnDefinition = "TEXT")
    private String accessToken;

    /**
     * Long-lived refresh token — used to obtain new access tokens when expired (S-19, A-03).
     * AES-256-GCM encrypted at rest. Never expires unless user explicitly revokes in Google settings.
     * The converter transparently encrypts on write and decrypts on read.
     */
    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "refresh_token", columnDefinition = "TEXT")
    private String refreshToken;

    /**
     * UTC timestamp when the access token expires.
     * GoogleCalendarService.refreshIfNeeded() checks this before every API call.
     */
    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    /**
     * OAuth2 scopes granted by the user, space-separated.
     * Expected: "https://www.googleapis.com/auth/calendar.readonly" (F-03: calendar.events removed)
     */
    @Column(name = "scope", columnDefinition = "TEXT")
    private String scope;

    /**
     * Timestamp of the last successful sync with Google Calendar.
     * Used for monitoring and to detect stale tokens.
     */
    @Column(name = "last_sync_at")
    private LocalDateTime lastSyncAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Returns true if the access token has expired (or will expire within 60 seconds).
     * A 60-second buffer prevents edge cases where the token expires mid-request.
     */
    public boolean isAccessTokenExpired() {
        if (expiresAt == null) {
            // No expiry info — assume expired to force a refresh
            return true;
        }
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        return TimezoneUtils.nowDateTimeFallback().isAfter(expiresAt.minusSeconds(60));
    }
}
