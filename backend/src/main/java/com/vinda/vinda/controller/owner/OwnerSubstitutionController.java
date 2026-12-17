package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.mapper.SubstitutionMapper;
import com.vinda.vinda.model.dto.substitution.CreateSubstitutionRequestDTO;
import com.vinda.vinda.model.dto.substitution.SubstitutionResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalSubstitution;
import com.vinda.vinda.service.ProfessionalSubstitutionService;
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
@RequestMapping("/api/owner/substitutions")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class OwnerSubstitutionController {

    private final ProfessionalSubstitutionService substitutionService;
    private final SubstitutionMapper substitutionMapper;
    private final SecurityUtils securityUtils;

    @GetMapping
    public ResponseEntity<List<SubstitutionResponseDTO>> getSubstitutions(Authentication auth) {
        Company company = resolveCompany(auth);
        List<ProfessionalSubstitution> subs = substitutionService.getActiveSubstitutions(company.getId());
        return ResponseEntity.ok(subs.stream().map(substitutionMapper::toDTO).toList());
    }

    @PostMapping
    public ResponseEntity<SubstitutionResponseDTO> createSubstitution(
            @Valid @RequestBody CreateSubstitutionRequestDTO request, Authentication auth) {
        Company company = resolveCompany(auth);
        ProfessionalSubstitution created = substitutionService.createSubstitution(
                company,
                request.getOriginalProfessionalId(),
                request.getSubstituteProfessionalId(),
                request.getStartDate(),
                request.getEndDate(),
                request.getReason());
        return ResponseEntity.status(HttpStatus.CREATED).body(substitutionMapper.toDTO(created));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<SubstitutionResponseDTO> cancelSubstitution(
            @PathVariable Long id, Authentication auth) {
        resolveCompany(auth);
        ProfessionalSubstitution cancelled = substitutionService.cancelSubstitution(id);
        return ResponseEntity.ok(substitutionMapper.toDTO(cancelled));
    }

    private Company resolveCompany(Authentication auth) {
        return securityUtils.getCurrentOwnerCompany();
    }
}
