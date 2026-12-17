package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.owner.OwnerDayAgendaDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.OwnerDayAgendaService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Owner Day Agenda — MIS-003
 *
 * Returns all booked appointments for the company on a given date,
 * grouped by professional. The date parameter is required so that the
 * same endpoint can serve yesterday / today / tomorrow without any code change
 * (which also makes MIS-004 free to implement afterwards).
 */
@RestController
@RequestMapping("/api/owner/companies/{companyId}/agenda")
@RequiredArgsConstructor
// D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
public class OwnerDayAgendaController {

    private final OwnerDayAgendaService ownerDayAgendaService;
    private final UserCompanyContextService userCompanyContextService;
    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;

    /**
     * GET /api/owner/companies/{companyId}/agenda?date=YYYY-MM-DD
     *
     * @param companyId company to query (must belong to the authenticated user)
     * @param date      required date parameter (ISO format: YYYY-MM-DD)
     * @return grouped day agenda DTO
     */
    @GetMapping
    public ResponseEntity<OwnerDayAgendaDTO> getDayAgenda(
            @PathVariable Long companyId,
            @RequestParam LocalDate date) {

        validateAccess(companyId);
        OwnerDayAgendaDTO agenda = ownerDayAgendaService.getAgenda(companyId, date);
        return ResponseEntity.ok(agenda);
    }

    // ==================== private helpers ====================

    private void validateAccess(Long companyId) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) throw new IllegalStateException("Usuario no autenticado");
        UserAccount user = userAccountService.findById(userId);

        // Allow both OWNER and SUPERVISOR
        List<Company> owned = userCompanyContextService.getCompaniesByRole(user, UserRole.OWNER);
        List<Company> supervised = userCompanyContextService.getCompaniesByRole(user, UserRole.SUPERVISOR);

        boolean hasAccess = owned.stream().anyMatch(c -> c.getId().equals(companyId))
                || supervised.stream().anyMatch(c -> c.getId().equals(companyId));

        if (!hasAccess) {
            throw new AccessDeniedException("No tenés permiso para ver la agenda de esta empresa");
        }
    }
}
