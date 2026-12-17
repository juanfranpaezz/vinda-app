package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.mapper.CreditMapper;
import com.vinda.vinda.model.dto.company.BranchPublicDTO;
import com.vinda.vinda.model.dto.company.CompanyPublicDTO;
import com.vinda.vinda.model.dto.credit.CreditPackageResponseDTO;
import com.vinda.vinda.model.dto.holiday.CalendarDayInfoDTO;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CreditPackage;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.BranchService;
import com.vinda.vinda.service.CompanyFAQPresetService;
import com.vinda.vinda.service.CompanyPublicService;
import com.vinda.vinda.service.HolidayService;
import com.vinda.vinda.service.CreditPackageManagementService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Controlador público para empresas.
 * Permite a clientes (autenticados o no) buscar y ver empresas disponibles.
 *
 * Endpoints públicos (no requieren autenticación para búsqueda básica).
 */
@Slf4j
@RestController
@RequestMapping("/api/public/companies")
@RequiredArgsConstructor
public class PublicCompanyController {

    private final CompanyPublicService companyPublicService;
    private final BranchService branchService;
    private final CompanyRepository companyRepository;
    private final HolidayService holidayService;
    private final CreditPackageManagementService creditPackageManagementService;
    private final CreditMapper creditMapper;
    private final CompanyFAQPresetService companyFAQPresetService;

    /**
     * Obtiene las empresas activas paginadas.
     * P-1 SEC: Pagination added — default 20, max 50. Prevents full directory dump.
     *
     * @param search   Término de búsqueda opcional (nombre de empresa)
     * @param location Filtro por ubicación opcional (ciudad, dirección)
     * @param page     Página (0-based, default 0)
     * @param size     Elementos por página (default 20, max 50)
     * @return Página de empresas públicas
     */
    @GetMapping
    public ResponseEntity<Page<CompanyPublicDTO>> getAllPublicCompanies(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String location,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        // Sanitize log param — P-2 pattern
        String safeSearch = search != null ? search.replaceAll("[\r\n\t]", "_") : null;
        log.info("GET /api/public/companies - search='{}', location='{}', page={}, size={}", safeSearch, location, page, size);

        // Enforce max size server-side (service also enforces it, belt-and-suspenders)
        int effectiveSize = Math.min(size, 50);
        Page<CompanyPublicDTO> result = companyPublicService.getAllPublicCompanies(search, location, page, effectiveSize);

        log.info("Returning page {}/{} ({} companies)", page, result.getTotalPages(), result.getNumberOfElements());
        return ResponseEntity.ok(result);
    }

    /**
     * Obtiene información pública de una empresa específica.
     *
     * @param id ID de la empresa
     * @return Información pública de la empresa
     */
    @GetMapping("/{id}")
    public ResponseEntity<CompanyPublicDTO> getPublicCompanyById(@PathVariable Long id) {
        log.info("GET /api/public/companies/{}", id);

        CompanyPublicDTO company = companyPublicService.getPublicCompanyById(id);

        return ResponseEntity.ok(company);
    }

    /**
     * Registra una visualización de una FAQ custom (orden por popularidad).
     */
    @PostMapping("/{companyId}/faqs/{faqId}/view")
    public ResponseEntity<Void> trackCustomFaqView(
            @PathVariable Long companyId,
            @PathVariable Long faqId) {
        Company company = companyRepository.findById(companyId).orElse(null);
        if (company == null || !Boolean.TRUE.equals(company.getIsActive())) {
            return ResponseEntity.notFound().build();
        }
        try {
            companyFAQPresetService.incrementCustomFaqView(companyId, faqId);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    /**
     * Registra una visualización de una FAQ preset.
     */
    @PostMapping("/{companyId}/faqs/presets/{presetKey}/view")
    public ResponseEntity<Void> trackPresetFaqView(
            @PathVariable Long companyId,
            @PathVariable String presetKey) {
        Company company = companyRepository.findById(companyId).orElse(null);
        if (company == null || !Boolean.TRUE.equals(company.getIsActive())) {
            return ResponseEntity.notFound().build();
        }
        companyFAQPresetService.incrementPresetView(companyId, presetKey);
        return ResponseEntity.noContent().build();
    }

    /**
     * Lista las sucursales activas de una empresa (público).
     * Usado por el flujo "Sacar turno" desde la tarjeta de empresa en el buscador.
     *
     * GET /api/public/companies/{companyId}/branches
     */
    @GetMapping("/{companyId}/branches")
    public ResponseEntity<List<BranchPublicDTO>> getCompanyBranches(@PathVariable Long companyId) {
        log.info("GET /api/public/companies/{}/branches", companyId);
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Company", companyId));
        if (!Boolean.TRUE.equals(company.getIsActive())) {
            return ResponseEntity.notFound().build();
        }
        List<Branch> branches = branchService.findActiveByCompany(company);
        List<BranchPublicDTO> dtos = branches.stream()
                .map(b -> BranchPublicDTO.builder()
                        .id(b.getId())
                        .name(b.getName())
                        .address(b.getAddress())
                        .country(b.getCountry())
                        .state(b.getState())
                        .city(b.getCity())
                        .phone(b.getPhone())
                        .isVirtual(b.getIsVirtual())
                        // BUG FIX 2026-05-29: paridad con PublicBranchController — este endpoint
                        // (cliente entra por "buscar empresa → elegir sucursal") también debe exponer
                        // meetingUrl para que BranchSelectorModal → BranchBookingModal →
                        // VirtualSessionCard rendericen el link real en vez del empty state.
                        // SECURITY: meetingUrl es público — visible a cualquiera que reserve un turno virtual.
                        .meetingUrl(b.getMeetingUrl())
                        .timezone(b.getTimezone())
                        .isActive(b.getIsActive())
                        // FIX-HC-2 (2026-05-22): propagar username + manualConfirmationRequired +
                        // bookingWelcomeMessage. Necesario en branches que llegan al BranchBookingModal
                        // via UnifiedSearch (branchAPI.getById) o BranchSelectorModal.
                        .company(BranchPublicDTO.CompanyBasicInfo.builder()
                                .id(b.getCompany().getId())
                                .name(b.getCompany().getName())
                                .username(b.getCompany().getUsername())
                                .manualConfirmationRequired(b.getCompany().isManualConfirmationRequired())
                                .bookingWelcomeMessage(b.getCompany().getBookingWelcomeMessage())
                                .build())
                        .build())
                .collect(Collectors.toList());
        return ResponseEntity.ok(dtos);
    }

    /**
     * Información de días bloqueados (feriados / cierre) para el calendario de reserva (Fase 7A).
     * GET /api/public/companies/{companyId}/calendar-info?start=yyyy-MM-dd&end=yyyy-MM-dd
     */
    @GetMapping("/{companyId}/calendar-info")
    public ResponseEntity<Map<String, CalendarDayInfoDTO>> getCalendarInfo(
            @PathVariable Long companyId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end
    ) {
        Company company = companyRepository.findById(companyId).orElse(null);
        if (company == null || !Boolean.TRUE.equals(company.getIsActive())) {
            return ResponseEntity.notFound().build();
        }
        Map<String, CalendarDayInfoDTO> info = holidayService.getCalendarInfoForCompany(companyId, start, end);
        return ResponseEntity.ok(info);
    }

    /**
     * Lista los paquetes de créditos (planes) activos de una empresa (público).
     * GET /api/public/companies/{companyId}/plans
     */
    @GetMapping("/{companyId}/plans")
    public ResponseEntity<List<CreditPackageResponseDTO>> getPublicPlans(@PathVariable Long companyId) {
        Company company = companyRepository.findById(companyId).orElse(null);
        if (company == null || !Boolean.TRUE.equals(company.getIsActive())) {
            return ResponseEntity.notFound().build();
        }
        List<CreditPackage> packages = creditPackageManagementService.getActivePackages(companyId);
        List<CreditPackageResponseDTO> dtos = packages.stream().map(creditMapper::toDTO).toList();
        return ResponseEntity.ok(dtos);
    }
}
