package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.CoordinationSession;
import com.vinda.vinda.model.entity.GroupProposal;
import com.vinda.vinda.model.enums.GroupProposalStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface GroupProposalRepository extends JpaRepository<GroupProposal, Long> {

    List<GroupProposal> findBySessionOrderByCreatedAtDesc(CoordinationSession session);

    // WAVE-C4 fix CAT09-P-028 (audit 2026-04-25): Pageable overload for capped reads.
    // A coordination session with 20 members can accumulate 50+ proposals (each counter-proposal
    // is its own row); this overload lets the service request a bounded slice instead of
    // pulling every historical proposal. Default cap applied at service level (CoordinationServiceImpl).
    List<GroupProposal> findBySessionOrderByCreatedAtDesc(CoordinationSession session, Pageable pageable);

    long countBySession(CoordinationSession session);

    Optional<GroupProposal> findFirstBySessionAndStatusOrderByCreatedAtDesc(
            CoordinationSession session, GroupProposalStatus status);
}
