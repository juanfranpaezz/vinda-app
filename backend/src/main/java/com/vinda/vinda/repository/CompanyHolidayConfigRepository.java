package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.CompanyHolidayConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface CompanyHolidayConfigRepository extends JpaRepository<CompanyHolidayConfig, Long> {

    @Query("SELECT c FROM CompanyHolidayConfig c WHERE c.company.id = :companyId")
    Optional<CompanyHolidayConfig> findByCompanyId(@Param("companyId") Long companyId);

    @Query("SELECT COUNT(c) > 0 FROM CompanyHolidayConfig c WHERE c.company.id = :companyId")
    boolean existsByCompanyId(@Param("companyId") Long companyId);
}
