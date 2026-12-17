package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.NotificationReminderConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * NOTA: Spring Data JPA interpreta "Before" como keyword de comparación (< value),
 * por eso los métodos con "hoursBefore" en el nombre usan @Query explícita.
 */
@Repository
public interface NotificationReminderConfigRepository extends JpaRepository<NotificationReminderConfig, Long> {

    @Query("SELECT r FROM NotificationReminderConfig r WHERE r.company.id = :companyId ORDER BY r.hoursBefore ASC")
    List<NotificationReminderConfig> findByCompanyIdOrderByHoursBeforeAsc(@Param("companyId") Long companyId);

    List<NotificationReminderConfig> findByIsEnabledTrue();

    @Query("SELECT COUNT(r) > 0 FROM NotificationReminderConfig r WHERE r.company.id = :companyId AND r.hoursBefore = :hours")
    boolean existsByCompanyIdAndHoursBefore(@Param("companyId") Long companyId, @Param("hours") Integer hoursBefore);

    @Query("SELECT COUNT(r) > 0 FROM NotificationReminderConfig r WHERE r.company.id = :companyId AND r.hoursBefore = :hours AND r.id <> :excludeId")
    boolean existsByCompanyIdAndHoursBeforeAndIdNot(@Param("companyId") Long companyId, @Param("hours") Integer hoursBefore, @Param("excludeId") Long excludeId);

    @Query("SELECT COUNT(r) FROM NotificationReminderConfig r WHERE r.company.id = :companyId")
    int countByCompanyId(@Param("companyId") Long companyId);

    @Query("SELECT COALESCE(MAX(r.hoursBefore), 24) FROM NotificationReminderConfig r WHERE r.isEnabled = true")
    int findMaxHoursBeforeEnabled();
}
