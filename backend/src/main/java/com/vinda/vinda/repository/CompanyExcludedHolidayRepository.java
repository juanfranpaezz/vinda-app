package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.CompanyExcludedHoliday;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface CompanyExcludedHolidayRepository extends JpaRepository<CompanyExcludedHoliday, Long> {

    @Query("SELECT e FROM CompanyExcludedHoliday e WHERE e.company.id = :companyId ORDER BY e.holidayDate ASC")
    List<CompanyExcludedHoliday> findByCompanyId(@Param("companyId") Long companyId);

    @Query("SELECT e FROM CompanyExcludedHoliday e WHERE e.company.id = :companyId AND e.holidayDate = :date")
    Optional<CompanyExcludedHoliday> findByCompanyIdAndDate(
            @Param("companyId") Long companyId,
            @Param("date") LocalDate date);

    @Query("SELECT COUNT(e) > 0 FROM CompanyExcludedHoliday e WHERE e.company.id = :companyId AND e.holidayDate = :date")
    boolean existsByCompanyIdAndDate(
            @Param("companyId") Long companyId,
            @Param("date") LocalDate date);

    @Modifying(clearAutomatically = true)
    @org.springframework.transaction.annotation.Transactional
    @Query("DELETE FROM CompanyExcludedHoliday e WHERE e.company.id = :companyId AND e.holidayDate = :date")
    void deleteByCompanyIdAndDate(
            @Param("companyId") Long companyId,
            @Param("date") LocalDate date);

    @Modifying(clearAutomatically = true)
    @org.springframework.transaction.annotation.Transactional
    @Query("DELETE FROM CompanyExcludedHoliday e WHERE e.company.id = :companyId")
    void deleteAllByCompanyId(@Param("companyId") Long companyId);
}
