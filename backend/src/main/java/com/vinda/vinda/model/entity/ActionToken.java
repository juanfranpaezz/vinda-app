package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import com.vinda.vinda.utils.TimezoneUtils;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Single-use action token for step-up authentication on destructive admin operations.
 *
 * Design decisions:
 * - tokenHash stores BCrypt hash, not plaintext — prevents credential exposure if DB is
 *   dumped. BCrypt compare is constant-time by design, closing timing-attack surface.
 *   (ADMIN-07, R-STEP-UP)
 *
 * - No companyId column: ADMINISTRATOR role is platform-wide, not tenant-scoped.
 *   Admin action tokens belong to a UserAccount (global), not a Company. R-04 does not
 *   apply here because the admin panel has intentionally no tenant boundary — this is
 *   documented in AdminService.java Javadoc: "No companyId filtering applies here".
 *
 * - TTL: 5 minutes (expiresAt = createdAt + 5min). Short TTL minimises window if a
 *   token hash is leaked from DB. RFC 6238 TOTP uses 30s; 5min is generous but still
 *   closes the JWT-theft → mass-suspend blast-radius described in ADMIN-07.
 *
 * - Single-use enforced by usedAt: once set, verify() rejects any second call.
 *   Race-condition note: the service uses a @Transactional+pessimistic lock on verify
 *   so concurrent double-use is impossible at the DB level.
 *
 * - action column records WHAT the token authorises (e.g. "SUSPEND_COMPANY").
 *   Prevents cross-action replay: a token issued for SUSPEND cannot be used to DELETE.
 */
@Entity
@Table(name = "action_tokens",
       indexes = {
           @Index(name = "idx_at_admin", columnList = "admin_user_account_id"),
           @Index(name = "idx_at_expires", columnList = "expires_at"),
           @Index(name = "idx_at_used", columnList = "used_at")
       })
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"admin", "tokenHash"}) // tokenHash excluded: never log credential material
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ActionToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * BCrypt hash of the raw token returned to the admin client.
     * Never expose this field outside the verification path.
     */
    @Column(name = "token_hash", nullable = false, length = 80)
    private String tokenHash;

    /**
     * The admin who requested this token. Must be ADMINISTRATOR role.
     * Validation happens in ActionTokenServiceImpl.request().
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "admin_user_account_id", nullable = false)
    private UserAccount admin;

    /**
     * Name of the action this token authorises (e.g. "SUSPEND_COMPANY", "TOGGLE_USER_ACTIVE").
     * Checked at verify time — token cannot be reused across different action types.
     */
    @Column(name = "action", nullable = false, length = 80)
    private String action;

    /**
     * UTC timestamp when this token expires. Set to now+5min at creation.
     * 5-minute TTL: matches the UX expectation (admin reads email, returns, confirms)
     * while minimising blast radius of a compromised DB snapshot. R-STEP-UP.
     */
    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    /**
     * Set when the token is successfully consumed. Null = unused.
     * Single-use invariant: any non-null value causes verify() to reject.
     */
    @Column(name = "used_at")
    private LocalDateTime usedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    public boolean isExpired() {
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        return TimezoneUtils.nowDateTimeFallback().isAfter(expiresAt);
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    /** Returns true only if within TTL and not yet consumed. */
    public boolean isValid() {
        return !isExpired() && !isUsed();
    }
}
