package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.credit.CreditPackageServiceItemDTO;
import com.vinda.vinda.model.dto.credit.CreateCreditPackageRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CreditPackage;
import com.vinda.vinda.model.entity.CreditPackageService;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.repository.CreditPackageRepository;
import com.vinda.vinda.repository.CreditPackageServiceRepository;
import com.vinda.vinda.repository.ServiceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.EntityManager;

import java.util.ArrayList;
import java.util.List;

/**
 * CRUD de paquetes de créditos (plantillas).
 * Solo accesible por OWNER/SUPERVISOR.
 */
@Slf4j
@org.springframework.stereotype.Service
@RequiredArgsConstructor
public class CreditPackageManagementServiceImpl implements com.vinda.vinda.service.CreditPackageManagementService {

    private final CreditPackageRepository creditPackageRepository;
    private final CreditPackageServiceRepository creditPackageServiceRepository;
    private final ServiceRepository serviceRepository;
    private final EntityManager entityManager;

    @Transactional(readOnly = true)
    public List<CreditPackage> getActivePackages(Long companyId) {
        return creditPackageRepository.findByCompanyIdAndIsActive(companyId, true);
    }

    @Transactional(readOnly = true)
    public CreditPackage getById(Long packageId) {
        return creditPackageRepository.findById(packageId)
                .orElseThrow(() -> new EntityNotFoundException("CreditPackage", packageId));
    }

    @Transactional
    public CreditPackage createPackage(Company company, CreateCreditPackageRequestDTO request) {
        if (creditPackageRepository.existsByCompanyIdAndNameAndIsActive(company.getId(), request.getName(), true)) {
            throw new BadRequestException("Ya existe un paquete activo con el nombre '" + request.getName() + "'");
        }

        CreditPackage pkg = CreditPackage.builder()
                .company(company)
                .name(request.getName())
                .description(request.getDescription())
                .totalCredits(request.getTotalCredits())
                .price(request.getPrice())
                .currency(request.getCurrency() != null ? request.getCurrency() : "ARS")
                .validityDays(request.getValidityDays())
                .isActive(true)
                .coveredServices(new ArrayList<>())
                .build();

        pkg = creditPackageRepository.save(pkg);

        for (CreditPackageServiceItemDTO item : request.getCoveredServices()) {
            Service service = serviceRepository.findById(item.getServiceId())
                    .orElseThrow(() -> new EntityNotFoundException("Service", item.getServiceId()));

            CreditPackageService cps = CreditPackageService.builder()
                    .creditPackage(pkg)
                    .service(service)
                    .creditCost(item.getCreditCost())
                    .build();

            pkg.getCoveredServices().add(cps);
        }

        pkg = creditPackageRepository.save(pkg);
        log.info("Paquete de créditos creado: {} ({} créditos, {} servicios) para empresa {}",
                pkg.getName(), pkg.getTotalCredits(), pkg.getCoveredServices().size(), company.getId());
        return pkg;
    }

    @Transactional
    public CreditPackage updatePackage(Long packageId, CreateCreditPackageRequestDTO request) {
        CreditPackage pkg = getById(packageId);

        pkg.setName(request.getName());
        pkg.setDescription(request.getDescription());
        pkg.setTotalCredits(request.getTotalCredits());
        pkg.setPrice(request.getPrice());
        if (request.getCurrency() != null) {
            pkg.setCurrency(request.getCurrency());
        }
        pkg.setValidityDays(request.getValidityDays());

        // Delete old covered services directly to avoid unique constraint violations
        // when re-adding the same serviceIds. Explicit flush ensures DELETE happens
        // before INSERT (orphanRemoval alone doesn't guarantee flush ordering).
        creditPackageServiceRepository.deleteAll(pkg.getCoveredServices());
        creditPackageServiceRepository.flush();
        pkg.getCoveredServices().clear();
        entityManager.flush();

        for (CreditPackageServiceItemDTO item : request.getCoveredServices()) {
            Service service = serviceRepository.findById(item.getServiceId())
                    .orElseThrow(() -> new EntityNotFoundException("Service", item.getServiceId()));

            CreditPackageService cps = CreditPackageService.builder()
                    .creditPackage(pkg)
                    .service(service)
                    .creditCost(item.getCreditCost())
                    .build();

            pkg.getCoveredServices().add(cps);
        }

        pkg = creditPackageRepository.save(pkg);
        log.info("Paquete de créditos actualizado: {} (ID: {})", pkg.getName(), pkg.getId());
        return pkg;
    }

    @Transactional
    public void deactivatePackage(Long packageId) {
        CreditPackage pkg = getById(packageId);
        pkg.setIsActive(false);
        creditPackageRepository.save(pkg);
        log.info("Paquete de créditos desactivado: {} (ID: {})", pkg.getName(), pkg.getId());
    }
}
