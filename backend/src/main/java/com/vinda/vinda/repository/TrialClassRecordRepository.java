package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.TrialClassRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface TrialClassRecordRepository extends JpaRepository<TrialClassRecord, Long> {

    /** Verifica si el cliente ya usó su clase de prueba este año para un servicio. */
    @Query("SELECT COUNT(tcr) > 0 FROM TrialClassRecord tcr WHERE tcr.client.id = :clientId " +
           "AND tcr.company.id = :companyId AND tcr.service.id = :serviceId " +
           "AND YEAR(tcr.usedAt) = :year")
    boolean hasUsedTrialThisYear(
            @Param("clientId") Long clientId,
            @Param("companyId") Long companyId,
            @Param("serviceId") Long serviceId,
            @Param("year") int year);
}
