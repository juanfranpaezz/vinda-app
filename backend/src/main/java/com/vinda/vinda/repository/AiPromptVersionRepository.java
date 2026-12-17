package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.AiPromptVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Repository for AI prompt version audit records.
 *
 * Only needs existence-check + insert. No complex queries needed:
 * audit is append-only and read access is via log files or direct DB inspection.
 *
 * @since 2026-05-06 (Day 29-5 audit trail)
 */
@Repository
public interface AiPromptVersionRepository extends JpaRepository<AiPromptVersion, Long> {

    /**
     * Returns true if this SHA-256 hash has been seen before.
     * Used to avoid duplicate inserts (unique constraint is the hard guard;
     * this check prevents the DataIntegrityViolationException on the happy path).
     */
    boolean existsBySha256(String sha256);
}
