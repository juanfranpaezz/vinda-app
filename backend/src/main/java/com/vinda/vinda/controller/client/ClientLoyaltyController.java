package com.vinda.vinda.controller.client;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.loyalty.LoyaltyCardResponseDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.LoyaltyService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/client/loyalty")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_CLIENT)
public class ClientLoyaltyController {

    private final LoyaltyService loyaltyService;
    private final SecurityUtils securityUtils;
    private final UserAccountService userAccountService;

    /** Ver todas mis tarjetas de fidelidad (en todas las empresas). */
    @GetMapping("/cards")
    public ResponseEntity<List<LoyaltyCardResponseDTO>> getMyCards() {
        UserAccount user = currentUser();
        return ResponseEntity.ok(loyaltyService.getCardsByClient(user.getId()));
    }

    /** Ver mi tarjeta activa en una empresa específica. */
    @GetMapping("/cards/{companyId}")
    public ResponseEntity<LoyaltyCardResponseDTO> getMyCardForCompany(@PathVariable Long companyId) {
        UserAccount user = currentUser();
        return loyaltyService.getActiveCardByClientAndCompany(user.getId(), companyId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    private UserAccount currentUser() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) throw new IllegalStateException("Usuario no autenticado");
        return userAccountService.findById(userId);
    }
}
