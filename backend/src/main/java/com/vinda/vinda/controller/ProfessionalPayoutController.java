package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.professional.ProfessionalPayoutSummaryDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.ProfessionalPayoutService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Controller del dashboard "Mis cobros" del profesional empleado.
 *
 * <p>LF-7 Q4=A (2026-05-16): expone GET /api/professional/me/payouts con filtros opcionales
 * {@code from}/{@code to} (LocalDate ISO 8601). Default: últimos 30 días.
 *
 * <p>Solo el profesional autenticado ve SUS propios cobros (el SecurityUtils resuelve el UserAccount
 * desde el JWT). No hay path variable {@code professionalId} para evitar IDOR — el backend deriva
 * el profesional del JWT del usuario autenticado.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class ProfessionalPayoutController {

    private final ProfessionalPayoutService professionalPayoutService;
    private final SecurityUtils securityUtils;

    /**
     * GET /api/professional/me/payouts?from=2026-05-01&to=2026-05-31
     *
     * <p>Retorna resumen + filas. Requiere rol PROFESSIONAL.
     */
    @GetMapping("/api/professional/me/payouts")
    @PreAuthorize(SecurityRoles.IS_PROFESSIONAL_OR_OWNER)
    @Transactional(readOnly = true)
    public ResponseEntity<ProfessionalPayoutSummaryDTO> getMyPayouts(
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {

        UserAccount me = securityUtils.getCurrentUserAccount();
        ProfessionalPayoutSummaryDTO summary = professionalPayoutService.getMyPayouts(me, from, to);
        log.info("Payout summary built for user {} (from={} to={}, rows={})",
                me.getId(), from, to, summary.getRows() != null ? summary.getRows().size() : 0);
        return ResponseEntity.ok(summary);
    }
}
