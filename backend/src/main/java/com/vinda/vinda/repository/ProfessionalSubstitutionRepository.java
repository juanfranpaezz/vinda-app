package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ProfessionalSubstitution;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProfessionalSubstitutionRepository extends JpaRepository<ProfessionalSubstitution, Long> {

    List<ProfessionalSubstitution> findByCompanyIdAndIsActive(Long companyId, Boolean isActive);

    List<ProfessionalSubstitution> findByOriginalProfessionalIdAndIsActive(Long professionalId, Boolean isActive);

    /** Busca suplencia activa para un profesional en una fecha específica. */
    @Query("SELECT ps FROM ProfessionalSubstitution ps WHERE ps.originalProfessional.id = :professionalId " +
           "AND ps.isActive = true AND ps.startDate <= :date AND ps.endDate >= :date")
    Optional<ProfessionalSubstitution> findActiveSubstitutionForDate(
            @Param("professionalId") Long professionalId,
            @Param("date") LocalDate date);
}
