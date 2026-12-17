package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.mapper.CreditMapper;
import com.vinda.vinda.model.dto.credit.*;
import com.vinda.vinda.model.entity.ClientCreditPackage;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CreditPackage;
import com.vinda.vinda.service.CreditPackageManagementService;
import com.vinda.vinda.utils.SecurityUtils;
import com.vinda.vinda.service.CreditService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/owner/credit-packages")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class OwnerCreditPackageController {

    private final CreditPackageManagementService creditPackageManagementService;
    private final CreditService creditService;
    private final CreditMapper creditMapper;
    private final SecurityUtils securityUtils;

    @GetMapping
    public ResponseEntity<List<CreditPackageResponseDTO>> getPackages(Authentication auth) {
        Company company = resolveCompany(auth);
        List<CreditPackage> packages = creditPackageManagementService.getActivePackages(company.getId());
        return ResponseEntity.ok(packages.stream().map(creditMapper::toDTO).toList());
    }

    @GetMapping("/{id}")
    public ResponseEntity<CreditPackageResponseDTO> getPackage(@PathVariable Long id, Authentication auth) {
        Company company = resolveCompany(auth);
        CreditPackage pkg = creditPackageManagementService.getById(id);
        validatePackageBelongsToCompany(pkg, company);
        return ResponseEntity.ok(creditMapper.toDTO(pkg));
    }

    @PostMapping
    public ResponseEntity<CreditPackageResponseDTO> createPackage(
            @Valid @RequestBody CreateCreditPackageRequestDTO request, Authentication auth) {
        Company company = resolveCompany(auth);
        CreditPackage created = creditPackageManagementService.createPackage(company, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(creditMapper.toDTO(created));
    }

    @PutMapping("/{id}")
    public ResponseEntity<CreditPackageResponseDTO> updatePackage(
            @PathVariable Long id,
            @Valid @RequestBody CreateCreditPackageRequestDTO request,
            Authentication auth) {
        Company company = resolveCompany(auth);
        CreditPackage pkg = creditPackageManagementService.getById(id);
        validatePackageBelongsToCompany(pkg, company);
        CreditPackage updated = creditPackageManagementService.updatePackage(id, request);
        return ResponseEntity.ok(creditMapper.toDTO(updated));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivatePackage(@PathVariable Long id, Authentication auth) {
        Company company = resolveCompany(auth);
        CreditPackage pkg = creditPackageManagementService.getById(id);
        validatePackageBelongsToCompany(pkg, company);
        creditPackageManagementService.deactivatePackage(id);
        return ResponseEntity.noContent().build();
    }

    /**
     * Ver los paquetes comprados por los clientes de esta empresa.
     */
    @GetMapping("/clients")
    public ResponseEntity<List<ClientCreditPackageResponseDTO>> getClientPackages(Authentication auth) {
        Company company = resolveCompany(auth);
        List<ClientCreditPackage> packages = creditService.getCompanyClientPackages(company.getId());
        return ResponseEntity.ok(packages.stream().map(creditMapper::toDTO).toList());
    }

    /**
     * Marcar un paquete de cliente como pagado (MVP manual).
     */
    @PatchMapping("/clients/{clientPackageId}/mark-paid")
    public ResponseEntity<ClientCreditPackageResponseDTO> markAsPaid(
            @PathVariable Long clientPackageId, Authentication auth) {
        Company company = resolveCompany(auth);
        ClientCreditPackage paid = creditService.markAsPaid(clientPackageId);
        if (paid.getCompany() != null && !paid.getCompany().getId().equals(company.getId())) {
            throw new IllegalStateException("El paquete no pertenece a esta empresa");
        }
        return ResponseEntity.ok(creditMapper.toDTO(paid));
    }

    private void validatePackageBelongsToCompany(CreditPackage pkg, Company company) {
        if (pkg.getCompany() == null || !pkg.getCompany().getId().equals(company.getId())) {
            throw new IllegalStateException("El paquete no pertenece a esta empresa");
        }
    }

    private Company resolveCompany(Authentication auth) {
        return securityUtils.getCurrentOwnerCompany();
    }
}
