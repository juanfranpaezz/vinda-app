package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.absence.AbsenceResponseDTO;
import com.vinda.vinda.model.dto.absence.CreateAbsenceRequestDTO;
import com.vinda.vinda.model.dto.absence.RejectAbsenceRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.ProfessionalAbsenceService;
import com.vinda.vinda.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * REST controller para que el owner/supervisor gestione ausencias de profesionales (#23).
 *
 * Endpoints:
 * GET    /api/owner/absences           → listar ausencias de la empresa
 * GET    /api/owner/absences/pending   → solicitudes pendientes
 * GET    /api/owner/absences/{id}      → detalle de una ausencia
 * POST   /api/owner/absences           → registrar ausencia directa para un profesional
 * PATCH  /api/owner/absences/{id}/approve → aprobar solicitud
 * PATCH  /api/owner/absences/{id}/reject  → rechazar solicitud
 * PATCH  /api/owner/absences/{id}/cancel  → cancelar ausencia activa
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/absences")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
@Tag(name = "Owner Absences", description = "Gestión de ausencias por owner/supervisor")
@SecurityRequirement(name = "bearerAuth")
public class OwnerAbsenceController {

    private final ProfessionalAbsenceService absenceService;
    private final SecurityUtils securityUtils;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final ProfessionalCompanyAssignmentRepository assignmentRepository;

    private Company resolveCompany() {
        return securityUtils.getCurrentOwnerCompany();
    }

    @Operation(summary = "Listar ausencias de la empresa")
    @GetMapping
    public ResponseEntity<List<AbsenceResponseDTO>> listAbsences(Authentication authentication) {
        UserAccount user = securityUtils.getCurrentUserAccount();
        Company company = resolveCompany();
        return ResponseEntity.ok(absenceService.listCompanyAbsences(company));
    }

    @Operation(summary = "Listar solicitudes pendientes de aprobación")
    @GetMapping("/pending")
    public ResponseEntity<List<AbsenceResponseDTO>> listPending(Authentication authentication) {
        UserAccount user = securityUtils.getCurrentUserAccount();
        Company company = resolveCompany();
        return ResponseEntity.ok(absenceService.listPendingRequests(company));
    }

    @Operation(summary = "Obtener detalle de una ausencia")
    @GetMapping("/{id}")
    public ResponseEntity<AbsenceResponseDTO> getAbsence(
            @PathVariable Long id,
            Authentication authentication) {
        UserAccount user = securityUtils.getCurrentUserAccount();
        Company company = resolveCompany();
        return ResponseEntity.ok(absenceService.getAbsenceForOwner(id, company));
    }

    @Operation(summary = "Registrar ausencia directamente para un profesional")
    @PostMapping
    public ResponseEntity<AbsenceResponseDTO> registerAbsence(
            @Valid @RequestBody CreateAbsenceRequestDTO dto,
            Authentication authentication) {
        UserAccount user = securityUtils.getCurrentUserAccount();
        Company company = resolveCompany();

        if (dto.getProfessionalId() == null) {
            throw new IllegalArgumentException("professionalId es obligatorio");
        }

        ProfessionalProfile professional = professionalProfileRepository.findById(dto.getProfessionalId())
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException(
                        "ProfessionalProfile", dto.getProfessionalId()));

        if (!assignmentRepository.existsByProfessionalAndCompanyAndIsActiveTrue(professional, company)) {
            throw new com.vinda.vinda.exception.UnauthorizedException(
                    "El profesional no pertenece a esta empresa");
        }

        AbsenceResponseDTO result = absenceService.registerDirectAbsence(
                professional, company, dto, user);
        return ResponseEntity.ok(result);
    }

    @Operation(summary = "Preview de impacto: cuántos turnos afectaría aprobar esta ausencia")
    @GetMapping("/{id}/impact-preview")
    public ResponseEntity<Map<String, Object>> impactPreview(
            @PathVariable Long id,
            Authentication authentication) {
        UserAccount user = securityUtils.getCurrentUserAccount();
        Company company = resolveCompany();
        Map<String, Object> preview = absenceService.getApprovalImpactPreview(id, company);
        return ResponseEntity.ok(preview);
    }

    @Operation(summary = "Aprobar solicitud de ausencia")
    @PatchMapping("/{id}/approve")
    public ResponseEntity<AbsenceResponseDTO> approve(
            @PathVariable Long id,
            Authentication authentication) {
        UserAccount user = securityUtils.getCurrentUserAccount();
        Company company = resolveCompany();
        return ResponseEntity.ok(absenceService.approveAbsence(id, company, user));
    }

    @Operation(summary = "Rechazar solicitud de ausencia")
    @PatchMapping("/{id}/reject")
    public ResponseEntity<AbsenceResponseDTO> reject(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) RejectAbsenceRequestDTO body,
            Authentication authentication) {
        UserAccount user = securityUtils.getCurrentUserAccount();
        Company company = resolveCompany();
        String reason = body != null && body.getRejectionReason() != null
                ? body.getRejectionReason()
                : "";
        return ResponseEntity.ok(absenceService.rejectAbsence(id, company, reason, user));
    }

    @Operation(summary = "Cancelar una ausencia activa")
    @PatchMapping("/{id}/cancel")
    public ResponseEntity<AbsenceResponseDTO> cancel(
            @PathVariable Long id,
            Authentication authentication) {
        UserAccount user = securityUtils.getCurrentUserAccount();
        Company company = resolveCompany();
        return ResponseEntity.ok(absenceService.cancelAbsenceAsOwner(id, company, user));
    }
}
