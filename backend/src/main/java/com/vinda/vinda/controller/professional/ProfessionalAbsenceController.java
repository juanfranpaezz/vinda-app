package com.vinda.vinda.controller.professional;

import com.vinda.vinda.model.dto.absence.AbsenceResponseDTO;
import com.vinda.vinda.model.dto.absence.CreateAbsenceRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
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
import org.springframework.web.bind.annotation.*;

import java.util.List;

import com.vinda.vinda.config.SecurityRoles;

/**
 * REST controller para ausencias del profesional (#23 rediseño).
 *
 * Endpoints:
 * POST   /api/professional/absences     → solicitar ausencia (estado REQUESTED)
 * GET    /api/professional/absences     → listar mis ausencias
 * GET    /api/professional/absences/{id} → detalle de una ausencia propia
 * DELETE /api/professional/absences/{id} → cancelar ausencia (REQUESTED o APPROVED)
 */
@Slf4j
@RestController
@RequestMapping("/api/professional/absences")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_PROFESSIONAL)
@Tag(name = "Professional Absences", description = "Gestión de ausencias del profesional")
@SecurityRequirement(name = "bearerAuth")
public class ProfessionalAbsenceController {

    private final ProfessionalAbsenceService absenceService;
    private final SecurityUtils securityUtils;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final ProfessionalCompanyAssignmentRepository assignmentRepository;

    @Operation(summary = "Solicitar una ausencia",
               description = "Crea la ausencia en estado SOLICITADA. El owner/supervisor debe aprobarla. Incluir companyId si el profesional pertenece a varias empresas.")
    @PostMapping
    public ResponseEntity<AbsenceResponseDTO> requestAbsence(
            @Valid @RequestBody CreateAbsenceRequestDTO dto) {

        ProfessionalProfile professional = getCurrentProfessional();
        Company company = resolveCompany(professional, dto.getCompanyId());

        AbsenceResponseDTO response = absenceService.requestAbsence(
                professional, company, dto, professional.getUserAccount());
        return ResponseEntity.ok(response);
    }

    @Operation(summary = "Listar mis ausencias",
               description = "Retorna todas las ausencias del profesional, ordenadas por fecha desc.")
    @GetMapping
    public ResponseEntity<List<AbsenceResponseDTO>> listAbsences() {
        ProfessionalProfile professional = getCurrentProfessional();
        return ResponseEntity.ok(absenceService.listAbsences(professional));
    }

    @Operation(summary = "Detalle de una ausencia propia")
    @GetMapping("/{id}")
    public ResponseEntity<AbsenceResponseDTO> getAbsence(@PathVariable Long id) {
        ProfessionalProfile professional = getCurrentProfessional();
        return ResponseEntity.ok(absenceService.getAbsenceForProfessional(id, professional));
    }

    @Operation(summary = "Cancelar una ausencia",
               description = "Solo ausencias en estado SOLICITADA o APROBADA. No revierte cancelaciones ya procesadas.")
    @DeleteMapping("/{id}")
    public ResponseEntity<AbsenceResponseDTO> cancelAbsence(@PathVariable Long id) {
        ProfessionalProfile professional = getCurrentProfessional();
        AbsenceResponseDTO response = absenceService.cancelAbsence(id, professional);
        return ResponseEntity.ok(response);
    }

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
