package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.CreditPackageService;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CreditPackageServiceRepository extends JpaRepository<CreditPackageService, Long> {

    List<CreditPackageService> findByCreditPackageId(Long creditPackageId);

    Optional<CreditPackageService> findByCreditPackageIdAndServiceId(Long creditPackageId, Long serviceId);

    void deleteByCreditPackageId(Long creditPackageId);

    /**
     * Batch load CreditPackageService entries for multiple creditPackageIds — avoids N+1 in credit consumption loops.
     */
    @Query("SELECT cps FROM CreditPackageService cps WHERE cps.creditPackage.id IN :packageIds")
    List<CreditPackageService> findByCreditPackageIdIn(@Param("packageIds") Collection<Long> packageIds);
}
