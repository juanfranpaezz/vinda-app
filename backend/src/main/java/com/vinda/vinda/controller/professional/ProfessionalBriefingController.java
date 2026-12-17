package com.vinda.vinda.controller.professional;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.professional.*;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.BriefingService;
import com.vinda.vinda.service.ClientNoteService;
import com.vinda.vinda.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/professional")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_PROFESSIONAL)
@Tag(name = "Professional Briefing & Notes", description = "Briefing diario y notas de clientes")
@SecurityRequirement(name = "bearerAuth")
public class ProfessionalBriefingController {

    private final BriefingService briefingService;
    private final ClientNoteService clientNoteService;
    private final SecurityUtils securityUtils;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final ProfessionalCompanyAssignmentRepository assignmentRepository;

    // ── Briefing ─────────────────────────────────────────

    @Operation(summary = "Briefing del día",
               description = "Retorna la agenda del día con contexto de cada cliente (visitas, última nota, etc.)")
    @GetMapping("/briefing")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del @RequestParam (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_PROFESSIONAL_FOR_COMPANY)
    public ResponseEntity<TodayBriefingDTO> getTodayBriefing(
            @RequestParam Long companyId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {

        ProfessionalProfile professional = getCurrentProfessional();
        validateCompanyAccess(professional, companyId);

        TodayBriefingDTO briefing;
        if (date != null) {
            briefing = briefingService.getBriefingForDate(professional, companyId, date);
        } else {
            briefing = briefingService.getTodayBriefing(professional, companyId);
        }
        return ResponseEntity.ok(briefing);
    }

    // ── Notas de clientes ────────────────────────────────

    @Operation(summary = "Crear nota sobre un cliente")
    @PostMapping("/notes")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del @RequestParam (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_PROFESSIONAL_FOR_COMPANY)
    public ResponseEntity<ClientNoteDTO> createNote(
            @RequestParam Long companyId,
            @Valid @RequestBody CreateClientNoteDTO dto) {

        ProfessionalProfile professional = getCurrentProfessional();
        validateCompanyAccess(professional, companyId);

        return ResponseEntity.ok(clientNoteService.createNote(professional, companyId, dto));
    }

    @Operation(summary = "Listar notas de un cliente")
    @GetMapping("/notes/client/{clientId}")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del @RequestParam (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_PROFESSIONAL_FOR_COMPANY)
    public ResponseEntity<List<ClientNoteDTO>> getNotes(
            @PathVariable Long clientId,
            @RequestParam Long companyId) {

        ProfessionalProfile professional = getCurrentProfessional();
        validateCompanyAccess(professional, companyId);
        return ResponseEntity.ok(clientNoteService.getNotesByClient(professional, clientId, companyId));
    }

    @Operation(summary = "Editar una nota")
    @PutMapping("/notes/{noteId}")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del @RequestParam (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_PROFESSIONAL_FOR_COMPANY)
    public ResponseEntity<ClientNoteDTO> updateNote(
            @PathVariable Long noteId,
            @RequestParam Long companyId,
            @Valid @RequestBody ClientLinkNoteUpdateDTO dto) {

        ProfessionalProfile professional = getCurrentProfessional();
        validateCompanyAccess(professional, companyId);
        return ResponseEntity.ok(clientNoteService.updateNote(professional, noteId, companyId, dto.getInternalNotes()));
    }

    @Operation(summary = "Eliminar una nota")
    @DeleteMapping("/notes/{noteId}")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del @RequestParam (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_PROFESSIONAL_FOR_COMPANY)
    public ResponseEntity<Void> deleteNote(
            @PathVariable Long noteId,
            @RequestParam Long companyId) {
        ProfessionalProfile professional = getCurrentProfessional();
        validateCompanyAccess(professional, companyId);
        clientNoteService.deleteNote(professional, noteId, companyId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Política de visibilidad de notas de la empresa")
    @GetMapping("/companies/{companyId}/note-policy")
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_PROFESSIONAL_FOR_COMPANY)
    public ResponseEntity<com.vinda.vinda.model.dto.company.CompanyNotePolicyDTO> getNotePolicy(
            @PathVariable Long companyId) {
        ProfessionalProfile professional = getCurrentProfessional();
        validateCompanyAccess(professional, companyId);
        return ResponseEntity.ok(clientNoteService.getNotePolicyForProfessional(companyId));
    }

    // ── Preferencias de notificación (F2-4) ─────────────

    /**
     * GET /api/professional/briefing/preferences
     * Devuelve si el profesional tiene activado el email del briefing matutino.
     */
    @Operation(summary = "Obtener preferencias de briefing")
    @GetMapping("/briefing/preferences")
    public ResponseEntity<java.util.Map<String, Boolean>> getBriefingPreferences() {
        ProfessionalProfile professional = getCurrentProfessional();
        return ResponseEntity.ok(java.util.Map.of(
                "dailyBriefingEmailEnabled",
                Boolean.TRUE.equals(professional.getDailyBriefingEmailEnabled())
        ));
    }

    /**
     * PUT /api/professional/briefing/preferences
     * Actualiza la preferencia de email del briefing matutino (opt-in, default false).
     */
    @Operation(summary = "Actualizar preferencias de briefing")
    @PutMapping("/briefing/preferences")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<java.util.Map<String, Boolean>> updateBriefingPreferences(
            @RequestBody java.util.Map<String, Boolean> body) {

        ProfessionalProfile professional = getCurrentProfessional();
        Boolean enabled = body.get("dailyBriefingEmailEnabled");
        if (enabled != null) {
            professional.setDailyBriefingEmailEnabled(enabled);
            professionalProfileRepository.save(professional);
            log.info("[Briefing] Preferencia email actualizada prof={}: enabled={}",
                    professional.getId(), enabled);
        }
        return ResponseEntity.ok(java.util.Map.of(
                "dailyBriefingEmailEnabled",
                Boolean.TRUE.equals(professional.getDailyBriefingEmailEnabled())
        ));
    }

    // ── Helpers ──────────────────────────────────────────

    private ProfessionalProfile getCurrentProfessional() {
        Long userId = securityUtils.getCurrentUserId();
        return professionalProfileRepository.findByUserAccountId(userId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException(
                        "El usuario no tiene un perfil profesional"));
    }

    private void validateCompanyAccess(ProfessionalProfile professional, Long companyId) {
        List<ProfessionalCompanyAssignment> assignments =
                assignmentRepository.findByProfessionalAndIsActiveTrue(professional);
        boolean hasAccess = assignments.stream()
                .anyMatch(a -> a.getCompany().getId().equals(companyId));
        if (!hasAccess) {
            throw new com.vinda.vinda.exception.UnauthorizedException(
                    "El profesional no tiene acceso a esta empresa");
        }
    }
}
