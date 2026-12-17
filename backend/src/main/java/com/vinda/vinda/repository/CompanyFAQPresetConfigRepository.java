package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CompanyFAQPresetConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CompanyFAQPresetConfigRepository extends JpaRepository<CompanyFAQPresetConfig, Long> {

    List<CompanyFAQPresetConfig> findByCompanyId(Long companyId);

    Optional<CompanyFAQPresetConfig> findByCompanyIdAndPresetKey(Long companyId, String presetKey);

    Optional<CompanyFAQPresetConfig> findByCompanyAndPresetKey(Company company, String presetKey);
}
