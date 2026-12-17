package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.AppointmentClient;
import com.vinda.vinda.model.entity.ClientProfile;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Repositorio para la entidad AppointmentClient.
 * 
 * Queries principales:
 * - Clientes de un appointment (turnos grupales)
 * - Appointments de un cliente (agenda del cliente)
 * - Verificar si cliente ya está en appointment
 * - Contar participantes de un appointment
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Repository
public interface AppointmentClientRepository extends JpaRepository<AppointmentClient, Long> {

    /**
     * Encuentra todos los clientes de un appointment.
     * Usado para mostrar lista de participantes en turnos grupales.
     */
    List<AppointmentClient> findByAppointment(Appointment appointment);

    /**
     * Encuentra todos los clientes de un appointment por ID.
     */
    @Query("SELECT ac FROM AppointmentClient ac WHERE ac.appointment.id = :appointmentId")
    List<AppointmentClient> findByAppointmentId(@Param("appointmentId") Long appointmentId);

    /**
     * Encuentra todos los appointments de un cliente.
     * Reemplaza el query anterior que usaba appointments.client_id.
     */
    List<AppointmentClient> findByClient(ClientProfile client);

    /**
     * Encuentra todos los appointments de un cliente por ID.
     */
    @Query("SELECT ac FROM AppointmentClient ac WHERE ac.client.id = :clientId")
    List<AppointmentClient> findByClientId(@Param("clientId") Long clientId);

    /**
     * Encuentra appointments de un cliente en un rango de fechas.
     * Query crítico para mostrar agenda del cliente.
     * 
     * @param client Cliente
     * @param startDate Fecha inicio
     * @param endDate Fecha fin
     * @return Lista de AppointmentClient
     */
    @Query("SELECT ac FROM AppointmentClient ac " +
           "WHERE ac.client = :client " +
           "AND ac.appointment.date >= :startDate " +
           "AND ac.appointment.date <= :endDate " +
           "AND ac.appointment.isActive = TRUE " +
           "ORDER BY ac.appointment.date, ac.appointment.startTime")
    List<AppointmentClient> findByClientAndDateRange(@Param("client") ClientProfile client,
                                                      @Param("startDate") LocalDate startDate,
                                                      @Param("endDate") LocalDate endDate);

    /**
     * Verifica si un cliente ya está en un appointment.
     * Útil para evitar duplicados al agregar cliente.
     * 
     * @param appointment Appointment
     * @param client Cliente
     * @return TRUE si el cliente ya está registrado
     */
    boolean existsByAppointmentAndClient(Appointment appointment, ClientProfile client);

    /**
     * Verifica si un cliente ya está en un appointment por IDs.
     */
    @Query("SELECT COUNT(ac) > 0 FROM AppointmentClient ac " +
           "WHERE ac.appointment.id = :appointmentId AND ac.client.id = :clientId")
    boolean existsByAppointmentIdAndClientId(@Param("appointmentId") Long appointmentId,
                                              @Param("clientId") Long clientId);

    /**
     * Cuenta cuántos clientes hay en un appointment.
     * Usado para validar capacidad antes de agregar más clientes.
     * 
     * @param appointment Appointment
     * @return Cantidad de clientes
     */
    long countByAppointment(Appointment appointment);

    /**
     * Cuenta cuántos clientes hay en un appointment por ID.
     */
    @Query("SELECT COUNT(ac) FROM AppointmentClient ac WHERE ac.appointment.id = :appointmentId")
    long countByAppointmentId(@Param("appointmentId") Long appointmentId);

    /**
     * Encuentra un registro específico de cliente en appointment.
     * Usado para eliminar cliente de turno grupal.
     */
    Optional<AppointmentClient> findByAppointmentAndClient(Appointment appointment, ClientProfile client);

    /**
     * Encuentra un registro específico de cliente en appointment por IDs.
     */
    @Query("SELECT ac FROM AppointmentClient ac " +
           "WHERE ac.appointment.id = :appointmentId AND ac.client.id = :clientId")
    AppointmentClient findByAppointmentIdAndClientId(@Param("appointmentId") Long appointmentId,
                                                      @Param("clientId") Long clientId);

    /**
     * Elimina TODOS los clientes de un appointment.
     * Usado al cancelar un turno para limpiar la tabla de join.
     */
    @Modifying
    @Query("DELETE FROM AppointmentClient ac WHERE ac.appointment.id = :appointmentId")
    void deleteByAppointmentId(@Param("appointmentId") Long appointmentId);

    /**
     * Elimina un cliente de un appointment.
     * Útil para cancelar participación en turno grupal.
     */
    void deleteByAppointmentAndClient(Appointment appointment, ClientProfile client);

    /**
     * Elimina un cliente de un appointment por IDs.
     * Requires companyId to prevent cross-tenant deletion (TENANT-GAP-091).
     */
    @Modifying
    @Query("DELETE FROM AppointmentClient ac " +
           "WHERE ac.appointment.id = :appointmentId AND ac.client.id = :clientId " +
           "AND ac.appointment.company.id = :companyId")
    void deleteByAppointmentIdAndClientId(@Param("appointmentId") Long appointmentId,
                                           @Param("clientId") Long clientId,
                                           @Param("companyId") Long companyId);

    /**
     * Encuentra los últimos N appointments de un cliente.
     * Útil para mostrar historial reciente.
     * 
     * @param client Cliente
     * @param limit Cantidad de resultados
     * @return Lista de AppointmentClient ordenados por fecha descendente
     */
    @Query("SELECT ac FROM AppointmentClient ac " +
           "WHERE ac.client = :client " +
           "AND ac.appointment.isActive = TRUE " +
           "ORDER BY ac.appointment.date DESC, ac.appointment.startTime DESC")
    List<AppointmentClient> findRecentByClient(@Param("client") ClientProfile client, 
                                                Pageable pageable);

    /**
     * Cuenta appointments de un cliente en una empresa específica.
     * Útil para estadísticas y verificar si es cliente nuevo.
     * 
     * @param clientId ID del cliente
     * @param companyId ID de la empresa
     * @return Cantidad de appointments
     */
    @Query("SELECT COUNT(ac) FROM AppointmentClient ac " +
           "WHERE ac.client.id = :clientId " +
           "AND ac.appointment.company.id = :companyId " +
           "AND ac.appointment.isActive = TRUE")
    long countByClientIdAndCompanyId(@Param("clientId") Long clientId,
                                      @Param("companyId") Long companyId);

    @Query("SELECT ac FROM AppointmentClient ac WHERE ac.client.id = :clientId AND ac.paymentMethod = :paymentMethod")
    List<AppointmentClient> findByClientIdAndPaymentMethod(
            @Param("clientId") Long clientId,
            @Param("paymentMethod") com.vinda.vinda.model.enums.PaymentMethod paymentMethod);

    /**
     * Batch check which appointmentIds a client is already enrolled in.
     * Used in autoBookSessions() to avoid N+1 (one query per slot → one query total).
     */
    @Query("SELECT ac.appointment.id FROM AppointmentClient ac WHERE ac.client.id = :clientId AND ac.appointment.id IN :appointmentIds")
    java.util.Set<Long> findAppointmentIdsByClientIdAndAppointmentIdIn(
            @Param("clientId") Long clientId,
            @Param("appointmentIds") java.util.Collection<Long> appointmentIds);

    /**
     * Future fixed-class participations for a client, scoped by company to enforce tenant isolation.
     * Used in cancelFutureSessions() — avoids loading all-time history.
     */
    @Query("SELECT ac FROM AppointmentClient ac " +
           "WHERE ac.client.id = :clientId " +
           "AND ac.paymentMethod = :paymentMethod " +
           "AND ac.appointment.date > :today " +
           "AND ac.appointment.company.id = :companyId")
    List<AppointmentClient> findFutureByClientIdAndPaymentMethodAndCompanyId(
            @Param("clientId") Long clientId,
            @Param("paymentMethod") com.vinda.vinda.model.enums.PaymentMethod paymentMethod,
            @Param("today") java.time.LocalDate today,
            @Param("companyId") Long companyId);
}

