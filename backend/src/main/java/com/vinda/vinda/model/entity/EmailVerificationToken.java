package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import com.vinda.vinda.utils.TimezoneUtils;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "email_verification_tokens",
       indexes = {
           @Index(name = "idx_evt_token", columnList = "token"),
           @Index(name = "idx_evt_user", columnList = "user_account_id"),
           @Index(name = "idx_evt_expires", columnList = "expires_at")
       })
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"userAccount"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmailVerificationToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    // 2026-05-16 migration: this column now stores the SHA-256 hash of a 6-digit numeric code
    // (length=64 hex chars) instead of the SHA-256 hash of a long Base64 token. Column kept at
    // length=128 for back-compat with existing rows; new rows will only use 64 chars. Lookup
    // (findByToken) still uses the hex string — code → sha256Hex(code) → DB lookup.
    @Column(nullable = false, unique = true, length = 128)
    private String token;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_account_id", nullable = false)
    private UserAccount userAccount;

    @Column(nullable = false, name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "used_at")
    private LocalDateTime usedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    // 2026-05-16 (6-digit code flow): attempts and lastResendAt columns added for brute-force
    // protection and resend cooldown. Defaults must be set explicitly because Lombok @Builder
    // skips field initializers when builder() is used without calling the setter.
    // attempts: number of failed verify attempts. When attempts >= MAX_ATTEMPTS the token is
    // invalidated (used_at=now with a sentinel "burned" semantics) and the user must request
    // a fresh code. 5 attempts at 1M possible codes = 5/1_000_000 brute force success rate per
    // token; combined with 15-min TTL + IP rate limit, total surface is microscopic.
    @Column(nullable = false, name = "attempts")
    @Builder.Default
    private Integer attempts = 0;

    // lastResendAt: timestamp of the last resend triggered for this token's user. Used to enforce
    // the 60s per-account cooldown ON TOP OF the existing /h rate limit and the IP-level filter.
    // Three layers: 60s account cooldown (UX) + 3/hour account (cost) + 15/15min IP (DoS).
    @Column(name = "last_resend_at")
    private LocalDateTime lastResendAt;

    public boolean isExpired() {
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        return TimezoneUtils.nowDateTimeFallback().isAfter(expiresAt);
    }

    public boolean isUsed() {
        return usedAt != null;
    }
}
