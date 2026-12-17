package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.coordination.*;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.CoordinationSessionStatus;

import java.util.List;

public interface CoordinationService {

    CoordSessionDTO createSession(UserAccount creator, NewCoordinationSessionDTO dto);

    List<CoordSessionDTO> listSessions(UserAccount user, CoordinationSessionStatus statusOrNull);

    CoordSessionDTO getSession(UserAccount user, Long sessionId, boolean includeMyGhosts);

    void joinSession(UserAccount user, Long sessionId);

    void declineSession(UserAccount user, Long sessionId);

    void cancelSession(UserAccount user, Long sessionId);

    CoordinationGhostBlockResponseDTO addGhostBlock(UserAccount user, Long sessionId, CoordinationGhostBlockReqDTO dto);

    List<CoordinationGhostBlockResponseDTO> listMyGhostBlocks(UserAccount user, Long sessionId);

    void removeGhostBlock(UserAccount user, Long sessionId, Long blockId);

    OvResponseDTO computeOverlay(UserAccount user, Long sessionId);

    GroupProposalViewDTO createProposal(UserAccount user, Long sessionId, CoordinationProposalRequestDTO dto);

    List<GroupProposalViewDTO> listProposals(UserAccount user, Long sessionId);

    void respondToProposal(UserAccount user, Long proposalId, CoordinationProposalRespondDTO dto);
}
