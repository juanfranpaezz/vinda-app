package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.CoordinationParticipantStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "coordination_participants",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_coord_part_session_user", columnNames = {"coordination_id", "user_id"})
        },
        indexes = {
                @Index(name = "idx_coord_part_user_status", columnList = "user_id,status")
        }
)
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"session", "user", "friendship"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CoordinationParticipant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "coordination_id", nullable = false)
    private CoordinationSession session;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "friendship_id", nullable = false)
    private Friendship friendship;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private CoordinationParticipantStatus status = CoordinationParticipantStatus.INVITED;

    @Column(name = "joined_at")
    private LocalDateTime joinedAt;
}
