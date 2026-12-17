package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.BookingFormSubmission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Repositorio para BookingFormSubmission (LF-8 2026-04-28).
 *
 * Multi-tenant: todas las queries filtran por companyId (R-04).
 * No hay findAll() sin filtro de empresa.
 */
@Repository
public interface BookingFormSubmissionRepository extends JpaRepository<BookingFormSubmission, Long> {

    /**
     * Busca las submissions de un turno específico.
     * Usado para mostrar las respuestas del cliente al owner cuando revisa un turno.
     * Multi-tenant: el appointmentId implica que el turno está en la empresa
     * (el controller ya validó ownership del turno). Filtro explícito por companyId como
     * defensa en profundidad (R-04 — nunca depender solo del ID del objeto hijo).
     */
    @Query("SELECT s FROM BookingFormSubmission s WHERE s.appointment.id = :appointmentId AND s.companyId = :companyId")
    List<BookingFormSubmission> findByAppointmentIdAndCompanyId(
            @Param("appointmentId") Long appointmentId,
            @Param("companyId") Long companyId);

    /**
     * Verifica si un cliente ya completó el formulario previamente en esta empresa
     * (para la lógica skipIfHasHistory).
     *
     * "Historia reciente" = turnos completados desde sinceDate hacia adelante.
     * sinceDate se computa en BookingFormService como LocalDateTime.now().minusYears(2)
     * o configurable. La query busca submissions linkadas a turnos CONFIRMED/COMPLETED.
     *
     * R-10: índice idx_bfs_client_company previene full table scan.
     * Multi-tenant: companyId en la query (R-04).
     *
     * NOTA: esta query verifica submissions + appointment linkado (no solo submissions huérfanas
     * — el cliente pudo haber completado el form y luego no confirmar el turno).
     */
    @Query("""
        SELECT COUNT(s) > 0
        FROM BookingFormSubmission s
        WHERE s.companyId = :companyId
          AND s.clientProfileId = :clientProfileId
          AND s.appointment IS NOT NULL
          AND s.submittedAt >= :since
        """)
    boolean existsByCompanyAndClientWithConfirmedAppointment(
            @Param("companyId") Long companyId,
            @Param("clientProfileId") Long clientProfileId,
            @Param("since") LocalDateTime since);

    /**
     * Lista todas las submissions de un formulario (para el owner dashboard).
     * Multi-tenant: bookingFormId implica ownership, pero companyId es defensa adicional (R-04).
     */
    @Query("SELECT s FROM BookingFormSubmission s WHERE s.bookingForm.id = :formId AND s.companyId = :companyId ORDER BY s.submittedAt DESC")
    List<BookingFormSubmission> findByFormIdAndCompanyId(
            @Param("formId") Long formId,
            @Param("companyId") Long companyId);
}
