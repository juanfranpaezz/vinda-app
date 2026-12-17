package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.CompanyCustomBlockedDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface CompanyCustomBlockedDateRepository extends JpaRepository<CompanyCustomBlockedDate, Long> {

    @Query("SELECT d FROM CompanyCustomBlockedDate d WHERE d.company.id = :companyId ORDER BY d.blockedDate ASC")
    List<CompanyCustomBlockedDate> findByCompanyId(@Param("companyId") Long companyId);

    @Query("SELECT COUNT(d) > 0 FROM CompanyCustomBlockedDate d WHERE d.company.id = :companyId AND d.blockedDate = :date")
    boolean existsByCompanyIdAndDate(@Param("companyId") Long companyId, @Param("date") LocalDate date);

    /**
     * Verifica si la fecha está bloqueada (exacta O por repetición anual mes+día).
     * Usado por HolidayService.isHolidayForCompany.
     */
    @Query("""
            SELECT COUNT(d) > 0 FROM CompanyCustomBlockedDate d
            WHERE d.company.id = :companyId
              AND (
                d.blockedDate = :date
                OR (d.repeatYearly = true
                    AND MONTH(d.blockedDate) = MONTH(:date)
                    AND DAY(d.blockedDate) = DAY(:date))
              )
            """)
    boolean isBlockedOn(@Param("companyId") Long companyId, @Param("date") LocalDate date);

    @Query("SELECT d.blockedDate FROM CompanyCustomBlockedDate d WHERE d.company.id = :companyId AND d.blockedDate >= :from")
    List<LocalDate> findDatesByCompanyIdFrom(@Param("companyId") Long companyId, @Param("from") LocalDate from);

    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("DELETE FROM CompanyCustomBlockedDate d WHERE d.company.id = :companyId AND d.blockedDate = :date")
    void deleteByCompanyIdAndDate(@Param("companyId") Long companyId, @Param("date") LocalDate date);
}
