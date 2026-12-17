package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ChatConfig;
import com.vinda.vinda.model.entity.Company;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ChatConfigRepository extends JpaRepository<ChatConfig, Long> {

    Optional<ChatConfig> findByCompany(Company company);

    Optional<ChatConfig> findByCompanyId(Long companyId);

    boolean existsByCompany(Company company);
}
