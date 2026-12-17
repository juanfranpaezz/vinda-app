package com.vinda.vinda.controller.client;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.coordination.*;
import com.vinda.vinda.model.enums.CoordinationSessionStatus;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.CoordinationService;
import com.vinda.vinda.service.UserAccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Coordinación "Buscar hueco" (Fase C). Base: /api/coordination
 */
@Slf4j
@RestController
@RequestMapping("/api/coordination")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class CoordinationController {

    private final CoordinationService coordinationService;
    private final UserAccountService userAccountService;

    @PostMapping("/sessions")
    public ResponseEntity<CoordSessionDTO> createSession(
            @Valid @RequestBody NewCoordinationSessionDTO body,
            Authentication auth) {
        UserAccount user = currentUser(auth);
        return ResponseEntity.status(HttpStatus.CREATED).body(coordinationService.createSession(user, body));
    }

    @GetMapping("/sessions")
    public ResponseEntity<List<CoordSessionDTO>> listSessions(
            @RequestParam(name = "status", required = false) CoordinationSessionStatus status,
            Authentication auth) {
        return ResponseEntity.ok(coordinationService.listSessions(currentUser(auth), status));
    }

    @GetMapping("/sessions/{id}")
    public ResponseEntity<CoordSessionDTO> getSession(
            @PathVariable Long id,
            @RequestParam(name = "includeMyGhosts", defaultValue = "false") boolean includeMyGhosts,
            Authentication auth) {
        return ResponseEntity.ok(coordinationService.getSession(currentUser(auth), id, includeMyGhosts));
    }

    @PostMapping("/sessions/{id}/join")
    public ResponseEntity<Void> join(@PathVariable Long id, Authentication auth) {
        coordinationService.joinSession(currentUser(auth), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/sessions/{id}/decline")
    public ResponseEntity<Void> decline(@PathVariable Long id, Authentication auth) {
        coordinationService.declineSession(currentUser(auth), id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/sessions/{id}")
    public ResponseEntity<Void> cancel(@PathVariable Long id, Authentication auth) {
        coordinationService.cancelSession(currentUser(auth), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/sessions/{id}/ghost-blocks")
    public ResponseEntity<CoordinationGhostBlockResponseDTO> addGhost(
            @PathVariable Long id,
            @Valid @RequestBody CoordinationGhostBlockReqDTO body,
            Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(coordinationService.addGhostBlock(currentUser(auth), id, body));
    }

    @GetMapping("/sessions/{id}/ghost-blocks")
    public ResponseEntity<List<CoordinationGhostBlockResponseDTO>> listGhosts(
            @PathVariable Long id,
            Authentication auth) {
        return ResponseEntity.ok(coordinationService.listMyGhostBlocks(currentUser(auth), id));
    }

    @DeleteMapping("/sessions/{id}/ghost-blocks/{blockId}")
    public ResponseEntity<Void> removeGhost(
            @PathVariable Long id,
            @PathVariable Long blockId,
            Authentication auth) {
        coordinationService.removeGhostBlock(currentUser(auth), id, blockId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/sessions/{id}/overlay")
    public ResponseEntity<OvResponseDTO> overlay(@PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok(coordinationService.computeOverlay(currentUser(auth), id));
    }

    @PostMapping("/sessions/{id}/proposals")
    public ResponseEntity<GroupProposalViewDTO> createProposal(
            @PathVariable Long id,
            @Valid @RequestBody CoordinationProposalRequestDTO body,
            Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(coordinationService.createProposal(currentUser(auth), id, body));
    }

    @GetMapping("/sessions/{id}/proposals")
    public ResponseEntity<List<GroupProposalViewDTO>> listProposals(
            @PathVariable Long id,
            Authentication auth) {
        return ResponseEntity.ok(coordinationService.listProposals(currentUser(auth), id));
    }

    @PostMapping("/proposals/{proposalId}/respond")
    public ResponseEntity<Void> respond(
            @PathVariable Long proposalId,
            @Valid @RequestBody CoordinationProposalRespondDTO body,
            Authentication auth) {
        coordinationService.respondToProposal(currentUser(auth), proposalId, body);
        return ResponseEntity.noContent().build();
    }

    private UserAccount currentUser(Authentication auth) {
        return userAccountService.findByEmail(auth.getName());
    }
}
