package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.AbsenceDayPattern;
import com.vinda.vinda.model.entity.ProfessionalAbsence;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AbsenceDayPatternRepository extends JpaRepository<AbsenceDayPattern, Long> {

    List<AbsenceDayPattern> findByAbsence(ProfessionalAbsence absence);
}
