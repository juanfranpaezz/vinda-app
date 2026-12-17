package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.CoordinationProposalVote;
import com.vinda.vinda.model.entity.GroupProposal;
import com.vinda.vinda.model.entity.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Repository
public interface CoordinationProposalVoteRepository extends JpaRepository<CoordinationProposalVote, Long> {

    List<CoordinationProposalVote> findByProposal(GroupProposal proposal);

    Optional<CoordinationProposalVote> findByProposalAndUser(GroupProposal proposal, UserAccount user);

    /**
     * Batch load all votes for a proposal keyed by user id — avoids N+1 when iterating members.
     */
    @Query("SELECT v FROM CoordinationProposalVote v WHERE v.proposal = :proposal")
    List<CoordinationProposalVote> findAllByProposal(@Param("proposal") GroupProposal proposal);
}
