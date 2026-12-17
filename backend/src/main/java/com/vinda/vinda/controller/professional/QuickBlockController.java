package com.vinda.vinda.controller.professional;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.absence.QuickBlockRequestDTO;
import com.vinda.vinda.model.dto.absence.QuickBlockResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.QuickBlockService;
import com.vinda.vinda.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Endpoints para bloqueos rápidos de agenda del profesional.
 *
 * POST   /api/professional/schedule/blocks            → crear bloqueo rápido
 * GET    /api/professional/schedule/blocks            → listar bloqueos rápidos
 * DELETE /api/professional/schedule/blocks/{id}       → cancelar bloqueo rápido
 */
@Slf4j
@RestController
@RequestMapping("/api/professional/schedule/blocks")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_PROFESSIONAL)
@Tag(name = "Professional Quick Blocks", description = "Bloqueos rápidos de agenda del profesional")
@SecurityRequirement(name = "bearerAuth")
public class QuickBlockController {

    private final QuickBlockService quickBlockService;
    private final SecurityUtils securityUtils;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final ProfessionalCompanyAssignmentRepository assignmentRepository;

    @Operation(summary = "Crear un bloqueo rápido de agenda",
               description = "Bloquea un horario específico para que los clientes no puedan reservar. Se aprueba inmediatamente.")
    @PostMapping
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #dto.companyId del body (Decisión CEO H#7).
    @PreAuthorize("@accountRoleChecker.hasCompanyRoleFor(authentication, '" + SecurityRoles.PROFESSIONAL + "', #dto.companyId)")
    public ResponseEntity<QuickBlockResponseDTO> createBlock(
            @Valid @RequestBody QuickBlockRequestDTO dto) {

        ProfessionalProfile professional = getCurrentProfessional();
        Company company = resolveCompany(professional, dto.getCompanyId());

        QuickBlockResponseDTO response = quickBlockService.createBlock(professional, company, dto);
        return ResponseEntity.ok(response);
    }

    @Operation(summary = "Listar bloqueos rápidos del profesional")
    @GetMapping
    public ResponseEntity<List<QuickBlockResponseDTO>> listBlocks(
            @RequestParam(required = false) Long companyId) {

        ProfessionalProfile professional = getCurrentProfessional();
        Company company = resolveCompany(professional, companyId);

        return ResponseEntity.ok(quickBlockService.listBlocks(professional, company));
    }

    @Operation(summary = "Cancelar un bloqueo rápido")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> cancelBlock(
            @PathVariable Long id,
            @RequestParam(required = false) Long companyId) {

        ProfessionalProfile professional = getCurrentProfessional();
        Company company = resolveCompany(professional, companyId);

        quickBlockService.cancelBlock(id, professional, company);
        return ResponseEntity.noContent().build();
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private ProfessionalProfile getCurrentProfessional() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            throw new IllegalStateException("Usuario no autenticado");
        }
        return professionalProfileRepository.findByUserAccountId(userId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException(
                        "El usuario no tiene un perfil profesional"));
    }

    private Company resolveCompany(ProfessionalProfile professional, Long companyId) {
        List<ProfessionalCompanyAssignment> assignments =
                assignmentRepository.findByProfessionalAndIsActiveTrue(professional);
        if (assignments.isEmpty()) {
            throw new IllegalStateException("El profesional no está asignado a ninguna empresa");
        }
        if (companyId != null) {
            return assignments.stream()
                    .map(ProfessionalCompanyAssignment::getCompany)
                    .filter(c -> c.getId().equals(companyId))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "El profesional no pertenece a la empresa " + companyId));
        }
        return assignments.get(0).getCompany();
    }
}
