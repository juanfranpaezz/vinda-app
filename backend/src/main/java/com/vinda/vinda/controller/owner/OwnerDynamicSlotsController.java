package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.dynamicslots.DynamicSlotsConfigDTO;
import com.vinda.vinda.model.dto.dynamicslots.DynamicSlotsPreviewDTO;
import com.vinda.vinda.model.dto.dynamicslots.EnableDynamicSlotsRequestDTO;
import com.vinda.vinda.model.dto.dynamicslots.ProfessionalScheduleRulesDTO;
import com.vinda.vinda.model.dto.dynamicslots.ServiceScheduleRuleBatchRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.service.DynamicSlotsService;
import com.vinda.vinda.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;

@Slf4j
@RestController
@RequestMapping("/api/owner/dynamic-slots")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
@Tag(name = "Owner Dynamic Slots", description = "Configuración de slots dinámicos por profesional")
@SecurityRequirement(name = "bearerAuth")
public class OwnerDynamicSlotsController {

    private final DynamicSlotsService dynamicSlotsService;
    private final SecurityUtils securityUtils;

    @Operation(summary = "Obtener configuración de slots dinámicos para un profesional")
    @GetMapping("/{professionalId}")
    public ResponseEntity<DynamicSlotsConfigDTO> getConfig(
            Authentication authentication,
            @PathVariable Long professionalId) {
        Company company = securityUtils.getCurrentOwnerCompany();
        return ResponseEntity.ok(dynamicSlotsService.getConfig(professionalId, company.getId()));
    }

    @Operation(summary = "Preview: qué pasaría al activar slots dinámicos")
    @GetMapping("/{professionalId}/preview")
    public ResponseEntity<DynamicSlotsPreviewDTO> previewEnable(
            Authentication authentication,
            @PathVariable Long professionalId) {
        Company company = securityUtils.getCurrentOwnerCompany();
        return ResponseEntity.ok(dynamicSlotsService.previewEnable(professionalId, company.getId()));
    }

    @Operation(summary = "Activar slots dinámicos para un profesional")
    @PostMapping("/{professionalId}/enable")
    public ResponseEntity<DynamicSlotsConfigDTO> enable(
            Authentication authentication,
            @PathVariable Long professionalId,
            @Valid @RequestBody EnableDynamicSlotsRequestDTO request) {
        Company company = securityUtils.getCurrentOwnerCompany();

        if (!Boolean.TRUE.equals(request.getConfirmed())) {
            throw new IllegalArgumentException("Debe confirmar la activación (confirmed=true)");
        }

        return ResponseEntity.ok(dynamicSlotsService.enable(
                professionalId, company.getId(), request.getBufferMinutesBetweenAppointments()));
    }

    @Operation(summary = "Desactivar slots dinámicos para un profesional")
    @PostMapping("/{professionalId}/disable")
    public ResponseEntity<DynamicSlotsConfigDTO> disable(
            Authentication authentication,
            @PathVariable Long professionalId) {
        Company company = securityUtils.getCurrentOwnerCompany();
        return ResponseEntity.ok(dynamicSlotsService.disable(professionalId, company.getId()));
    }

    @Operation(summary = "Actualizar minutos de buffer entre turnos")
    @PatchMapping("/{professionalId}/buffer")
    public ResponseEntity<DynamicSlotsConfigDTO> updateBuffer(
            Authentication authentication,
            @PathVariable Long professionalId,
            @Valid @RequestBody EnableDynamicSlotsRequestDTO request) {
        Company company = securityUtils.getCurrentOwnerCompany();
        return ResponseEntity.ok(dynamicSlotsService.updateBuffer(
                professionalId, company.getId(), request.getBufferMinutesBetweenAppointments()));
    }

    // ── Granular schedule rules V1.0-Laura ───────────────────────────────────

    /**
     * GET /api/owner/dynamic-slots/{professionalId}/schedule-rules
     *
     * Devuelve todas las reglas de horario por servicio del profesional,
     * agrupadas por ProfessionalService. Usado por el modal de perfil.
     *
     * Tenant isolation: securityUtils.getCurrentOwnerCompany() garantiza que
     * el owner sólo accede a sus propios profesionales.
     */
    @Operation(summary = "Obtener reglas de horario por servicio de un profesional")
    @GetMapping("/{professionalId}/schedule-rules")
    public ResponseEntity<ProfessionalScheduleRulesDTO> getScheduleRules(
            Authentication authentication,
            @PathVariable Long professionalId) {
        Company company = securityUtils.getCurrentOwnerCompany();
        return ResponseEntity.ok(dynamicSlotsService.getScheduleRules(professionalId, company.getId()));
    }

    /**
     * PUT /api/owner/dynamic-slots/{professionalId}/schedule-rules
     *
     * Reemplaza todas las reglas de horario por servicio del profesional.
     * El batch es reemplazante (no incremental): activa las nuevas, desactiva las eliminadas.
     *
     * El body contiene todos los servicios del profesional con sus rules.
     * Servicios no incluidos en el batch mantienen sus rules sin cambios
     * (sólo los incluidos en request.services son procesados).
     *
     * Validación backend:
     * - Rangos no solapados → 400 con mensaje criollo
     * - startTime < endTime → 400
     * - ProfessionalService pertenece al profesional+empresa → 400/403
     */
    @Operation(summary = "Guardar reglas de horario por servicio (batch reemplazante)")
    @PutMapping("/{professionalId}/schedule-rules")
    public ResponseEntity<ProfessionalScheduleRulesDTO> saveScheduleRules(
            Authentication authentication,
            @PathVariable Long professionalId,
            @Valid @RequestBody ServiceScheduleRuleBatchRequestDTO request) {
        Company company = securityUtils.getCurrentOwnerCompany();
        return ResponseEntity.ok(dynamicSlotsService.saveScheduleRules(
                professionalId, company.getId(), request));
    }
}
