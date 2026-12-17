package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.MembershipPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MembershipPlanRepository extends JpaRepository<MembershipPlan, Long> {

    /** Todos los planes de una empresa. */
    List<MembershipPlan> findByCompanyIdOrderByNameAsc(Long companyId);

    /** Planes activos de una empresa. */
    List<MembershipPlan> findByCompanyIdAndActiveTrueOrderByNameAsc(Long companyId);
}
