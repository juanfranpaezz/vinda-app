package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.UserAccountChangeLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Repository for {@link UserAccountChangeLog} — Ley 25.326 Art 16 audit trail.
 *
 * <p>C03-10 (2026-04-25): minimal API for now (write-mostly). Read endpoints will
 * be added when an admin support panel needs to surface the trail. Until then the
 * data is queried directly by AAIP-driven inspections via DBA access.</p>
 *
 * @since 2026-04-25 (WAVE C1, C03-10)
 */
@Repository
public interface UserAccountChangeLogRepository extends JpaRepository<UserAccountChangeLog, Long> {

    /**
     * All change events for a given user, newest first. Used by future support
     * tooling and direct DB inspection for AAIP audits.
     */
    List<UserAccountChangeLog> findByUserIdOrderByChangedAtDesc(Long userId);
}
