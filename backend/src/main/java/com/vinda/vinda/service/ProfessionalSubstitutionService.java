package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalSubstitution;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Service interface for professional substitution operations.
 */
public interface ProfessionalSubstitutionService {

    ProfessionalSubstitution createSubstitution(Company company, Long originalProfessionalId,
                                                Long substituteProfessionalId,
                                                LocalDate startDate, LocalDate endDate,
                                                String reason);

    ProfessionalSubstitution cancelSubstitution(Long substitutionId);

    List<ProfessionalSubstitution> getActiveSubstitutions(Long companyId);

    List<ProfessionalSubstitution> getSubstitutionsForProfessional(Long professionalId);

    Optional<ProfessionalSubstitution> getActiveSubstitutionForDate(Long professionalId, LocalDate date);
}
