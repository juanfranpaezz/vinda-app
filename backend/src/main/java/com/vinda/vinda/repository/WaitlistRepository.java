package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Waitlist;
import com.vinda.vinda.model.entity.Waitlist.WaitlistType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface WaitlistRepository extends JpaRepository<Waitlist, Long> {

    /**
     * Waitlists activas de un servicio para un profesional específico, orden FIFO.
     * Usadas cuando se libera un cupo de ese profesional.
     */
    @Query("SELECT w FROM Waitlist w " +
           "WHERE w.service.id = :serviceId " +
           "AND w.professional.id = :professionalId " +
           "AND w.isActive = true " +
           "AND w.notifiedAt IS NULL " +
           "ORDER BY w.createdAt ASC")
    List<Waitlist> findActiveByServiceAndProfessional(
            @Param("serviceId") Long serviceId,
            @Param("professionalId") Long professionalId);

    /**
     * Waitlists activas de un servicio sin profesional preferido especificado, orden FIFO.
     */
    @Query("SELECT w FROM Waitlist w " +
           "WHERE w.service.id = :serviceId " +
           "AND w.professional IS NULL " +
           "AND w.isActive = true " +
           "AND w.notifiedAt IS NULL " +
           "ORDER BY w.createdAt ASC")
    List<Waitlist> findActiveByServiceNoProfessional(@Param("serviceId") Long serviceId);

    /**
     * Waitlists tipo CANCELLATION activas con fecha deseada posterior al turno liberado.
     * Significa que el turno liberado cae DENTRO de la ventana que busca el cliente.
     */
    @Query("SELECT w FROM Waitlist w " +
           "WHERE w.service.id = :serviceId " +
           "AND w.waitlistType = :type " +
           "AND w.isActive = true " +
           "AND w.notifiedAt IS NULL " +
           "AND (w.desiredDateBefore IS NULL OR w.desiredDateBefore > :appointmentDateTime) " +
           "ORDER BY w.createdAt ASC")
    List<Waitlist> findCancellationWaitlists(
            @Param("serviceId") Long serviceId,
            @Param("type") WaitlistType type,
            @Param("appointmentDateTime") LocalDateTime appointmentDateTime);

    /**
     * Igual que findCancellationWaitlists pero además filtra por profesional:
     * solo entradas que no tienen preferencia (professional IS NULL) o que prefieren este profesional.
     * Si slotProfessionalId es null, no se aplica filtro de profesional.
     */
    @Query("SELECT w FROM Waitlist w " +
           "WHERE w.service.id = :serviceId " +
           "AND w.waitlistType = :type " +
           "AND w.isActive = true " +
           "AND w.notifiedAt IS NULL " +
           "AND (w.desiredDateBefore IS NULL OR w.desiredDateBefore > :appointmentDateTime) " +
           "AND (:slotProfessionalId IS NULL OR w.professional IS NULL OR w.professional.id = :slotProfessionalId) " +
           "ORDER BY w.createdAt ASC")
    List<Waitlist> findCancellationWaitlistsForSlot(
            @Param("serviceId") Long serviceId,
            @Param("type") WaitlistType type,
            @Param("appointmentDateTime") LocalDateTime appointmentDateTime,
            @Param("slotProfessionalId") Long slotProfessionalId);

    /**
     * Waitlists activas de un usuario, más recientes primero.
     */
    @Query("SELECT w FROM Waitlist w WHERE w.user.id = :userId AND w.isActive = true ORDER BY w.createdAt DESC")
    List<Waitlist> findActiveByUserId(@Param("userId") Long userId);

    /**
     * Verifica si un usuario ya está en waitlist activa para ese servicio.
     */
    @Query("SELECT COUNT(w) > 0 FROM Waitlist w " +
           "WHERE w.user.id = :userId AND w.service.id = :serviceId AND w.isActive = true")
    boolean existsActiveByUserAndService(
            @Param("userId") Long userId,
            @Param("serviceId") Long serviceId);

    /**
     * Entradas con notificación enviada hace más de 24 horas (timeout expirado).
     * Para el cron que pasa al siguiente en la cola.
     */
    @Query("SELECT w FROM Waitlist w " +
           "WHERE w.isActive = true " +
           "AND w.notifiedAt IS NOT NULL " +
           "AND w.notifiedAt < :cutoff")
    List<Waitlist> findExpiredOffers(@Param("cutoff") LocalDateTime cutoff);

    /** Desactiva masivamente entradas antiguas ya procesadas (cleanup). */
    @Modifying
    @Query("UPDATE Waitlist w SET w.isActive = false " +
           "WHERE w.isActive = true AND w.createdAt < :cutoff")
    int deactivateOlderThan(@Param("cutoff") LocalDateTime cutoff);

    /** Entradas activas de una empresa, ordenadas por fecha de creación (Fase 6E — panel dueño). */
    @Query("SELECT w FROM Waitlist w WHERE w.company.id = :companyId AND w.isActive = true ORDER BY w.createdAt ASC")
    List<Waitlist> findByCompanyIdAndIsActiveTrueOrderByCreatedAtAsc(@Param("companyId") Long companyId);
}
