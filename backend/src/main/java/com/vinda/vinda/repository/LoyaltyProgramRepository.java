package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.LoyaltyProgram;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface LoyaltyProgramRepository extends JpaRepository<LoyaltyProgram, Long> {

    Optional<LoyaltyProgram> findByCompanyId(Long companyId);

    Optional<LoyaltyProgram> findByCompanyIdAndActive(Long companyId, Boolean active);
}
