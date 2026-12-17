package com.vinda.vinda.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.company.settings.BookingConfigRequest;
import com.vinda.vinda.model.dto.company.settings.BookingConfigResponse;
import com.vinda.vinda.model.dto.company.settings.ClosureStatusResponse;
import com.vinda.vinda.model.dto.company.settings.ClosureUpdateRequest;
import com.vinda.vinda.model.dto.company.settings.ConfigurationResponse;
import com.vinda.vinda.model.dto.company.settings.ConfigurationUpdateRequest;
import com.vinda.vinda.model.dto.company.settings.CoordinatorCandidateDTO;
import com.vinda.vinda.model.dto.company.settings.CoordinatorSendCodeRequest;
import com.vinda.vinda.model.dto.company.settings.CoordinatorSendCodeResponse;
import com.vinda.vinda.model.dto.company.settings.CoordinatorVerifyCodeRequest;
import com.vinda.vinda.model.dto.company.settings.CoordinatorVerifyCodeResponse;
import com.vinda.vinda.model.dto.company.settings.ManualConfirmConfigRequest;
import com.vinda.vinda.model.dto.company.settings.ManualConfirmConfigResponse;
import com.vinda.vinda.model.dto.company.settings.DefaultBranchRequest;
import com.vinda.vinda.model.dto.company.settings.DefaultBranchResponse;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.BranchType;
import com.vinda.vinda.model.enums.ClientsPerAppointment;
import com.vinda.vinda.model.enums.OwnerType;
import com.vinda.vinda.model.enums.ProfessionalsPerAppointment;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import com.vinda.vinda.service.CoordinatorWhatsappVerifyService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.LLMInputSanitizer;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Controller para la configuración de reservas de la empresa.
 *
 *   GET  /api/owner/companies/{companyId}/settings/booking  → leer config
 *   PUT  /api/owner/companies/{companyId}/settings/booking  → actualizar config
 *
 * Consolida en un solo endpoint todos los campos de Company relacionados
 * con las reglas de reserva que el owner puede configurar.
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/companies/{companyId}/settings")
@RequiredArgsConstructor
// D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
// Defense-in-depth contra tenant-confusion: aunque el filtro multi-tenant JPA esté bien,
// este check valida que el caller realmente sea OWNER de ESA empresa específica del path.
@PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
@Transactional(readOnly = true)
public class CompanySettingsController {

    private final CompanyRepository    companyRepository;
    private final BranchRepository     branchRepository;
    private final UserCompanyContextService userCompanyContextService;
    private final UserAccountService   userAccountService;
    private final SecurityUtils        securityUtils;
    private final ObjectMapper         objectMapper;
    // Q-Coordinator-Verify 2026-05-29: lista de candidatos + servicio de OTP por WA.
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
    private final CoordinatorWhatsappVerifyService coordinatorWhatsappVerifyService;

    // ── GET ──────────────────────────────────────────────────────────────────

    @GetMapping("/booking")
    public ResponseEntity<BookingConfigResponse> getBookingConfig(@PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        return ResponseEntity.ok(toResponse(company));
    }

    // ── PUT ──────────────────────────────────────────────────────────────────

    @PutMapping("/booking")
    @Transactional(readOnly = false)
    public ResponseEntity<BookingConfigResponse> updateBookingConfig(
            @PathVariable Long companyId,
            @Valid @RequestBody BookingConfigRequest body) {

        Company company = resolveAndValidate(companyId);

        if (body.minHoursBeforeBooking() != null) {
            int min = body.minHoursBeforeBooking();
            if (min < 0) min = 0;
            company.setMinHoursBeforeBooking(min);
        }

        // null = "sin límite" (se guarda como null en la BDD)
        company.setMaxDaysBeforeBooking(body.maxDaysBeforeBooking());

        if (body.allowEmergencyBooking() != null)
            company.setAllowEmergencyBooking(body.allowEmergencyBooking());

        if (body.emergencySurcharge() != null) {
            BigDecimal surcharge = body.emergencySurcharge();
            if (surcharge.compareTo(BigDecimal.ZERO) < 0) surcharge = BigDecimal.ZERO;
            company.setEmergencySurcharge(surcharge);
        }

        if (body.emergencyAutoApprove() != null)
            company.setEmergencyAutoApprove(body.emergencyAutoApprove());

        if (body.allowDuplicateBooking() != null)
            company.setAllowDuplicateBooking(body.allowDuplicateBooking());

        Company saved = companyRepository.save(company);
        log.info("[CompanySettings] booking-config updated for company {}", companyId);
        return ResponseEntity.ok(toResponse(saved));
    }

    // ── Sucursal predeterminada para mensajes (#25) ───────────────────────────

    /**
     * GET  → devuelve el defaultBranchId actual (null si no está configurado).
     * PUT  → establece la sucursal predeterminada para mensajes desde el muro.
     *        branchId=null desvincula cualquier preset existente.
     */
    @GetMapping("/default-branch")
    public ResponseEntity<DefaultBranchResponse> getDefaultBranch(@PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        Branch db = company.getDefaultBranch();
        return ResponseEntity.ok(new DefaultBranchResponse(
                db != null ? db.getId() : null,
                db != null ? db.getName() : null));
    }

    @PutMapping("/default-branch")
    @Transactional(readOnly = false)
    public ResponseEntity<DefaultBranchResponse> updateDefaultBranch(
            @PathVariable Long companyId,
            @Valid @RequestBody DefaultBranchRequest body) {

        Company company = resolveAndValidate(companyId);

        if (body.branchId() == null) {
            company.setDefaultBranch(null);
        } else {
            Branch branch = branchRepository.findById(body.branchId())
                    .orElseThrow(() -> new IllegalArgumentException("Sucursal no encontrada"));
            if (!branch.getCompany().getId().equals(companyId))
                throw new IllegalStateException("La sucursal no pertenece a esta empresa");
            company.setDefaultBranch(branch);
        }

        Company saved = companyRepository.save(company);
        Branch db = saved.getDefaultBranch();
        log.info("[CompanySettings] default-branch updated for company {}: branchId={}",
                companyId, body.branchId());
        return ResponseEntity.ok(new DefaultBranchResponse(
                db != null ? db.getId() : null,
                db != null ? db.getName() : null));
    }

    // ── Cierre temporal (#26) ─────────────────────────────────────────────────

    @GetMapping("/closure")
    public ResponseEntity<ClosureStatusResponse> getClosureStatus(@PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        return ResponseEntity.ok(toClosureResponse(company));
    }

    /**
     * GET/PUT visibilidad en búsqueda pública (empresas "solo horarios de trabajo" tienen false).
     * Al activar (true), la empresa vuelve a aparecer en la búsqueda y los profesionales pueden recibir reservas.
     */
    @GetMapping("/visibility")
    public ResponseEntity<Map<String, Boolean>> getVisibility(@PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        return ResponseEntity.ok(Map.of("visibleInPublicSearch", Boolean.TRUE.equals(company.getVisibleInPublicSearch())));
    }

    @PutMapping("/visibility")
    @Transactional(readOnly = false)
    public ResponseEntity<Map<String, Boolean>> updateVisibility(
            @PathVariable Long companyId,
            @RequestBody Map<String, Boolean> body) {
        Company company = resolveAndValidate(companyId);
        Boolean value = body.get("visibleInPublicSearch");
        if (value != null) {
            company.setVisibleInPublicSearch(value);
            companyRepository.save(company);
            log.info("[CompanySettings] visibility updated for company {}: visibleInPublicSearch={}", companyId, value);
        }
        return ResponseEntity.ok(Map.of("visibleInPublicSearch", Boolean.TRUE.equals(company.getVisibleInPublicSearch())));
    }

    @GetMapping("/professional-stats")
    public ResponseEntity<Map<String, Boolean>> getProfessionalStatsEnabled(@PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        return ResponseEntity.ok(Map.of("enabled", Boolean.TRUE.equals(company.getAllowProfessionalStats())));
    }

    @PutMapping("/professional-stats")
    @Transactional(readOnly = false)
    public ResponseEntity<Map<String, Boolean>> updateProfessionalStatsEnabled(
            @PathVariable Long companyId,
            @RequestBody Map<String, Boolean> body) {
        Company company = resolveAndValidate(companyId);
        Boolean value = body.get("enabled");
        if (value != null) {
            company.setAllowProfessionalStats(value);
            companyRepository.save(company);
            log.info("[CompanySettings] professional stats updated for company {}: enabled={}", companyId, value);
        }
        return ResponseEntity.ok(Map.of("enabled", Boolean.TRUE.equals(company.getAllowProfessionalStats())));
    }

    @PutMapping("/closure")
    @Transactional(readOnly = false)
    public ResponseEntity<ClosureStatusResponse> updateClosureStatus(
            @PathVariable Long companyId,
            @Valid @RequestBody ClosureUpdateRequest body) {

        Company company = resolveAndValidate(companyId);

        if (body.isTemporarilyClosed() != null)
            company.setIsTemporarilyClosed(body.isTemporarilyClosed());

        if (body.closureMessage() != null) {
            // Defense-in-depth: sanitize closureMessage before persist — it reaches the LLM system
            // prompt verbatim via buildSystemPrompt() closureSection. PENTEST-3 / CWE-1338.
            String msg = body.closureMessage().isBlank() ? null : body.closureMessage().trim();
            company.setClosureMessage(msg != null ? LLMInputSanitizer.sanitizeForPrompt(msg) : null);
        }

        // null = sin fecha de reapertura (el owner reabre manualmente)
        company.setReopensAt(body.reopensAt());

        Company saved = companyRepository.save(company);
        log.info("[CompanySettings] closure-status updated for company {}: closed={}",
                companyId, saved.getIsTemporarilyClosed());
        return ResponseEntity.ok(toClosureResponse(saved));
    }

    // ── Configuración general (preset del wizard) (#17) ──────────────────────

    /**
     * GET /api/owner/companies/{companyId}/settings/configuration
     * Devuelve los campos del cuestionario inicial + minProfessionalsRequired.
     */
    @GetMapping("/configuration")
    public ResponseEntity<ConfigurationResponse> getConfiguration(@PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        return ResponseEntity.ok(toConfigurationResponse(company));
    }

    /**
     * PUT /api/owner/companies/{companyId}/settings/configuration
     * Actualiza los campos del preset que el owner puede modificar post-setup.
     * Al cambiar professionalsPerAppointment, también actualiza minProfessionalsRequired.
     */
    @PutMapping("/configuration")
    @Transactional(readOnly = false)
    public ResponseEntity<ConfigurationResponse> updateConfiguration(
            @PathVariable Long companyId,
            @Valid @RequestBody ConfigurationUpdateRequest body) {

        Company company = resolveAndValidate(companyId);

        Map<String, Object> preset = parsePreset(company.getConfigurationPreset());

        if (body.ownerType() != null)
            preset.put("ownerType", body.ownerType().name());
        if (body.hasEmployees() != null)
            preset.put("hasEmployees", body.hasEmployees());
        if (body.branchType() != null)
            preset.put("branchType", body.branchType().name());
        if (body.hasMultipleRooms() != null)
            preset.put("hasMultipleRooms", body.hasMultipleRooms());
        if (body.clientsPerAppointment() != null)
            preset.put("clientsPerAppointment", body.clientsPerAppointment().name());
        if (body.professionalsPerAppointment() != null) {
            preset.put("professionalsPerAppointment", body.professionalsPerAppointment().name());
            company.setMinProfessionalsRequired(deriveMinProfessionals(body.professionalsPerAppointment()));
        }

        try {
            company.setConfigurationPreset(objectMapper.writeValueAsString(preset));
        } catch (JsonProcessingException e) {
            // R-ERR-01: Strip Jackson exception detail — e.getMessage() may expose internal class names
            // and serializer stack traces that are never safe to return to the client.
            log.error("[CompanySettings] JSON serialization failed for company {}: {}", companyId, e.getMessage());
            throw new IllegalStateException("Error al serializar configuración");
        }

        Company saved = companyRepository.save(company);
        log.info("[CompanySettings] configuration updated for company {}: minProf={}",
                companyId, saved.getMinProfessionalsRequired());
        return ResponseEntity.ok(toConfigurationResponse(saved));
    }

    // ── Briefing matutino (F2-4) ──────────────────────────────────────────────

    /**
     * GET  /api/owner/companies/{companyId}/settings/briefing
     * Devuelve la hora configurada para el briefing matutino de la empresa.
     */
    @GetMapping("/briefing")
    public ResponseEntity<Map<String, Integer>> getBriefingTime(@PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        return ResponseEntity.ok(Map.of(
                "briefingHour",   company.getBriefingHour()   != null ? company.getBriefingHour()   : 7,
                "briefingMinute", company.getBriefingMinute() != null ? company.getBriefingMinute() : 30
        ));
    }

    /**
     * PUT  /api/owner/companies/{companyId}/settings/briefing
     * Actualiza la hora de envío del briefing matutino.
     * briefingHour: 5–11. briefingMinute: 0 o 30.
     */
    @PutMapping("/briefing")
    @Transactional(readOnly = false)
    public ResponseEntity<Map<String, Integer>> updateBriefingTime(
            @PathVariable Long companyId,
            @RequestBody Map<String, Integer> body) {

        Company company = resolveAndValidate(companyId);

        Integer hour = body.get("briefingHour");
        if (hour != null) {
            if (hour < 5 || hour > 11) throw new IllegalArgumentException("La hora del briefing debe estar entre 5 y 11");
            company.setBriefingHour(hour);
        }

        Integer minute = body.get("briefingMinute");
        if (minute != null) {
            if (minute != 0 && minute != 30) throw new IllegalArgumentException("Los minutos deben ser 0 o 30");
            company.setBriefingMinute(minute);
        }

        Company saved = companyRepository.save(company);
        log.info("[CompanySettings] briefing-time updated for company {}: {}:{}", companyId,
                saved.getBriefingHour(), saved.getBriefingMinute());
        return ResponseEntity.ok(Map.of(
                "briefingHour",   saved.getBriefingHour(),
                "briefingMinute", saved.getBriefingMinute()
        ));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * Resuelve la empresa y valida que el usuario autenticado sea su owner.
     * Soporta multi-empresa: busca directamente por companyId y verifica ownership.
     */
    private Company resolveAndValidate(Long companyId) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) throw new IllegalStateException("Usuario no autenticado");
        UserAccount owner = userAccountService.findById(userId);
        Company company = companyRepository.findByIdWithOwnerAndDefaultBranch(companyId)
                .orElseThrow(() -> new IllegalStateException("Empresa no encontrada"));
        if (company.getOwner() == null)
            throw new IllegalStateException("Empresa sin owner asignado");
        if (!company.getOwner().getId().equals(owner.getId()))
            throw new AccessDeniedException("No tenés permiso para gestionar esta empresa");
        return company;
    }

    private BookingConfigResponse toResponse(Company c) {
        return new BookingConfigResponse(
                c.getMinHoursBeforeBooking() != null ? c.getMinHoursBeforeBooking() : 24,
                c.getMaxDaysBeforeBooking(),
                Boolean.TRUE.equals(c.getAllowEmergencyBooking()),
                c.getEmergencySurcharge() != null ? c.getEmergencySurcharge() : BigDecimal.ZERO,
                Boolean.TRUE.equals(c.getEmergencyAutoApprove()),
                Boolean.TRUE.equals(c.getAllowDuplicateBooking())
        );
    }

    private ClosureStatusResponse toClosureResponse(Company c) {
        return new ClosureStatusResponse(
                Boolean.TRUE.equals(c.getIsTemporarilyClosed()),
                c.getClosureMessage(),
                c.getReopensAt()
        );
    }

    private ConfigurationResponse toConfigurationResponse(Company c) {
        Map<String, Object> preset = parsePreset(c.getConfigurationPreset());
        return new ConfigurationResponse(
                parseEnum(preset.get("ownerType"), OwnerType.class),
                parseBoolean(preset.get("ownerIsProfessional")),
                parseBoolean(preset.get("hasEmployees")),
                parseEnum(preset.get("branchType"), BranchType.class),
                parseBoolean(preset.get("hasMultipleRooms")),
                parseEnum(preset.get("professionalsPerAppointment"), ProfessionalsPerAppointment.class),
                parseEnum(preset.get("clientsPerAppointment"), ClientsPerAppointment.class),
                c.getMinProfessionalsRequired() != null ? c.getMinProfessionalsRequired() : 1
        );
    }

    // â”€â”€ Remaining payment deadline settings (LF-2 2026-04-28) â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

    /**
     * GET /api/owner/companies/{companyId}/settings/payment-deadline
     * Returns the remaining payment charge configuration for the company.
     * preChargeHoursBeforeAppointment: hours before appointment to generate the link.
     * cancellationPolicyOnUnpaid: policy to apply when client does not pay in time.
     * depositPercentDefault: global default deposit % for new services (gap LF-2 — CEO 2026-05-08).
     */
    @GetMapping("/payment-deadline")
    public ResponseEntity<Map<String, Object>> getPaymentDeadlineSettings(@PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        Map<String, Object> result = new java.util.HashMap<>();
        result.put("preChargeHoursBeforeAppointment", company.getPreChargeHoursBeforeAppointment());
        result.put("cancellationPolicyOnUnpaid",
                company.getCancellationPolicyOnUnpaid() != null
                        ? company.getCancellationPolicyOnUnpaid().name()
                        : null);
        // Gap LF-2 (CEO directive 2026-05-08): global default deposit % — suggestion only,
        // Service.depositPercent always takes precedence at booking calculation time.
        result.put("depositPercentDefault", company.getDepositPercentDefault());
        return ResponseEntity.ok(result);
    }

    /**
     * PUT /api/owner/companies/{companyId}/settings/payment-deadline
     * Configures the remaining payment charge settings for the company.
     * Both fields are optional: null disables the LF-2 feature for this company.
     * preChargeHoursBeforeAppointment: must be > 0 if set (e.g., 24, 48).
     * cancellationPolicyOnUnpaid: one of AUTO_CANCEL | ALERT_OWNER | STRIKE_SYSTEM | CUSTOM.
     */
    @PutMapping("/payment-deadline")
    @org.springframework.transaction.annotation.Transactional(readOnly = false)
    public ResponseEntity<Map<String, Object>> updatePaymentDeadlineSettings(
            @PathVariable Long companyId,
            @RequestBody Map<String, Object> body) {

        Company company = resolveAndValidate(companyId);

        // preChargeHoursBeforeAppointment: null = disable feature
        // R-46 (CEO directive 2026-05-08): minimum 48 hours — enough time for the client to
        // receive the link, open it, and complete the payment before the appointment.
        if (body.containsKey("preChargeHoursBeforeAppointment")) {
            Object val = body.get("preChargeHoursBeforeAppointment");
            if (val == null) {
                company.setPreChargeHoursBeforeAppointment(null);
            } else {
                int hours = Integer.parseInt(val.toString());
                if (hours < 48) {
                    return ResponseEntity.badRequest().body(
                            Map.of("error", "El cobro restante debe configurarse al menos 48 horas antes del turno"));
                }
                company.setPreChargeHoursBeforeAppointment(hours);
            }
        }

        // cancellationPolicyOnUnpaid: null = use default AUTO_CANCEL
        if (body.containsKey("cancellationPolicyOnUnpaid")) {
            Object val = body.get("cancellationPolicyOnUnpaid");
            if (val == null) {
                company.setCancellationPolicyOnUnpaid(null);
            } else {
                try {
                    company.setCancellationPolicyOnUnpaid(
                            com.vinda.vinda.model.enums.CancellationPolicyOnUnpaid.valueOf(val.toString()));
                } catch (IllegalArgumentException e) {
                    return ResponseEntity.badRequest().body(
                            Map.of("error", "Valor invalido para cancellationPolicyOnUnpaid: " + val));
                }
            }
        }

        // Gap LF-2 (CEO directive 2026-05-08): accept depositPercentDefault as optional field.
        // NULL = company has no global default (owner configures % per service individually).
        // Range 0.00 – 100.00; suggestion only — Service.depositPercent overrides at booking time.
        if (body.containsKey("depositPercentDefault")) {
            Object val = body.get("depositPercentDefault");
            if (val == null) {
                company.setDepositPercentDefault(null);
            } else {
                BigDecimal pct;
                try {
                    pct = new BigDecimal(val.toString());
                } catch (NumberFormatException e) {
                    return ResponseEntity.badRequest().body(
                            Map.of("error", "El porcentaje de seña por defecto debe ser un número"));
                }
                if (pct.compareTo(BigDecimal.ZERO) < 0 || pct.compareTo(new BigDecimal("100.00")) > 0) {
                    return ResponseEntity.badRequest().body(
                            Map.of("error", "El porcentaje de seña por defecto debe estar entre 0 y 100"));
                }
                company.setDepositPercentDefault(pct);
            }
        }

        Company saved = companyRepository.save(company);
        log.info("[CompanySettings] paymentDeadline updated for company {}: preChargeHours={}, policy={}, depositPercentDefault={}",
                companyId, saved.getPreChargeHoursBeforeAppointment(), saved.getCancellationPolicyOnUnpaid(),
                saved.getDepositPercentDefault());

        Map<String, Object> result = new java.util.HashMap<>();
        result.put("preChargeHoursBeforeAppointment", saved.getPreChargeHoursBeforeAppointment());
        result.put("cancellationPolicyOnUnpaid",
                saved.getCancellationPolicyOnUnpaid() != null
                        ? saved.getCancellationPolicyOnUnpaid().name()
                        : null);
        // Gap LF-2 (CEO directive 2026-05-08): return updated default deposit %
        result.put("depositPercentDefault", saved.getDepositPercentDefault());
        return ResponseEntity.ok(result);
    }
    // ── PUT /marketplace-split ───────────────────────────────────────────────
    // LF-7 Q4=A (2026-05-16): UI toggle empresa para activar/desactivar el split MP+PayPal por profesional.
    // Hoy el flag sólo se podía setear por SQL directo. Modelo Laura requiere que el owner pueda
    // prender el split desde Configuración → Cobros sin pedir intervención técnica.

    /**
     * GET /api/owner/companies/{companyId}/settings/marketplace-split
     * Retorna el estado actual del toggle marketplaceSplitEnabled.
     * Null = "usar flag global" (legacy/default). TRUE = split forzado on. FALSE = split forzado off.
     */
    @GetMapping("/marketplace-split")
    public ResponseEntity<Map<String, Object>> getMarketplaceSplit(@PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        Map<String, Object> result = new HashMap<>();
        result.put("marketplaceSplitEnabled", company.getMarketplaceSplitEnabled());
        return ResponseEntity.ok(result);
    }

    /**
     * PUT /api/owner/companies/{companyId}/settings/marketplace-split
     * Body: { "marketplaceSplitEnabled": true | false | null }
     * Persiste el override por empresa. Modelo Laura: el owner activa para que la seña vaya a su
     * cuenta MP y el resto a la cuenta MP del profesional asignado (modelo invertido LF-7).
     */
    @PutMapping("/marketplace-split")
    @org.springframework.transaction.annotation.Transactional(readOnly = false)
    public ResponseEntity<Map<String, Object>> updateMarketplaceSplit(
            @PathVariable Long companyId,
            @RequestBody Map<String, Object> body) {

        Company company = resolveAndValidate(companyId);

        // Tres estados válidos: TRUE, FALSE, null (= usar flag global).
        // Cualquier otro valor entrante → 400 explícito para que el frontend muestre error claro.
        if (!body.containsKey("marketplaceSplitEnabled")) {
            return ResponseEntity.badRequest().body(
                    Map.of("error", "Campo marketplaceSplitEnabled requerido"));
        }
        Object raw = body.get("marketplaceSplitEnabled");
        Boolean parsed;
        if (raw == null) {
            parsed = null;
        } else if (raw instanceof Boolean b) {
            parsed = b;
        } else {
            String s = raw.toString().trim().toLowerCase();
            if (s.equals("true")) parsed = Boolean.TRUE;
            else if (s.equals("false")) parsed = Boolean.FALSE;
            else return ResponseEntity.badRequest().body(
                    Map.of("error", "Valor inválido para marketplaceSplitEnabled: " + raw));
        }

        company.setMarketplaceSplitEnabled(parsed);
        Company saved = companyRepository.save(company);

        log.info("[CompanySettings LF-7] marketplaceSplitEnabled updated for company {}: {}",
                companyId, parsed);

        Map<String, Object> result = new HashMap<>();
        result.put("marketplaceSplitEnabled", saved.getMarketplaceSplitEnabled());
        return ResponseEntity.ok(result);
    }

    private int deriveMinProfessionals(ProfessionalsPerAppointment ppa) {
        return switch (ppa) {
            case NONE, ANY, ZERO_OR_ONE -> 0;
            case ONE, ONE_OR_MORE -> 1;
            case MULTIPLE -> 2;
        };
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parsePreset(String json) {
        if (json == null || json.isBlank()) return new HashMap<>();
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
        } catch (JsonProcessingException e) {
            return new HashMap<>();
        }
    }

    private <E extends Enum<E>> E parseEnum(Object val, Class<E> type) {
        if (val == null) return null;
        try { return Enum.valueOf(type, val.toString()); }
        catch (IllegalArgumentException e) { return null; }
    }

    private Boolean parseBoolean(Object val) {
        if (val == null) return null;
        if (val instanceof Boolean b) return b;
        return Boolean.parseBoolean(val.toString());
    }

    // ── Confirmación manual de reservas (V1.0 Laura flow — 2026-05-21) ─────────

    /**
     * GET /api/owner/companies/{companyId}/settings/manual-confirm
     * Devuelve la configuración del flujo de confirmación manual de la empresa.
     * Accesible solo por OWNER (heredado de la clase).
     * SECURITY R1: coordinatorWhatsapp NO está incluido en ManualConfirmConfigResponse.
     */
    @GetMapping("/manual-confirm")
    public ResponseEntity<ManualConfirmConfigResponse> getManualConfirmConfig(
            @PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        return ResponseEntity.ok(toManualConfirmResponse(company));
    }

    /**
     * PUT /api/owner/companies/{companyId}/settings/manual-confirm
     * Actualiza la configuración del flujo de confirmación manual.
     * Campos null en el request se ignoran (PATCH semántico sobre PUT).
     * coordinatorWhatsapp es validado por @PrePersist en Company (E.164).
     */
    @PutMapping("/manual-confirm")
    @Transactional(readOnly = false)
    public ResponseEntity<ManualConfirmConfigResponse> updateManualConfirmConfig(
            @PathVariable Long companyId,
            @Valid @RequestBody ManualConfirmConfigRequest body) {

        Company company = resolveAndValidate(companyId);
        applyManualConfirmConfig(company, body);
        Company saved = companyRepository.save(company);
        log.info("[CompanySettings] manual-confirm config updated for company {}: manualRequired={}",
                companyId, saved.isManualConfirmationRequired());
        return ResponseEntity.ok(toManualConfirmResponse(saved));
    }

    /**
     * Aplica los campos no-null del request a la entidad Company.
     * Patron PATCH-sobre-PUT: solo actualiza campos enviados, ignora null.
     * pendingManualExpiryHours: validado min=1, max=720 (máximo 30 días).
     */
    private void applyManualConfirmConfig(Company company, ManualConfirmConfigRequest req) {
        if (req.manualConfirmationRequired() != null) {
            // Q-Coordinator-Verify 2026-05-29: gate de activación del toggle.
            // Solo se puede activar manualConfirmationRequired=true si:
            //   - El WhatsApp del coordinador ya fue verificado vía OTP, O
            //   - El owner está DESACTIVANDO (true → false siempre permitido).
            // Sin este gate: cualquiera puede activar el modo manual sin verify y los
            // turnos quedarían PENDING contra un WhatsApp falso del coordinador.
            boolean activating = Boolean.TRUE.equals(req.manualConfirmationRequired())
                    && !company.isManualConfirmationRequired();
            if (activating && !Boolean.TRUE.equals(company.getCoordinatorWhatsappVerified())) {
                throw new IllegalArgumentException(
                        "Verificá primero el WhatsApp del coordinador/a antes de activar la confirmación manual.");
            }
            company.setManualConfirmationRequired(req.manualConfirmationRequired());
        }
        // CEO 2026-05-29: requiresClientAccount eliminado del request DTO. El campo
        // Company.requiresClientAccount queda como legacy defensive (Builder.Default true)
        // y NUNCA se setea desde este endpoint. Si V1.1 reabre guest mode, reintroducir aquí.
        if (req.postBookingMessage() != null)
            // trim() para evitar espacios en blanco al inicio/fin que confunden al owner en el preview
            company.setPostBookingMessage(req.postBookingMessage().isBlank() ? null : req.postBookingMessage().trim());
        if (req.bookingWelcomeMessage() != null)
            company.setBookingWelcomeMessage(req.bookingWelcomeMessage().isBlank() ? null : req.bookingWelcomeMessage().trim());
        if (req.coordinatorName() != null)
            company.setCoordinatorName(req.coordinatorName().isBlank() ? null : req.coordinatorName().trim());
        if (req.coordinatorWhatsapp() != null) {
            // Blank = remover el número; E.164 validation occurs in Company @PrePersist
            String newWa = req.coordinatorWhatsapp().isBlank() ? null : req.coordinatorWhatsapp().trim();
            String currentWa = company.getCoordinatorWhatsapp();
            // Q-Coordinator-Verify 2026-05-29: si el número cambió, invalidar verified.
            // Sin esto: owner puede verificar el número A, después cambiarlo por el B sin verify,
            // y el sistema seguiría confiando en verified=true (mandando los WA al número B fake).
            if (!java.util.Objects.equals(newWa, currentWa)) {
                company.setCoordinatorWhatsappVerified(false);
                company.setCoordinatorUserId(null);
            }
            company.setCoordinatorWhatsapp(newWa);
        }
        // CM2 (CEO 2026-05-23 voto B): semantics tri-state para pendingManualExpiryHours
        // distinguida via campo SEPARADO disablePendingManualExpiry.
        //   disablePendingManualExpiry=TRUE                  → persistir null (sin expiración).
        //   disablePendingManualExpiry=FALSE + value=N       → persistir N clampeado [1,720].
        //   disablePendingManualExpiry=null + value=N        → persistir N clampeado.
        //   disablePendingManualExpiry=null + value=null     → no tocar (PATCH semantics preservado).
        // Trade-off: el contract crece 1 campo pero preserva MC3 + da opt-out explícito al frontend.
        // Ordering: el disable se evalúa PRIMERO; si gana, ignoramos el valor numérico (incluso si
        // viene en el mismo body).
        if (Boolean.TRUE.equals(req.disablePendingManualExpiry())) {
            company.setPendingManualExpiryHours(null);
        } else if (req.pendingManualExpiryHours() != null) {
            int hours = req.pendingManualExpiryHours();
            if (hours < 1) hours = 1;
            if (hours > 720) hours = 720;  // max 30 días — evita schedulers que nunca corren
            company.setPendingManualExpiryHours(hours);
        }
    }

    /**
     * Mapea Company → ManualConfirmConfigResponse.
     * SECURITY R1: coordinatorWhatsapp (el NÚMERO) NUNCA incluido (ver javadoc del record).
     * FIX-UX3 (F3 LAURA-HIGH-01 2026-05-22): SÍ se incluye flag derivado hasCoordinatorWhatsapp
     * (boolean de presencia, sin el valor) para que el frontend muestre badge "✓ WhatsApp
     * configurado". Cálculo: !null && !blank. No persiste como campo; se deriva on-the-fly
     * para evitar drift con coordinatorWhatsapp.
     */
    private ManualConfirmConfigResponse toManualConfirmResponse(Company company) {
        String wa = company.getCoordinatorWhatsapp();
        boolean hasWa = wa != null && !wa.isBlank();
        // Q-Coordinator-Verify 2026-05-29: TRUE.equals para tolerar null legacy en DB.
        boolean verified = Boolean.TRUE.equals(company.getCoordinatorWhatsappVerified());
        return new ManualConfirmConfigResponse(
                company.isManualConfirmationRequired(),
                // CEO 2026-05-29: requiresClientAccount eliminado del response DTO.
                // Company.isRequiresClientAccount() sigue existiendo pero no se expone aquí.
                company.getPostBookingMessage(),
                company.getBookingWelcomeMessage(),
                company.getCoordinatorName(),
                company.getPendingManualExpiryHours(),
                hasWa,
                verified,
                company.getCoordinatorUserId()
        );
    }

    // ── Q-Coordinator-Verify 2026-05-29: selector + OTP por WhatsApp ────────────

    /**
     * GET /api/owner/companies/{companyId}/settings/coordinator-candidates
     *
     * Lista OWNER + SUPERVISOR activos de la empresa para el dropdown del selector
     * de coordinador. PROFESSIONAL excluido (el coordinador no debería ser quien
     * atiende los turnos que el propio confirma).
     *
     * Solo accesible por OWNER (heredado de la clase). Multi-tenant: la query filtra
     * por company implícitamente vía resolveAndValidate.
     */
    @GetMapping("/coordinator-candidates")
    public ResponseEntity<List<CoordinatorCandidateDTO>> getCoordinatorCandidates(
            @PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);
        List<CoordinatorCandidateDTO> candidates = userRoleAssignmentRepository
                .findCoordinatorCandidatesByCompany(company)
                .stream()
                .map(ura -> new CoordinatorCandidateDTO(
                        ura.getUserAccount().getId(),
                        ura.getUserAccount().getFullName(),
                        ura.getUserAccount().getEmail(),
                        ura.getUserAccount().getPhone(),
                        ura.getRole().name()
                ))
                .toList();
        return ResponseEntity.ok(candidates);
    }

    /**
     * POST /api/owner/companies/{companyId}/settings/coordinator-whatsapp/send-code
     *
     * Genera OTP 6 dígitos + lo manda al WhatsApp del coordinador via Meta Cloud API.
     * Body: { userId: Long, phoneOverride?: String }
     */
    @PostMapping("/coordinator-whatsapp/send-code")
    @Transactional(readOnly = false)
    public ResponseEntity<CoordinatorSendCodeResponse> sendCoordinatorVerifyCode(
            @PathVariable Long companyId,
            @Valid @RequestBody CoordinatorSendCodeRequest body) {
        Company company = resolveAndValidate(companyId);
        CoordinatorSendCodeResponse response = coordinatorWhatsappVerifyService.sendCode(
                company, body.userId(), body.phoneOverride());
        log.info("[CompanySettings] coordinator OTP requested for company={}, status={}",
                companyId, response.status());
        return ResponseEntity.ok(response);
    }

    /**
     * POST /api/owner/companies/{companyId}/settings/coordinator-whatsapp/verify-code
     *
     * Verifica el código 6 dígitos. Si OK persiste Company.coordinatorUserId + coordinatorWhatsapp
     * + coordinatorWhatsappVerified=true y devuelve verified=true. Si NO OK tira 400 con mensaje.
     * Body: { code: "123456" }
     */
    @PostMapping("/coordinator-whatsapp/verify-code")
    @Transactional(readOnly = false)
    public ResponseEntity<CoordinatorVerifyCodeResponse> verifyCoordinatorCode(
            @PathVariable Long companyId,
            @Valid @RequestBody CoordinatorVerifyCodeRequest body) {
        Company company = resolveAndValidate(companyId);
        CoordinatorVerifyCodeResponse response = coordinatorWhatsappVerifyService.verifyCode(
                company, body.code());
        log.info("[CompanySettings] coordinator WA verified for company={}, userId={}",
                companyId, response.coordinatorUserId());
        return ResponseEntity.ok(response);
    }
}
