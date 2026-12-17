package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.AppointmentReminderSent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * NOTA: Spring Data JPA interpreta "Before" como keyword de comparación (< value),
 * por eso el método con "hoursBefore" usa @Query explícita.
 */
@Repository
public interface AppointmentReminderSentRepository extends JpaRepository<AppointmentReminderSent, Long> {

    /** Verifica si ya se envió este recordatorio a este usuario para este turno. */
    @Query("SELECT COUNT(r) > 0 FROM AppointmentReminderSent r " +
           "WHERE r.appointmentId = :appointmentId " +
           "AND r.hoursBefore = :hours " +
           "AND r.recipientId = :recipientId")
    boolean existsByAppointmentIdAndHoursBeforeAndRecipientId(
            @Param("appointmentId") Long appointmentId,
            @Param("hours")         Integer hoursBefore,
            @Param("recipientId")   Long recipientId);

    /** Limpieza: elimina registros de turnos anteriores a una fecha (job semanal). */
    @Modifying
    @Query("DELETE FROM AppointmentReminderSent r WHERE r.sentAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") java.time.LocalDateTime cutoff);

    /**
     * B6 F-02 fix (2026-04-25): orphan reminder cleanup.
     *
     * appointment_id is intentionally a Long without FK (see entity comment
     * "sin FK para no acoplar el cascade"). When an Appointment is hard-deleted
     * (e.g. unbooked AVAILABLE slots removed by GenerationService.deleteAllById),
     * its reminder rows become orphans pointing at a non-existent appointment_id.
     *
     * Functionally harmless (dedupe lookup just stops finding matches), but causes
     * storage bloat and breaks analytics correlations. Run weekly alongside
     * deleteOlderThan to keep the table clean.
     *
     * @return number of orphan rows deleted
     */
    @Modifying
    @Query("DELETE FROM AppointmentReminderSent r " +
           "WHERE r.appointmentId NOT IN (SELECT a.id FROM Appointment a)")
    int deleteOrphanedByAppointment();

    /**
     * Lista los registros de recordatorio enviados entre dos fechas,
     * filtrando solo los que corresponden a turnos de una empresa específica.
     *
     * Se hace JOIN con Appointment para asegurar el filtro multi-tenant.
     * Solo se devuelven recordatorios cuyo turno pertenece a companyId.
     */
    @Query("SELECT r FROM AppointmentReminderSent r " +
           "JOIN Appointment a ON a.id = r.appointmentId " +
           "WHERE a.company.id = :companyId " +
           "AND r.sentAt >= :from AND r.sentAt < :to " +
           "ORDER BY r.sentAt DESC")
    java.util.List<AppointmentReminderSent> findByCompanyAndSentAtBetween(
            @Param("companyId") Long companyId,
            @Param("from")      java.time.LocalDateTime from,
            @Param("to")        java.time.LocalDateTime to);
}
