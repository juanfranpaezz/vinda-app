package com.vinda.vinda.controller.client;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.mapper.CreditMapper;
import com.vinda.vinda.model.dto.credit.*;
import com.vinda.vinda.model.entity.ClientCreditPackage;
import com.vinda.vinda.model.entity.CreditTransaction;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.CreditPackageManagementService;
import com.vinda.vinda.service.CreditService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/client/credits")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_CLIENT)
public class ClientCreditController {

    private final CreditService creditService;
    private final CreditPackageManagementService creditPackageManagementService;
    private final CreditMapper creditMapper;
    private final CompanyService companyService;
    private final SecurityUtils securityUtils;
    private final UserAccountService userAccountService;

    /**
     * Ver paquetes disponibles para comprar en una empresa.
     */
    @GetMapping("/packages/{companyId}")
    public ResponseEntity<List<CreditPackageSummaryDTO>> getAvailablePackages(@PathVariable Long companyId) {
        List<com.vinda.vinda.model.entity.CreditPackage> packages =
                creditPackageManagementService.getActivePackages(companyId);
        return ResponseEntity.ok(packages.stream().map(creditMapper::toSummaryDTO).toList());
    }

    /**
     * Comprar un paquete de créditos.
     */
    @PostMapping("/purchase/{companyId}")
    public ResponseEntity<ClientCreditPackageResponseDTO> purchasePackage(
            @PathVariable Long companyId,
            @Valid @RequestBody PurchaseCreditPackageRequestDTO request) {
        UserAccount user = currentUser();
        com.vinda.vinda.model.entity.Company company = companyService.findById(companyId);

        ClientCreditPackage purchased = creditService.purchasePackage(
                user, company, request.getCreditPackageId(),
                Boolean.TRUE.equals(request.getAutoRenew()));

        return ResponseEntity.status(HttpStatus.CREATED).body(creditMapper.toDTO(purchased));
    }

    /**
     * Ver mis paquetes activos en una empresa.
     */
    @GetMapping("/my/{companyId}")
    public ResponseEntity<List<ClientCreditPackageResponseDTO>> getMyPackages(@PathVariable Long companyId) {
        UserAccount user = currentUser();
        List<ClientCreditPackage> packages = creditService.getClientPackages(user.getId(), companyId);
        return ResponseEntity.ok(packages.stream().map(creditMapper::toDTO).toList());
    }

    /**
     * Ver todos mis paquetes activos (todas las empresas).
     */
    @GetMapping("/my")
    public ResponseEntity<List<ClientCreditPackageResponseDTO>> getAllMyPackages() {
        UserAccount user = currentUser();
        List<ClientCreditPackage> packages = creditService.getAllClientPackages(user.getId());
        return ResponseEntity.ok(packages.stream().map(creditMapper::toDTO).toList());
    }

    /**
     * Historial de movimientos de un paquete.
     * R-MT-02: se pasa callerUserId al service para verificar que el paquete pertenece
     * al cliente autenticado — previene IDOR cross-client (CWE-639). Retorna 404 si no pertenece.
     */
    @GetMapping("/my/{packageId}/transactions")
    public ResponseEntity<List<CreditTransactionResponseDTO>> getTransactions(@PathVariable Long packageId) {
        // R-MT-02: ownership verified inside service using callerUserId → 404 if mismatch
        UserAccount caller = currentUser();
        List<CreditTransaction> txs = creditService.getTransactionHistory(packageId, caller.getId());
        return ResponseEntity.ok(txs.stream().map(creditMapper::toDTO).toList());
    }

    /**
     * Consultar si puedo pagar un servicio con créditos.
     */
    @GetMapping("/can-pay/{companyId}/{serviceId}")
    public ResponseEntity<Boolean> canPayWithCredits(
            @PathVariable Long companyId, @PathVariable Long serviceId) {
        UserAccount user = currentUser();
        return ResponseEntity.ok(creditService.canPayWithCredits(user.getId(), companyId, serviceId));
    }

    private UserAccount currentUser() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) throw new IllegalStateException("Usuario no autenticado");
        return userAccountService.findById(userId);
    }
}
