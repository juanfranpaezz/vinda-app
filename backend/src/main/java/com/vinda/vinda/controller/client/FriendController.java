package com.vinda.vinda.controller.client;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.coordination.FriendCalSlotDTO;
import com.vinda.vinda.model.dto.friend.*;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.FriendCalendarService;
import com.vinda.vinda.service.FriendshipService;
import com.vinda.vinda.service.UserAccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * API de amigos (Fase B). Usuario autenticado (cualquier rol con cuenta).
 * Base: /api/friends
 */
@Slf4j
@RestController
@RequestMapping("/api/friends")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class FriendController {

    private final FriendshipService friendshipService;
    private final UserAccountService userAccountService;
    private final FriendCalendarService friendCalendarService;

    @GetMapping
    public ResponseEntity<List<FriendResponseDTO>> listFriends(Authentication auth) {
        return ResponseEntity.ok(friendshipService.listFriends(currentUser(auth)));
    }

    @GetMapping("/requests/incoming")
    public ResponseEntity<List<FriendRequestResponseDTO>> incoming(Authentication auth) {
        return ResponseEntity.ok(friendshipService.listIncomingRequests(currentUser(auth)));
    }

    @GetMapping("/requests/outgoing")
    public ResponseEntity<List<FriendRequestResponseDTO>> outgoing(Authentication auth) {
        return ResponseEntity.ok(friendshipService.listOutgoingRequests(currentUser(auth)));
    }

    @GetMapping("/requests/count")
    public ResponseEntity<Long> countIncoming(Authentication auth) {
        return ResponseEntity.ok(friendshipService.countIncomingRequests(currentUser(auth)));
    }

    @PostMapping("/request")
    public ResponseEntity<Void> sendRequest(@Valid @RequestBody FriendRequestDTO body, Authentication auth) {
        friendshipService.sendFriendRequest(currentUser(auth), body);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @PostMapping("/requests/{friendshipId}/accept")
    public ResponseEntity<Void> accept(
            @PathVariable Long friendshipId,
            @RequestBody(required = false) AcceptFriendRequestDTO body,
            Authentication auth) {
        friendshipService.acceptFriendRequest(currentUser(auth), friendshipId, body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/requests/{friendshipId}/reject")
    public ResponseEntity<Void> reject(@PathVariable Long friendshipId, Authentication auth) {
        friendshipService.rejectFriendRequest(currentUser(auth), friendshipId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{friendshipId}")
    public ResponseEntity<Void> remove(@PathVariable Long friendshipId, Authentication auth) {
        friendshipService.removeFriendship(currentUser(auth), friendshipId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{friendshipId}/block")
    public ResponseEntity<Void> block(@PathVariable Long friendshipId, Authentication auth) {
        friendshipService.blockUser(currentUser(auth), friendshipId);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{friendshipId}/privacy")
    public ResponseEntity<Void> privacy(
            @PathVariable Long friendshipId,
            @Valid @RequestBody UpdateFriendPrivacyDTO body,
            Authentication auth) {
        friendshipService.updateMyPrivacy(currentUser(auth), friendshipId, body);
        return ResponseEntity.noContent().build();
    }

    /**
     * Calendario del amigo (ocupación) según su nivel de privacidad hacia el viewer (Fase C).
     */
    @GetMapping("/{friendshipId}/calendar")
    public ResponseEntity<List<FriendCalSlotDTO>> friendCalendar(
            @PathVariable Long friendshipId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            Authentication auth) {
        return ResponseEntity.ok(
                friendCalendarService.getFriendCalendar(currentUser(auth), friendshipId, startDate, endDate));
    }

    @GetMapping("/search")
    public ResponseEntity<List<FriendSearchResultDTO>> search(
            @RequestParam(name = "q", required = false) String q,
            Authentication auth) {
        return ResponseEntity.ok(friendshipService.searchUsers(currentUser(auth), q));
    }

    @PostMapping("/invite-link")
    public ResponseEntity<FriendInviteLinkDTO> inviteLink(Authentication auth) {
        return ResponseEntity.ok(friendshipService.generateInviteLink(currentUser(auth)));
    }

    @GetMapping("/invite/{token}")
    @PreAuthorize("permitAll()")
    public ResponseEntity<FriendInviteResolveDTO> resolveInvite(@PathVariable String token) {
        return ResponseEntity.ok(friendshipService.resolveInviteToken(token));
    }

    @PostMapping("/invite/{token}/accept")
    public ResponseEntity<Void> acceptInvite(@PathVariable String token, Authentication auth) {
        friendshipService.acceptInviteToken(currentUser(auth), token);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    private UserAccount currentUser(Authentication auth) {
        return userAccountService.findByEmail(auth.getName());
    }
}
