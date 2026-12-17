package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.DiscountCode;
import com.vinda.vinda.model.entity.DiscountUsage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface DiscountUsageRepository extends JpaRepository<DiscountUsage, Long> {

    /**
     * Check whether a company has already used a specific discount code.
     * Used inside billing transaction to enforce 1-use-per-owner policy.
     */
    boolean existsByDiscountCodeAndCompany(DiscountCode discountCode, Company company);

    /**
     * All usages for a given code — used in admin "ver usos" detail view.
     * NOT tenant-filtered (platform admin view).
     */
    Page<DiscountUsage> findByDiscountCodeOrderByUsedAtDesc(DiscountCode code, Pageable pageable);

    /**
     * Count usages per code — used to display usage stats on admin list.
     */
    long countByDiscountCode(DiscountCode code);
}
