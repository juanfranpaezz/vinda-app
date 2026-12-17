package com.vinda.vinda.controller.consumer;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.consumer.ConsentRecordDTO;
import com.vinda.vinda.model.dto.consumer.CreateConsentDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.consumer.ConsentRecordService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Controlador para endpoints de ConsentRecord (C.3.a, C.3.b).
 *
 * D-SEC-3: Solo el consumer puede crear ConsentRecords (Ley 25.326 compliance).
 * Ley 25.326 Art. 14: el consumidor tiene derecho a acceder a su historial de consentimiento.
 */
@RestController
@RequestMapping("/api/consumer/links/{linkId}/consents")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class ConsumerConsentsController {

    private final ConsentRecordService consentRecordService;
    private final SecurityUtils securityUtils;

    @PostMapping
    // C-phase CR-1 (2026-04-27): hasRole('CLIENT') literal devolvía 403 silencioso post-refactor.
    // Migrado a IS_CLIENT (= IS_AUTHENTICATED). isOwnLink preserva ownership check (Ley 25.326).
    @PreAuthorize(SecurityRoles.IS_CLIENT + " and @consentSecurity.isOwnLink(#linkId, authentication)")
    public ResponseEntity<ConsentRecordDTO> createConsentRecord(
            @PathVariable Long linkId,
            @Valid @RequestBody CreateConsentDTO dto) {
        UserAccount user = securityUtils.getCurrentUserAccount();
        ConsentRecordDTO created = consentRecordService.createConsentRecord(linkId, dto, user);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping
    // C-phase CR-1 (2026-04-27): ver nota arriba.
    @PreAuthorize(SecurityRoles.IS_CLIENT + " and @consentSecurity.isOwnLink(#linkId, authentication)")
    public ResponseEntity<List<ConsentRecordDTO>> getConsentHistory(@PathVariable Long linkId) {
        UserAccount user = securityUtils.getCurrentUserAccount();
        List<ConsentRecordDTO> history = consentRecordService.getConsentHistory(linkId, user);
        return ResponseEntity.ok(history);
    }
}
