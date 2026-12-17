package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.membership.ClientMembershipRequestDTO;
import com.vinda.vinda.model.dto.membership.ClientMembershipResponseDTO;
import com.vinda.vinda.model.dto.membership.MembershipPlanRequestDTO;
import com.vinda.vinda.model.dto.membership.MembershipPlanResponseDTO;
import com.vinda.vinda.model.dto.membership.MembershipVerifyResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.service.MembershipService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/owner/memberships")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class OwnerMembershipController {

    private final MembershipService membershipService;
    private final SecurityUtils securityUtils;

    // ==================== PLANES ====================

    @GetMapping("/plans")
    public ResponseEntity<List<MembershipPlanResponseDTO>> getPlans(Authentication auth) {
        Company company = resolveCompany(auth);
        return ResponseEntity.ok(membershipService.getPlansByCompany(company.getId()));
    }

    @PostMapping("/plans")
    public ResponseEntity<MembershipPlanResponseDTO> createPlan(
            @Valid @RequestBody MembershipPlanRequestDTO request,
            Authentication auth) {
        Company company = resolveCompany(auth);
        MembershipPlanResponseDTO result = membershipService.createPlan(company, request);
        log.info("Membership plan created by owner for company {}", company.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @PutMapping("/plans/{planId}")
    public ResponseEntity<MembershipPlanResponseDTO> updatePlan(
            @PathVariable Long planId,
            @Valid @RequestBody MembershipPlanRequestDTO request,
            Authentication auth) {
        Company company = resolveCompany(auth);
        return ResponseEntity.ok(membershipService.updatePlan(planId, company.getId(), request));
    }

    @DeleteMapping("/plans/{planId}")
    public ResponseEntity<Void> deletePlan(
            @PathVariable Long planId,
            Authentication auth) {
        Company company = resolveCompany(auth);
        membershipService.deletePlan(planId, company.getId());
        return ResponseEntity.noContent().build();
    }

    // ==================== MEMBRESÍAS ====================

    @GetMapping
    public ResponseEntity<List<ClientMembershipResponseDTO>> getMemberships(Authentication auth) {
        Company company = resolveCompany(auth);
        return ResponseEntity.ok(membershipService.getMembershipsByCompany(company.getId()));
    }

    @PostMapping
    public ResponseEntity<ClientMembershipResponseDTO> activateMembership(
            @Valid @RequestBody ClientMembershipRequestDTO request,
            Authentication auth) {
        Company company = resolveCompany(auth);
        ClientMembershipResponseDTO result = membershipService.activateMembership(company, request);
        log.info("Membership activated by owner for company {}", company.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @PostMapping("/{membershipId}/suspend")
    public ResponseEntity<ClientMembershipResponseDTO> suspendMembership(
            @PathVariable Long membershipId,
            Authentication auth) {
        Company company = resolveCompany(auth);
        return ResponseEntity.ok(membershipService.suspendMembership(membershipId, company.getId()));
    }

    @PostMapping("/{membershipId}/reactivate")
    public ResponseEntity<ClientMembershipResponseDTO> reactivateMembership(
            @PathVariable Long membershipId,
            Authentication auth) {
        Company company = resolveCompany(auth);
        return ResponseEntity.ok(membershipService.reactivateMembership(membershipId, company.getId()));
    }

    // ==================== VERIFICACIÓN QR ====================

    /**
     * Verifica el QR de una membresía.
     * El owner escanea el QR del cliente y recibe la info de validez.
     */
    @GetMapping("/verify-qr/{qrCode}")
    public ResponseEntity<MembershipVerifyResponseDTO> verifyQr(
            @PathVariable String qrCode,
            Authentication auth) {
        Company company = resolveCompany(auth);
        return ResponseEntity.ok(membershipService.verifyQr(qrCode, company.getId()));
    }

    // ==================== PRIVATE ====================

    private Company resolveCompany(Authentication auth) {
        return securityUtils.getCurrentOwnerCompany();
    }
}
