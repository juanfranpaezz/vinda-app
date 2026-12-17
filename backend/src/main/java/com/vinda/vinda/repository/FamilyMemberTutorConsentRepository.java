package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.FamilyMemberTutorConsent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Repository for {@link FamilyMemberTutorConsent} — Ley 25.326 Art 7 audit trail.
 *
 * @since 2026-04-25 (WAVE C1, C03-14)
 */
@Repository
public interface FamilyMemberTutorConsentRepository extends JpaRepository<FamilyMemberTutorConsent, Long> {

    /** All consent records for a given familyMember (lifecycle audit). */
    List<FamilyMemberTutorConsent> findByFamilyMemberIdOrderByConsentGivenAtDesc(Long familyMemberId);
}
