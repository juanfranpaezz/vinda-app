package com.vinda.vinda.controller.account;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.account.DataExportDTO;
import com.vinda.vinda.model.dto.account.DeleteRequestResponseDTO;
import com.vinda.vinda.service.AccountDataRightsService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Data subject rights endpoints — Ley 25.326 Arts. 14/15/16 (OR-08).
 *
 * All endpoints resolve the userId from the JWT (SecurityUtils.getCurrentUserId()).
 * No userId path params — prevents IDOR: a user cannot act on another user's data.
 *
 * Routes:
 *   POST /api/account/delete-request          → Art. 16 — schedules deletion with 30-day grace
 *   POST /api/account/cancel-delete-request   → Art. 16 — cancels pending deletion
 *   GET  /api/account/export-my-data          → Art. 14 — returns full personal data JSON
 */
@Slf4j
@RestController
@RequestMapping("/api/account")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class AccountDataRightsController {

    private final AccountDataRightsService accountDataRightsService;
    private final SecurityUtils securityUtils;

    /**
     * Art. 16 — Request account deletion.
     * Sets deleteRequestedAt = now(); hard delete fires after 30-day grace period.
     * Returns 202 Accepted with scheduled delete date.
     * Idempotent: repeated calls return the same scheduled date without resetting the clock.
     */
    @PostMapping("/delete-request")
    public ResponseEntity<DeleteRequestResponseDTO> requestDeletion() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(401).build();
        }

        // UTC: scheduledDeleteAt is a legal timestamp — no server-TZ ambiguity
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        String scheduledDeleteAt = accountDataRightsService.requestAccountDeletion(userId);

        DeleteRequestResponseDTO response = DeleteRequestResponseDTO.builder()
                .requestedAt(now)
                .scheduledDeleteAt(LocalDateTime.parse(scheduledDeleteAt))
                .message("Tu cuenta quedó programada para eliminarse en 30 días. Podés cancelar esta solicitud antes de esa fecha.")
                .build();

        return ResponseEntity.accepted().body(response);
    }

    /**
     * Art. 16 — Cancel pending account deletion.
     * Clears deleteRequestedAt. No-op if no request is pending.
     * Returns 200 OK.
     */
    @PostMapping("/cancel-delete-request")
    public ResponseEntity<Void> cancelDeletion() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(401).build();
        }

        accountDataRightsService.cancelAccountDeletion(userId);
        return ResponseEntity.ok().build();
    }

    /**
     * Art. 14 — Export all personal data.
     * Returns a JSON file for download.
     * Triggers audit log entry DATA_EXPORTED (see AccountDataRightsServiceImpl).
     *
     * Content-Disposition: attachment forces browser download rather than inline display.
     * File name includes timestamp for user-side archiving.
     */
    @GetMapping("/export-my-data")
    public ResponseEntity<DataExportDTO> exportMyData() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(401).build();
        }

        DataExportDTO export = accountDataRightsService.exportMyData(userId);

        // Filename uses UTC timestamp — avoids TZ-ambiguous filenames on client filesystem
        String filename = "vinda-mis-datos-" + export.getExportedAt().toLocalDate() + ".json";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_JSON)
                .body(export);
    }
}
