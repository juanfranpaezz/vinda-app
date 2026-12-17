package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.CoordinationVoteType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "coordination_proposal_votes",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_coord_vote_proposal_user", columnNames = {"proposal_id", "user_id"})
        }
)
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"proposal", "user", "flexibleEvent"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CoordinationProposalVote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "proposal_id", nullable = false)
    private GroupProposal proposal;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CoordinationVoteType vote;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "flexible_event_id")
    private PersonalEvent flexibleEvent;

    @Column(name = "responded_at", nullable = false)
    private LocalDateTime respondedAt;
}
