package com.vinda.vinda.controller.consumer;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.consumer.ConsumerLinkDTO;
import com.vinda.vinda.model.dto.consumer.GrantConsentRequestDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.consumer.ConsumerLinkService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint de grant-consent: find-or-create CompanyConsumerLink + ConsentRecord(GRANT)
 * en un único call transaccional.
 *
 * Diseñado para el flujo web de onboarding del consumidor (F7-H2, 2026-04-20).
 *
 * D-SEC-3 (post-refactor 2026-04-27 C-phase CR-1): solo USER autenticado puede llamar este endpoint.
 *          El rol "CLIENT" desapareció (ver SecurityRoles.IS_CLIENT = IS_AUTHENTICATED).
 *          companyId viene del body — el consumer elige la empresa.
 *          El ownership del consumidor se verifica dentro del service (JWT subject).
 *
 * Ley 25.326 Art. 14: el ConsentRecord(GRANT) se crea SIEMPRE, incluso en el update path
 * (link ya existía). El audit trail es inmutable e irrevocable hacia atrás.
 *
 * URL primaria: POST /api/consumer/consents
 * URL legacy mobile: POST /api/consumer/links/consents
 * Ambas rutas apuntan al mismo handler — misma lógica, dos paths.
 *
 * NOTA: Se usa @RestController sin @RequestMapping a nivel clase para mapear
 * AMBAS rutas (primaria + legacy mobile) con un único método handler.
 * Esto evita duplicar el controller entero o perder type-safety del DTO.
 */
@RestController
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class ConsumerGrantConsentController {

    private final ConsumerLinkService consumerLinkService;
    private final SecurityUtils securityUtils;

    /**
     * Otorga consentimiento a una empresa desde la interfaz web o mobile.
     *
     * POST /api/consumer/consents        — ruta primaria (frontend web)
     * POST /api/consumer/links/consents  — ruta legacy mobile (caller existente en consumerAPI.ts)
     *
     * @param dto body con companyId + permisos opcionales + consentVersion opcional
     * @return 201 Created + ConsumerLinkDTO completo (incluye id, permisos, activeConsentVersion)
     */
    @PostMapping({"/api/consumer/consents", "/api/consumer/links/consents"})
    // C-phase CR-1 (2026-04-27): hasRole('CLIENT') literal devolvía 403 silencioso post-refactor.
    // Migrado a IS_CLIENT (= IS_AUTHENTICATED). El consumer-ownership lo valida el service via JWT subject.
    @PreAuthorize(SecurityRoles.IS_CLIENT)
    public ResponseEntity<ConsumerLinkDTO> grantConsent(
            @Valid @RequestBody GrantConsentRequestDTO dto) {

        UserAccount user = securityUtils.getCurrentUserAccount();
        ConsumerLinkDTO result = consumerLinkService.grantConsent(dto, user);
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }
}
