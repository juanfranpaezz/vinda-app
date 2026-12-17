package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.CreditPackage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CreditPackageRepository extends JpaRepository<CreditPackage, Long> {

    List<CreditPackage> findByCompanyIdAndIsActive(Long companyId, Boolean isActive);

    boolean existsByCompanyIdAndNameAndIsActive(Long companyId, String name, Boolean isActive);
}
