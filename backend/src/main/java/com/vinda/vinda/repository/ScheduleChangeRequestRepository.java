package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ScheduleChangeRequest;
import com.vinda.vinda.model.enums.ScheduleChangeStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Repositorio para solicitudes de cambio de horario (Owner → Professional).
 */
@Repository
public interface ScheduleChangeRequestRepository extends JpaRepository<ScheduleChangeRequest, Long> {

    /**
     * Busca solicitudes de un profesional con un estado específico.
     */
    @Query("SELECT scr FROM ScheduleChangeRequest scr " +
           "WHERE scr.professional.id = :professionalId " +
           "AND scr.status = :status " +
           "ORDER BY scr.createdAt DESC")
    List<ScheduleChangeRequest> findByProfessionalIdAndStatus(
        @Param("professionalId") Long professionalId,
        @Param("status") ScheduleChangeStatus status
    );

    /**
     * Busca todas las solicitudes de un profesional.
     */
    @Query("SELECT scr FROM ScheduleChangeRequest scr " +
           "WHERE scr.professional.id = :professionalId " +
           "ORDER BY scr.createdAt DESC")
    List<ScheduleChangeRequest> findByProfessionalId(@Param("professionalId") Long professionalId);

    /**
     * Busca solicitudes pendientes de una empresa.
     */
    @Query("SELECT scr FROM ScheduleChangeRequest scr " +
           "WHERE scr.company.id = :companyId " +
           "AND scr.status = 'PENDING' " +
           "ORDER BY scr.createdAt DESC")
    List<ScheduleChangeRequest> findPendingByCompanyId(@Param("companyId") Long companyId);

    /**
     * Busca solicitudes pendientes que han expirado.
     */
    @Query("SELECT scr FROM ScheduleChangeRequest scr " +
           "WHERE scr.status = 'PENDING' " +
           "AND scr.expiresAt IS NOT NULL " +
           "AND scr.expiresAt < :now")
    List<ScheduleChangeRequest> findExpiredPendingRequests(@Param("now") LocalDateTime now);

    /**
     * Cuenta solicitudes pendientes de un profesional.
     */
    @Query("SELECT COUNT(scr) FROM ScheduleChangeRequest scr " +
           "WHERE scr.professional.id = :professionalId " +
           "AND scr.status = 'PENDING'")
    long countPendingByProfessionalId(@Param("professionalId") Long professionalId);

    /**
     * Cuenta solicitudes pendientes de una empresa.
     */
    @Query("SELECT COUNT(scr) FROM ScheduleChangeRequest scr " +
           "WHERE scr.company.id = :companyId " +
           "AND scr.status = 'PENDING'")
    long countPendingByCompanyId(@Param("companyId") Long companyId);
}

