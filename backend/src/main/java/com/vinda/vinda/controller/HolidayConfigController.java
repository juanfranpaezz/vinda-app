package com.vinda.vinda.controller;

import com.vinda.vinda.model.dto.holiday.CustomBlockedDateDTO;
import com.vinda.vinda.model.dto.holiday.CustomBlockedDateRequest;
import com.vinda.vinda.model.dto.holiday.ExclusionRequest;
import com.vinda.vinda.model.dto.holiday.HolidayConfigResponseDTO;
import com.vinda.vinda.model.dto.holiday.HolidayConfigUpdateRequest;
import com.vinda.vinda.model.dto.holiday.HolidayDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CompanyCustomBlockedDate;
import com.vinda.vinda.model.entity.CompanyExcludedHoliday;
import com.vinda.vinda.model.entity.CompanyHolidayConfig;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.CompanyCustomBlockedDateRepository;
import com.vinda.vinda.repository.CompanyExcludedHolidayRepository;
import com.vinda.vinda.repository.CompanyHolidayConfigRepository;
import com.vinda.vinda.service.HolidayService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Controller para configuración de feriados por empresa.
 *
 *   GET    /api/owner/companies/{companyId}/holiday-config
 *          → devuelve config + feriados del año + exclusiones actuales
 *
 *   PUT    /api/owner/companies/{companyId}/holiday-config
 *          → actualiza considerHolidays y countryCode
 *
 *   POST   /api/owner/companies/{companyId}/holiday-config/exclusions
 *          → excluye un feriado (la empresa trabaja ese día)
 *
 *   DELETE /api/owner/companies/{companyId}/holiday-config/exclusions/{date}
 *          → vuelve a bloquear ese feriado
 *
 *   GET    /api/holidays?country=AR&year=2026
 *          → lista pública de feriados (para UI de selección)
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class HolidayConfigController {

    private final CompanyHolidayConfigRepository   holidayConfigRepository;
    private final CompanyExcludedHolidayRepository  excludedHolidayRepository;
    private final CompanyCustomBlockedDateRepository customBlockedDateRepository;
    private final HolidayService               holidayService;
    private final UserCompanyContextService    userCompanyContextService;
    private final UserAccountService           userAccountService;
    private final SecurityUtils                securityUtils;

    // ── GET config completa ──────────────────────────────────────────────────

    @GetMapping("/api/owner/companies/{companyId}/holiday-config")
    public ResponseEntity<HolidayConfigResponseDTO> getConfig(@PathVariable Long companyId) {
        Company company = resolveAndValidate(companyId);

        CompanyHolidayConfig config = holidayConfigRepository.findByCompanyId(companyId)
                .orElseGet(() -> createDefault(company));

        int year = LocalDate.now().getYear();
        List<HolidayDTO> holidays = holidayService.getHolidaysWithNamesForYear(config.getCountryCode(), year);

        Set<String> excluded = excludedHolidayRepository.findByCompanyId(companyId)
                .stream()
                .map(e -> e.getHolidayDate().toString())
                .collect(Collectors.toSet());

        List<CustomBlockedDateDTO> customBlocked = customBlockedDateRepository.findByCompanyId(companyId)
                .stream()
                .map(d -> new CustomBlockedDateDTO(
                        d.getId(), d.getBlockedDate().toString(),
                        d.getReason(), d.getRepeatYearly()))
                .collect(Collectors.toList());

        return ResponseEntity.ok(new HolidayConfigResponseDTO(
                config.getId(),
                config.getConsiderHolidays(),
                config.getCountryCode(),
                holidays,
                excluded,
                customBlocked
        ));
    }

    // ── PUT config global ────────────────────────────────────────────────────

    @PutMapping("/api/owner/companies/{companyId}/holiday-config")
    public ResponseEntity<HolidayConfigResponseDTO> updateConfig(
            @PathVariable Long companyId,
            @Valid @RequestBody HolidayConfigUpdateRequest body) {

        Company company = resolveAndValidate(companyId);
        CompanyHolidayConfig config = holidayConfigRepository.findByCompanyId(companyId)
                .orElseGet(() -> createDefault(company));

        if (body.considerHolidays() != null) config.setConsiderHolidays(body.considerHolidays());
        if (body.countryCode() != null && !body.countryCode().isBlank()) {
            config.setCountryCode(body.countryCode().toUpperCase());
        }

        config = holidayConfigRepository.save(config);
        log.info("[HolidayConfig] Config actualizada para empresa {}: considerHolidays={}, country={}",
                companyId, config.getConsiderHolidays(), config.getCountryCode());
        return ResponseEntity.ok(new HolidayConfigResponseDTO(
                config.getId(),
                config.getConsiderHolidays(),
                config.getCountryCode(),
                null, null, null
        ));
    }

    // ── POST exclusión ───────────────────────────────────────────────────────

    @PostMapping("/api/owner/companies/{companyId}/holiday-config/exclusions")
    public ResponseEntity<CompanyExcludedHoliday> addExclusion(
            @PathVariable Long companyId,
            @Valid @RequestBody ExclusionRequest body) {

        Company company = resolveAndValidate(companyId);

        if (body.date() == null) {
            return ResponseEntity.badRequest().build();
        }

        if (excludedHolidayRepository.existsByCompanyIdAndDate(companyId, body.date())) {
            return ResponseEntity.ok().build();
        }

        CompanyExcludedHoliday exclusion = CompanyExcludedHoliday.builder()
                .company(company)
                .holidayDate(body.date())
                .holidayName(body.name())
                .build();

        exclusion = excludedHolidayRepository.save(exclusion);
        log.info("[HolidayConfig] Exclusión agregada: empresa {} → fecha {}", companyId, body.date());
        return ResponseEntity.ok(exclusion);
    }

    // ── DELETE exclusión ─────────────────────────────────────────────────────

    @Transactional
    @DeleteMapping("/api/owner/companies/{companyId}/holiday-config/exclusions/{date}")
    public ResponseEntity<Void> removeExclusion(
            @PathVariable Long companyId,
            @PathVariable String date) {

        resolveAndValidate(companyId);
        LocalDate localDate = LocalDate.parse(date);
        excludedHolidayRepository.deleteByCompanyIdAndDate(companyId, localDate);
        log.info("[HolidayConfig] Exclusión eliminada: empresa {} → fecha {}", companyId, date);
        return ResponseEntity.noContent().build();
    }

    // ── POST exclusiones bulk (marcar todos) ─────────────────────────────────

    @Transactional
    @PostMapping("/api/owner/companies/{companyId}/holiday-config/exclusions/bulk")
    public ResponseEntity<Void> addExclusionsBulk(
            @PathVariable Long companyId,
            @Valid @RequestBody List<ExclusionRequest> body) {

        Company company = resolveAndValidate(companyId);
        int added = 0;
        for (ExclusionRequest req : body) {
            if (req.date() == null) continue;
            if (!excludedHolidayRepository.existsByCompanyIdAndDate(companyId, req.date())) {
                CompanyExcludedHoliday excl = CompanyExcludedHoliday.builder()
                        .company(company)
                        .holidayDate(req.date())
                        .holidayName(req.name())
                        .build();
                excludedHolidayRepository.save(excl);
                added++;
            }
        }
        log.info("[HolidayConfig] Bulk exclusión: {} feriados marcados para empresa {}", added, companyId);
        return ResponseEntity.noContent().build();
    }

    // ── DELETE exclusiones bulk (desmarcar todos) ─────────────────────────────

    @Transactional
    @DeleteMapping("/api/owner/companies/{companyId}/holiday-config/exclusions/bulk")
    public ResponseEntity<Void> removeAllExclusions(@PathVariable Long companyId) {
        resolveAndValidate(companyId);
        excludedHolidayRepository.deleteAllByCompanyId(companyId);
        log.info("[HolidayConfig] Todas las exclusiones eliminadas para empresa {}", companyId);
        return ResponseEntity.noContent().build();
    }

    // ── POST fechas no laborables personalizadas ──────────────────────────────

    @Transactional
    @PostMapping("/api/owner/companies/{companyId}/custom-blocked-dates")
    public ResponseEntity<CustomBlockedDateDTO> addCustomBlockedDate(
            @PathVariable Long companyId,
            @Valid @RequestBody CustomBlockedDateRequest body) {

        Company company = resolveAndValidate(companyId);

        if (body.date() == null) return ResponseEntity.badRequest().build();
        if (customBlockedDateRepository.existsByCompanyIdAndDate(companyId, body.date())) {
            return ResponseEntity.ok().build();
        }

        CompanyCustomBlockedDate blocked = CompanyCustomBlockedDate.builder()
                .company(company)
                .blockedDate(body.date())
                .reason(body.reason())
                .repeatYearly(Boolean.TRUE.equals(body.repeatYearly()))
                .build();
        blocked = customBlockedDateRepository.save(blocked);
        log.info("[HolidayConfig] Fecha bloqueada personalizada: empresa {} → {} (anual={})",
                companyId, body.date(), blocked.getRepeatYearly());
        return ResponseEntity.ok(new CustomBlockedDateDTO(
                blocked.getId(), blocked.getBlockedDate().toString(),
                blocked.getReason(), blocked.getRepeatYearly()));
    }

    // ── DELETE fecha no laborable personalizada ───────────────────────────────

    @Transactional
    @DeleteMapping("/api/owner/companies/{companyId}/custom-blocked-dates/{id}")
    public ResponseEntity<Void> removeCustomBlockedDate(
            @PathVariable Long companyId,
            @PathVariable Long id) {

        resolveAndValidate(companyId);
        customBlockedDateRepository.findById(id).ifPresent(d -> {
            if (d.getCompany().getId().equals(companyId)) {
                customBlockedDateRepository.delete(d);
            }
        });
        log.info("[HolidayConfig] Fecha bloqueada personalizada eliminada: id={} empresa={}", id, companyId);
        return ResponseEntity.noContent().build();
    }

    // ── GET lista pública de feriados (para UI) ──────────────────────────────

    @GetMapping("/api/holidays")
    @PreAuthorize("true")
    public ResponseEntity<List<HolidayDTO>> getHolidays(
            @RequestParam(defaultValue = "AR") String country,
            @RequestParam(required = false) Integer year) {

        int targetYear = (year != null) ? year : LocalDate.now().getYear();
        try {
            List<HolidayDTO> holidays = holidayService.getHolidaysWithNamesForYear(country, targetYear);
            return ResponseEntity.ok(holidays != null ? holidays : List.of());
        } catch (Exception e) {
            log.warn("[HolidayConfig] Error obteniendo feriados para {} {}: {}", country, targetYear, e.getMessage());
            return ResponseEntity.ok(List.of());
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private Company resolveAndValidate(Long companyId) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) throw new IllegalStateException("Usuario no autenticado");
        UserAccount owner = userAccountService.findById(userId);
        // Q-O3=C (2026-05-22): SUPERVISOR tiene mismos permisos que OWNER para config de feriados
        Company company = userCompanyContextService.getOwnerCompany(owner)
                .or(() -> userCompanyContextService.getCompaniesByRole(owner, com.vinda.vinda.model.enums.UserRole.SUPERVISOR)
                        .stream().findFirst())
                .orElseThrow(() -> new IllegalStateException("El usuario no es owner ni supervisor de ninguna empresa"));
        if (!company.getId().equals(companyId)) {
            throw new IllegalStateException("No tenés permiso para gestionar esta empresa");
        }
        return company;
    }

    private CompanyHolidayConfig createDefault(Company company) {
        CompanyHolidayConfig config = CompanyHolidayConfig.builder()
                .company(company)
                .considerHolidays(true)
                .countryCode("AR")
                .build();
        return holidayConfigRepository.save(config);
    }
}
