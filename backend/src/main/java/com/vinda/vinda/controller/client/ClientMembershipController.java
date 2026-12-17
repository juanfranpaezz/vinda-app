package com.vinda.vinda.controller.client;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.membership.ClientMembershipResponseDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.MembershipService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/client/memberships")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_CLIENT)
public class ClientMembershipController {

    private final MembershipService membershipService;
    private final SecurityUtils securityUtils;
    private final UserAccountService userAccountService;

    /** Ver todas mis membresías (en todas las empresas). */
    @GetMapping
    public ResponseEntity<List<ClientMembershipResponseDTO>> getMyMemberships() {
        UserAccount user = currentUser();
        return ResponseEntity.ok(membershipService.getMyMemberships(user.getId()));
    }

    /** Ver una membresía específica (incluye QR para mostrar). */
    @GetMapping("/{membershipId}")
    public ResponseEntity<ClientMembershipResponseDTO> getMyMembership(@PathVariable Long membershipId) {
        UserAccount user = currentUser();
        return ResponseEntity.ok(membershipService.getMyMembership(membershipId, user.getId()));
    }

    /** Obtener el QR code de una membresía específica. */
    @GetMapping("/{membershipId}/qr")
    public ResponseEntity<ClientMembershipResponseDTO> getMembershipQr(@PathVariable Long membershipId) {
        UserAccount user = currentUser();
        return ResponseEntity.ok(membershipService.getMyMembership(membershipId, user.getId()));
    }

    private UserAccount currentUser() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) throw new IllegalStateException("Usuario no autenticado");
        return userAccountService.findById(userId);
    }
}
