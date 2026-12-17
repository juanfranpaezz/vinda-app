package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.OwnerReportExportService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/owner/companies/{companyId}/reports")
@RequiredArgsConstructor
// D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
@PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
public class OwnerReportsController {

    private final OwnerReportExportService ownerReportExportService;
    private final UserCompanyContextService userCompanyContextService;
    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;

    /**
     * Exporta reportes del owner. Por ahora solo CSV de turnos (no slots AVAILABLE).
     */
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            @PathVariable Long companyId,
            @RequestParam String type,
            @RequestParam(defaultValue = "csv") String format,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) Long professionalId) {

        resolveAndValidate(companyId);

        if (!"appointments".equalsIgnoreCase(type)) {
            throw new BadRequestException("Tipo de reporte no soportado: " + type);
        }
        if (!"csv".equalsIgnoreCase(format)) {
            throw new BadRequestException("Solo se admite format=csv por ahora");
        }

        byte[] csv = ownerReportExportService.buildAppointmentsCsv(
                companyId, startDate, endDate, branchId, professionalId);

        String filename = "vinda_turnos_" + companyId + "_" + startDate + "_" + endDate + ".csv";
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(csv);
    }

    private Company resolveAndValidate(Long companyId) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            throw new IllegalStateException("Usuario no autenticado");
        }
        UserAccount owner = userAccountService.findById(userId);
        List<Company> owned = userCompanyContextService.getCompaniesByRole(owner, UserRole.OWNER);
        return owned.stream()
                .filter(c -> c.getId().equals(companyId))
                .findFirst()
                .orElseThrow(() -> new AccessDeniedException("No tenés permiso para exportar datos de esta empresa"));
    }
}
