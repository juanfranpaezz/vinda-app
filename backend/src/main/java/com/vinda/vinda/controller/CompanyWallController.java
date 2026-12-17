package com.vinda.vinda.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.model.dto.company.CompanyFAQDTO;
import com.vinda.vinda.model.dto.company.PresetFAQDTO;
import com.vinda.vinda.model.dto.company.CompanySocialLinksDTO;
import com.vinda.vinda.model.dto.company.CompanyUpdateResponseDTO;
import com.vinda.vinda.model.dto.company.CreateCompanyUpdateRequestDTO;
import com.vinda.vinda.model.dto.company.UpdateCompanyProfileRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.CompanyFAQPresetService;
import com.vinda.vinda.service.CompanyWallService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import com.vinda.vinda.config.SecurityRoles;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Controller REST para el muro público de empresa (Sprint 2 - #10).
 *
 * Endpoints owner (requieren OWNER de la empresa):
 *   GET    /api/owner/companies/{companyId}/updates          → listar todas (borradores + publicadas)
 *   POST   /api/owner/companies/{companyId}/updates          → crear novedad en borrador
 *   PUT    /api/owner/companies/{companyId}/updates/{id}     → editar novedad
 *   POST   /api/owner/companies/{companyId}/updates/{id}/publish → publicar novedad
 *   DELETE /api/owner/companies/{companyId}/updates/{id}     → eliminar novedad
 *   PATCH  /api/owner/companies/{companyId}/profile          → actualizar perfil público
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/companies/{companyId}")
@RequiredArgsConstructor
// D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
@PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
public class CompanyWallController {

    private final CompanyWallService companyWallService;
    private final UserCompanyContextService userCompanyContextService;
    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;
    private final ObjectMapper objectMapper;
    private final CompanyFAQPresetService companyFAQPresetService;

    // ── Novedades ─────────────────────────────────────────────────────────────

    @GetMapping("/updates")
    public ResponseEntity<List<CompanyUpdateResponseDTO>> listUpdates(@PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        return ResponseEntity.ok(companyWallService.listAllUpdatesForOwner(company));
    }

    @PostMapping("/updates")
    public ResponseEntity<CompanyUpdateResponseDTO> createUpdate(
            @PathVariable Long companyId,
            @Valid @RequestBody CreateCompanyUpdateRequestDTO request) {
        UserAccount owner = currentUser();
        Company company = resolveAndValidate(companyId);
        CompanyUpdateResponseDTO dto = companyWallService.createUpdate(company, owner, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(dto);
    }

    @PutMapping("/updates/{updateId}")
    public ResponseEntity<CompanyUpdateResponseDTO> editUpdate(
            @PathVariable Long companyId,
            @PathVariable Long updateId,
            @Valid @RequestBody CreateCompanyUpdateRequestDTO request) {
        Company company = resolveAndValidate(companyId);
        return ResponseEntity.ok(companyWallService.editUpdate(company, updateId, request));
    }

    @PostMapping("/updates/{updateId}/publish")
    public ResponseEntity<CompanyUpdateResponseDTO> publishUpdate(
            @PathVariable Long companyId,
            @PathVariable Long updateId) {
        Company company = resolveAndValidate(companyId);
        return ResponseEntity.ok(companyWallService.publishUpdate(company, updateId));
    }

    @DeleteMapping("/updates/{updateId}")
    public ResponseEntity<Void> deleteUpdate(
            @PathVariable Long companyId,
            @PathVariable Long updateId) {
        Company company = resolveAndValidate(companyId);
        companyWallService.deleteUpdate(company, updateId);
        return ResponseEntity.noContent().build();
    }

    // ── Perfil público ────────────────────────────────────────────────────────

    @PatchMapping("/profile")
    public ResponseEntity<Void> updateProfile(
            @PathVariable Long companyId,
            @Valid @RequestBody UpdateCompanyProfileRequestDTO request) {
        Company company = resolveAndValidate(companyId);
        companyWallService.updateCompanyProfile(company, request);
        return ResponseEntity.noContent().build();
    }

    // ── FAQ ───────────────────────────────────────────────────────────────────

    /** Presets generados por VINDA según la configuración de la empresa. */
    @GetMapping("/faqs/presets")
    public ResponseEntity<List<PresetFAQDTO>> listPresetFAQs(@PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        return ResponseEntity.ok(companyFAQPresetService.listPresetsForOwner(company.getId()));
    }

    /** Ocultar / mostrar un preset en el muro público. Body: { "hidden": true|false } */
    @PutMapping("/faqs/presets/{presetKey}/visibility")
    public ResponseEntity<Void> setPresetVisibility(
            @PathVariable Long companyId,
            @PathVariable String presetKey,
            @RequestBody Map<String, Boolean> body) {
        Company company = resolveAndValidate(companyId);
        Boolean hidden = body != null ? body.get("hidden") : null;
        if (hidden == null) throw new IllegalArgumentException("hidden es obligatorio");
        companyFAQPresetService.togglePresetVisibility(company.getId(), presetKey, hidden);
        return ResponseEntity.noContent().build();
    }

    /** Lista todas las FAQs (activas e inactivas) para el owner. */
    @GetMapping("/faqs")
    public ResponseEntity<List<CompanyFAQDTO>> listFAQs(@PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        return ResponseEntity.ok(companyWallService.listFAQs(company));
    }

    /** Crea una nueva FAQ. */
    @PostMapping("/faqs")
    public ResponseEntity<CompanyFAQDTO> createFAQ(
            @PathVariable Long companyId,
            @Valid @RequestBody CompanyFAQDTO request) {
        Company company = resolveAndValidate(companyId);
        CompanyFAQDTO saved = companyWallService.createFAQ(company, request);
        log.info("[FAQ] Created FAQ {} for company {}", saved.getId(), companyId);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    /** Edita una FAQ existente. */
    @PutMapping("/faqs/{faqId}")
    public ResponseEntity<CompanyFAQDTO> updateFAQ(
            @PathVariable Long companyId,
            @PathVariable Long faqId,
            @Valid @RequestBody CompanyFAQDTO request) {
        Company company = resolveAndValidate(companyId);
        return ResponseEntity.ok(companyWallService.updateFAQ(company, faqId, request));
    }

    /** Elimina una FAQ. */
    @DeleteMapping("/faqs/{faqId}")
    public ResponseEntity<Void> deleteFAQ(
            @PathVariable Long companyId,
            @PathVariable Long faqId) {
        Company company = resolveAndValidate(companyId);
        companyWallService.deleteFAQ(company, faqId);
        log.info("[FAQ] Deleted FAQ {} from company {}", faqId, companyId);
        return ResponseEntity.noContent().build();
    }

    // ── Redes sociales ────────────────────────────────────────────────────────

    /** Obtiene los social links actuales. */
    @GetMapping("/social-links")
    public ResponseEntity<CompanySocialLinksDTO> getSocialLinks(@PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        return ResponseEntity.ok(parseSocialLinks(company.getSocialLinks()));
    }

    /** Actualiza (reemplaza) todos los social links. */
    @PutMapping("/social-links")
    public ResponseEntity<CompanySocialLinksDTO> updateSocialLinks(
            @PathVariable Long companyId,
            @Valid @RequestBody CompanySocialLinksDTO body) {
        Company company = resolveAndValidate(companyId);
        companyWallService.updateSocialLinks(company, body);
        log.info("[SocialLinks] Updated social links for company {}", companyId);
        return ResponseEntity.ok(body);
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private CompanySocialLinksDTO parseSocialLinks(String json) {
        if (json == null || json.isBlank()) return new CompanySocialLinksDTO();
        try {
            return objectMapper.readValue(json, CompanySocialLinksDTO.class);
        } catch (JsonProcessingException e) {
            return new CompanySocialLinksDTO();
        }
    }

    private UserAccount currentUser() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) throw new IllegalStateException("Usuario no autenticado");
        return userAccountService.findById(userId);
    }

    private Company resolveAndValidate(Long companyId) {
        UserAccount owner = currentUser();
        List<Company> owned = userCompanyContextService.getCompaniesByRole(
                owner, com.vinda.vinda.model.enums.UserRole.OWNER);
        return owned.stream()
                .filter(c -> c.getId().equals(companyId))
                .findFirst()
                .orElseThrow(() -> new org.springframework.security.access.AccessDeniedException(
                        "No tenés permiso para gestionar esta empresa"));
    }
}
