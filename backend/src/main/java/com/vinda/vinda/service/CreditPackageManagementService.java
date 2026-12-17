package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.credit.CreateCreditPackageRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CreditPackage;

import java.util.List;

/**
 * Service interface for credit package management (owner operations).
 */
public interface CreditPackageManagementService {

    List<CreditPackage> getActivePackages(Long companyId);

    CreditPackage getById(Long packageId);

    CreditPackage createPackage(Company company, CreateCreditPackageRequestDTO request);

    CreditPackage updatePackage(Long packageId, CreateCreditPackageRequestDTO request);

    void deactivatePackage(Long packageId);
}
