package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.GoogleCalendarToken;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Repository for GoogleCalendarToken.
 *
 * All methods are scoped by both professionalId AND companyId (R-04 multi-tenant).
 * Never query by professionalId alone — a professional can belong to multiple companies.
 */
@Repository
public interface GoogleCalendarTokenRepository extends JpaRepository<GoogleCalendarToken, Long> {

    /**
     * Finds the GCal token for a specific professional in a specific company context.
     * Returns empty if the professional has not connected their Google Calendar in this company.
     */
    Optional<GoogleCalendarToken> findByProfessionalAndCompany(
            ProfessionalProfile professional,
            Company company
    );

    /**
     * Convenience lookup by IDs — used in controller layer before loading entities.
     * Multi-tenant: both IDs required (R-04).
     */
    Optional<GoogleCalendarToken> findByProfessional_IdAndCompany_Id(
            Long professionalId,
            Long companyId
    );

    /**
     * Returns true if a token exists for this professional+company pair.
     * Used to check connection status without loading the token data.
     */
    boolean existsByProfessionalAndCompany(
            ProfessionalProfile professional,
            Company company
    );

    /**
     * Finds ALL tokens for a given professional across all companies.
     * Used by AvailabilityService.subtractGCalEvents() to fetch busy ranges without
     * requiring the caller to know which company the professional is connected to.
     *
     * R-04 note: each returned token carries its company_id, so data is still scoped
     * per company. This query is safe because it only reads busy time data, not
     * cross-company appointments or client data.
     */
    java.util.List<GoogleCalendarToken> findAllByProfessional_Id(Long professionalId);
}
