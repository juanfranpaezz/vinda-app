package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.FixedClassWaitlist;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FixedClassWaitlistRepository extends JpaRepository<FixedClassWaitlist, Long> {

    List<FixedClassWaitlist> findByScheduleSetIdAndIsActiveOrderByCreatedAtAsc(Long scheduleSetId, Boolean isActive);

    List<FixedClassWaitlist> findByUserIdAndIsActive(Long userId, Boolean isActive);

    Optional<FixedClassWaitlist> findByUserIdAndScheduleSetIdAndIsActive(Long userId, Long scheduleSetId, Boolean isActive);
}
