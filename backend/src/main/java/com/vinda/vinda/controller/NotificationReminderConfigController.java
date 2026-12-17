package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.NotificationReminderConfig;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.NotificationReminderConfigRepository;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Controller para configurar recordatorios automáticos de turno.
 *
 *   GET    /api/owner/companies/{companyId}/reminder-configs          → listar configs
 *   POST   /api/owner/companies/{companyId}/reminder-configs          → crear config
 *   PUT    /api/owner/companies/{companyId}/reminder-configs/{id}     → actualizar
 *   DELETE /api/owner/companies/{companyId}/reminder-configs/{id}     → eliminar
 *
 * Validaciones:
 *  - hoursBefore >= 1
 *  - No duplicados de hoursBefore por empresa
 *  - Máximo 10 configs por empresa
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/companies/{companyId}/reminder-configs")
@RequiredArgsConstructor
// D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
@PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
@Transactional(readOnly = true)
public class NotificationReminderConfigController {

    private static final int MAX_CONFIGS_PER_COMPANY = 10;

    private final NotificationReminderConfigRepository reminderConfigRepository;
    private final UserCompanyContextService            userCompanyContextService;
    private final UserAccountService                   userAccountService;
    private final SecurityUtils                        securityUtils;

    @GetMapping
    public ResponseEntity<List<ReminderConfigResponse>> listConfigs(@PathVariable Long companyId) {
        resolveAndValidate(companyId);
        List<ReminderConfigResponse> dtos = reminderConfigRepository
                .findByCompanyIdOrderByHoursBeforeAsc(companyId)
                .stream().map(ReminderConfigResponse::from).toList();
        return ResponseEntity.ok(dtos);
    }

    @PostMapping
    @Transactional(readOnly = false)
    public ResponseEntity<ReminderConfigResponse> createConfig(
            @PathVariable Long companyId,
            @Valid @RequestBody ReminderConfigRequest body) {

        Company company = resolveAndValidate(companyId);
        validate(body, companyId, null);

        NotificationReminderConfig config = reminderConfigRepository.save(
                NotificationReminderConfig.builder()
                        .company(company)
                        .hoursBefore(body.hoursBefore())
                        .isEnabled(body.isEnabled() != null ? body.isEnabled() : true)
                        .notifyClient(body.notifyClient() != null ? body.notifyClient() : true)
                        .notifyProfessional(body.notifyProfessional() != null ? body.notifyProfessional() : false)
                        .build());

        log.info("[ReminderConfig] Config creada: empresa={} horas={}", companyId, body.hoursBefore());
        return ResponseEntity.status(HttpStatus.CREATED).body(ReminderConfigResponse.from(config));
    }

    @PutMapping("/{configId}")
    @Transactional(readOnly = false)
    public ResponseEntity<ReminderConfigResponse> updateConfig(
            @PathVariable Long companyId,
            @PathVariable Long configId,
            @Valid @RequestBody ReminderConfigRequest body) {

        resolveAndValidate(companyId);

        NotificationReminderConfig config = reminderConfigRepository.findById(configId)
                .orElseThrow(() -> new InvalidEntityException("ReminderConfig", "Config no encontrada: " + configId));

        if (!config.getCompany().getId().equals(companyId)) {
            throw new InvalidEntityException("ReminderConfig", "Esta config no pertenece a la empresa indicada");
        }

        if (body.hoursBefore() != null && !body.hoursBefore().equals(config.getHoursBefore())) {
            validate(body, companyId, configId);
            config.setHoursBefore(body.hoursBefore());
        }
        if (body.isEnabled() != null)          config.setIsEnabled(body.isEnabled());
        if (body.notifyClient() != null)       config.setNotifyClient(body.notifyClient());
        if (body.notifyProfessional() != null) config.setNotifyProfessional(body.notifyProfessional());

        config = reminderConfigRepository.save(config);
        log.info("[ReminderConfig] Config actualizada: id={}", configId);
        return ResponseEntity.ok(ReminderConfigResponse.from(config));
    }

    @DeleteMapping("/{configId}")
    @Transactional(readOnly = false)
    public ResponseEntity<Void> deleteConfig(
            @PathVariable Long companyId,
            @PathVariable Long configId) {

        resolveAndValidate(companyId);

        NotificationReminderConfig config = reminderConfigRepository.findById(configId)
                .orElseThrow(() -> new InvalidEntityException("ReminderConfig", "Config no encontrada: " + configId));

        if (!config.getCompany().getId().equals(companyId)) {
            throw new InvalidEntityException("ReminderConfig", "Esta config no pertenece a la empresa indicada");
        }

        reminderConfigRepository.delete(config);
        log.info("[ReminderConfig] Config eliminada: id={}", configId);
        return ResponseEntity.noContent().build();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private UserAccount currentUser() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) throw new IllegalStateException("Usuario no autenticado");
        return userAccountService.findById(userId);
    }

    private Company resolveAndValidate(Long companyId) {
        UserAccount owner = currentUser();
        Company company = userCompanyContextService.getOwnerCompany(owner)
                .orElseThrow(() -> new IllegalStateException("El usuario no es owner de ninguna empresa"));
        if (!company.getId().equals(companyId)) {
            throw new IllegalStateException("No tenés permiso para gestionar esta empresa");
        }
        return company;
    }

    private void validate(ReminderConfigRequest body, Long companyId, Long excludeConfigId) {
        if (body.hoursBefore() == null || body.hoursBefore() < 1) {
            throw new InvalidEntityException("ReminderConfig",
                    "hoursBefore debe ser mayor o igual a 1");
        }
        if (body.hoursBefore() > 8760) { // máx 1 año
            throw new InvalidEntityException("ReminderConfig",
                    "hoursBefore no puede superar 8760 (1 año)");
        }

        // Max 10 configs por empresa
        int current = reminderConfigRepository.countByCompanyId(companyId);
        int limit   = (excludeConfigId != null) ? MAX_CONFIGS_PER_COMPANY : MAX_CONFIGS_PER_COMPANY;
        if (excludeConfigId == null && current >= limit) {
            throw new InvalidEntityException("ReminderConfig",
                    "Se permite un máximo de " + MAX_CONFIGS_PER_COMPANY + " recordatorios por empresa");
        }

        // No duplicados (al actualizar, excluir el config actual)
        boolean duplicate = (excludeConfigId != null)
                ? reminderConfigRepository.existsByCompanyIdAndHoursBeforeAndIdNot(companyId, body.hoursBefore(), excludeConfigId)
                : reminderConfigRepository.existsByCompanyIdAndHoursBefore(companyId, body.hoursBefore());
        if (duplicate) {
            throw new InvalidEntityException("ReminderConfig",
                    "Ya existe un recordatorio configurado para " + body.hoursBefore() + " horas antes");
        }
    }

    /** Request body para crear/actualizar configs. */
    public record ReminderConfigRequest(
            Integer hoursBefore,
            Boolean isEnabled,
            Boolean notifyClient,
            Boolean notifyProfessional
    ) {}

    /** DTO de respuesta que NUNCA expone la entidad Company ni datos internos. */
    public record ReminderConfigResponse(
            Long id,
            Long companyId,
            Integer hoursBefore,
            Boolean isEnabled,
            Boolean notifyClient,
            Boolean notifyProfessional,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
        static ReminderConfigResponse from(NotificationReminderConfig e) {
            return new ReminderConfigResponse(
                    e.getId(),
                    e.getCompany().getId(),
                    e.getHoursBefore(),
                    e.getIsEnabled(),
                    e.getNotifyClient(),
                    e.getNotifyProfessional(),
                    e.getCreatedAt(),
                    e.getUpdatedAt()
            );
        }
    }
}
