package com.vinda.vinda.model.entity;

import com.vinda.vinda.utils.TimezoneUtils;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "password_reset_tokens",
       indexes = {
           @Index(name = "idx_prt_token", columnList = "token"),
           @Index(name = "idx_prt_user", columnList = "user_account_id"),
           @Index(name = "idx_prt_expires", columnList = "expires_at")
       })
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"userAccount"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PasswordResetToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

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

    public boolean isExpired() {
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        return TimezoneUtils.nowDateTimeFallback().isAfter(expiresAt);
    }

    public boolean isUsed() {
        return usedAt != null;
    }
}
