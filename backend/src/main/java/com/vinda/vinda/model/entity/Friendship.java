package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.FriendshipPrivacyLevel;
import com.vinda.vinda.model.enums.FriendshipStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Amistad entre dos cuentas; orden canónico userA.id menor que userB.id.
 */
@Entity
@Table(
        name = "friendships",
        uniqueConstraints = @UniqueConstraint(columnNames = {"user_a_id", "user_b_id"}),
        indexes = {
                @Index(name = "idx_friendship_user_a_status", columnList = "user_a_id,status"),
                @Index(name = "idx_friendship_user_b_status", columnList = "user_b_id,status")
        }
)
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"userA", "userB", "requestedBy"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Friendship {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_a_id", nullable = false)
    private UserAccount userA;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_b_id", nullable = false)
    private UserAccount userB;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requested_by_id", nullable = false)
    private UserAccount requestedBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private FriendshipStatus status = FriendshipStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(name = "privacy_level_a", nullable = false, length = 20)
    @Builder.Default
    private FriendshipPrivacyLevel privacyLevelA = FriendshipPrivacyLevel.FREE_BUSY;

    @Enumerated(EnumType.STRING)
    @Column(name = "privacy_level_b", nullable = false, length = 20)
    @Builder.Default
    private FriendshipPrivacyLevel privacyLevelB = FriendshipPrivacyLevel.FREE_BUSY;

    @Column(name = "accepted_at")
    private LocalDateTime acceptedAt;

    @Column(name = "rejected_at")
    private LocalDateTime rejectedAt;

    @Column(name = "blocked_by_user_id")
    private Long blockedByUserId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
