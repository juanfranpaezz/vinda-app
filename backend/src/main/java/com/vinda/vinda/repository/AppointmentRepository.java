package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.enums.AppointmentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.transaction.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface AppointmentRepository extends JpaRepository<Appointment, Long> {
    
    /**
     * Find appointment by ID with relations loaded to avoid N+1 queries.
     * Soporta turnos sin sala asignada (professional_id o room_id nullable).
     *
     * FIX L-01 (Agent C2 2026-05-22): @EntityGraph extendido a professional, professional.userAccount
     * y company.owner. Sin esto, AppointmentEventListener.handleAppointmentCreated (líneas 129-167) y
     * los handlers de reschedule/cancel acceden a apt.getProfessional().getUserAccount() y
     * apt.getCompany().getOwner() en un @Async thread con Hibernate Session cerrada → LazyInitException
     * para cualquier appointment con professional asignado (todos los del flujo Laura V1.0).
     * Performance impact: ~7 columnas extra por query (LEFT JOIN FETCH), aceptable porque findById
     * se usa una sola vez por appointment, no en queries de lista.
     */
    @EntityGraph(attributePaths = {"company", "company.owner", "branch", "room", "professional", "professional.userAccount"})
    @Query("SELECT a FROM Appointment a WHERE a.id = :id " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE)")
    Optional<Appointment> findById(@Param("id") Long id);

    /**
     * Find appointment by ID with a PESSIMISTIC_WRITE lock.
     * Usar en operaciones de reserva (joinAppointment) para prevenir double-booking.
     * El lock de fila garantiza que la verificación de capacidad y la inserción son atómicas.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Appointment a LEFT JOIN a.room r WHERE a.id = :id " +
           "AND (r IS NULL OR r.isActive = TRUE)")
    Optional<Appointment> findByIdForUpdate(@Param("id") Long id);
    
    /**
     * Find appointment by ID and Company (multi-tenant security).
     * Previene data leakage entre empresas.
     * Soporta turnos sin sala asignada (room nullable).
     * 
     * @param id Appointment ID
     * @param company Company del usuario autenticado
     * @return Optional<Appointment> si pertenece a la company
     */
    @EntityGraph(attributePaths = {"company", "branch", "room", "professional", "service"})
    @Query("SELECT a FROM Appointment a WHERE a.id = :id " +
           "AND a.company = :company " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE)")
    Optional<Appointment> findByIdAndCompany(@Param("id") Long id, 
                                             @Param("company") com.vinda.vinda.model.entity.Company company);
    
    // ================== QUERIES BÁSICAS V12+ (DESCOMENTADO) ====================
    // ✅ V12+: Estos métodos SÍ funcionan porque appointment.professional_id y appointment.client_id
    // son FKs directos (ya no se usa appointment_participants)
    
    /**
     * Busca todos los appointments de un profesional.
     * Soporta turnos sin sala asignada (room nullable).
     */
    @EntityGraph(attributePaths = {"professional", "client", "company", "branch", "room", "service"})
    @Query("SELECT a FROM Appointment a WHERE a.professional = :professional " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE)")
    List<Appointment> findByProfessional(@Param("professional") ProfessionalProfile professional);
    
    /**
     * Busca todos los appointments de un cliente.
     * Soporta turnos sin sala asignada (room nullable).
     */
    @EntityGraph(attributePaths = {"professional", "client", "company", "branch", "room", "service"})
    @Query("SELECT a FROM Appointment a WHERE a.client = :client " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE)")
    List<Appointment> findByClient(@Param("client") ClientProfile client);
    
    /**
     * Busca appointments donde participan ambos (profesional y cliente).
     * Soporta turnos sin sala asignada (room nullable).
     */
    @EntityGraph(attributePaths = {"professional", "client", "company", "branch", "room", "service"})
    @Query("SELECT a FROM Appointment a WHERE a.professional = :professional " +
           "AND a.client = :client " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE)")
    List<Appointment> findByProfessionalAndClient(
        @Param("professional") ProfessionalProfile professional, 
        @Param("client") ClientProfile client
    );
    
    // ==================== QUERIES OPTIMIZADAS (V12) ====================
    @EntityGraph(attributePaths = {"company", "branch", "room"})
    @Query("SELECT a FROM Appointment a WHERE a.company = :company " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByCompanyAndStartAtBetween(
        @Param("company") com.vinda.vinda.model.entity.Company company,
        @Param("startDate") LocalDate start,
        @Param("endDate") LocalDate end
    );

    /**
     * Encuentra turnos por sala en un rango de fechas.
     * Con EntityGraph para cargar room y branch (evita N+1 queries)
     * Filtra por salas activas (soft delete de salas).
     */
    @EntityGraph(attributePaths = {"professional", "company", "branch", "room", "room.branch", "service", "client"})
    @Query("SELECT a FROM Appointment a WHERE a.room.id = :roomId " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.status NOT IN ('CANCELLED') " +
           "AND a.room.isActive = TRUE")
    List<Appointment> findByRoomIdAndDateRange(
            @Param("roomId") Long roomId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );
    
    /**
     * Encuentra appointments por sala, batchId y status.
     * Usado para eliminar lotes de turnos disponibles.
     * ⚠️ IMPORTANTE: NO filtra por a.room.isActive porque se usa para eliminar appointments
     * incluso cuando la sala ya está inactiva.
     */
    @Query("SELECT a FROM Appointment a WHERE a.room = :room " +
           "AND a.batch.id = :batchId " +
           "AND a.status = :status")
    List<Appointment> findByRoomAndBatchIdAndStatus(
            @Param("room") com.vinda.vinda.model.entity.Room room,
            @Param("batchId") String batchId,
            @Param("status") AppointmentStatus status
    );
    
    /**
     * Encuentra appointments disponibles de una sala en un rango de fechas.
     * ✅ FIX ERROR #17: También incluye CONFIRMED con capacidad disponible.
     * Filtra por salas activas (soft delete de salas).
     */
    @Query("SELECT a FROM Appointment a WHERE a.room.id = :roomId " +
           "AND (a.status = 'AVAILABLE' OR (a.status = 'CONFIRMED' AND a.currentParticipants < a.maxCapacity)) " +
           "AND a.date >= :startDate AND a.date < :endDate " +
           "AND a.room.isActive = TRUE " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findAvailableByRoomAndDateRange(
            @Param("roomId") Long roomId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );
    
    /**
     * Encuentra appointments por sala en un rango de fechas.
     * Filtra por salas activas (soft delete de salas).
     */
    @Query("SELECT a FROM Appointment a WHERE a.room = :room " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.room.isActive = TRUE " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByRoomAndStartAtBetween(
            @Param("room") com.vinda.vinda.model.entity.Room room,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );
    
    /**
     * Encuentra appointments de un profesional en un rango de fechas.
     * Filtra por salas activas (soft delete de salas).
     */
    @Query("SELECT a FROM Appointment a WHERE a.professional = :professional " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByProfessionalAndStartAtBetween(
            @Param("professional") ProfessionalProfile professional,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );
    
    // ==================== NUEVAS QUERIES OPTIMIZADAS (V12) ====================
    
    /**
     * Encuentra appointments de un profesional por fecha (query optimizada).
     * Usa índice idx_appointment_prof_date para performance.
     * Filtra por salas activas (soft delete de salas).
     * 
     * @param professional Profesional
     * @param date Fecha específica
     * @return Lista de appointments ordenados por hora de inicio
     */
    @Query("SELECT a FROM Appointment a WHERE a.professional = :professional " +
           "AND a.date = :date " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.startTime")
    List<Appointment> findByProfessionalAndDate(
            @Param("professional") ProfessionalProfile professional,
            @Param("date") java.time.LocalDate date
    );
    
    /**
     * Encuentra appointments de un profesional en un rango de fechas (query optimizada).
     * Usa índice idx_appointment_prof_date.
     * 
     * @param professional Profesional
     * @param startDate Fecha de inicio (inclusivo)
     * @param endDate Fecha de fin (inclusivo)
     * @return Lista de appointments ordenados por fecha y hora
     */
    @Query("SELECT a FROM Appointment a WHERE a.professional = :professional " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByProfessionalAndDateBetween(
            @Param("professional") ProfessionalProfile professional,
            @Param("startDate") java.time.LocalDate startDate,
            @Param("endDate") java.time.LocalDate endDate
    );
    
    /**
     * Encuentra appointments de un profesional en un rango de fechas con un status específico.
     * Permite filtrar por AVAILABLE, CONFIRMED, PENDING, etc.
     * Filtra por salas activas (soft delete de salas).
     * 
     * @param professional Profesional
     * @param startDate Fecha inicio (inclusive)
     * @param endDate Fecha fin (inclusive)
     * @param status Estado del appointment
     * @return Lista de appointments
     */
    @Query("SELECT a FROM Appointment a WHERE a.professional = :professional " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.status = :status " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByProfessionalAndDateBetweenAndStatus(
            @Param("professional") ProfessionalProfile professional,
            @Param("startDate") java.time.LocalDate startDate,
            @Param("endDate") java.time.LocalDate endDate,
            @Param("status") AppointmentStatus status
    );
    
    /**
     * Encuentra appointments DISPONIBLES de un profesional en un rango de fechas.
     * Útil para mostrar slots disponibles del profesional.
     * 
     * @param professional Profesional
     * @param startDate Fecha de inicio
     * @param endDate Fecha de fin
     * @return Lista de appointments disponibles
     */
    @Query("SELECT a FROM Appointment a WHERE a.professional = :professional " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.status = 'AVAILABLE' " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findAvailableByProfessionalAndDateBetween(
            @Param("professional") ProfessionalProfile professional,
            @Param("startDate") java.time.LocalDate startDate,
            @Param("endDate") java.time.LocalDate endDate
    );
    
    /**
     * Encuentra appointments RESERVADOS de un profesional en un rango de fechas.
     * Útil para mostrar agenda del profesional.
     * 
     * @param professional Profesional
     * @param startDate Fecha de inicio
     * @param endDate Fecha de fin
     * @return Lista de appointments reservados
     */
    @Query("SELECT a FROM Appointment a WHERE a.professional = :professional " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.status IN ('CONFIRMED', 'PENDING', 'IN_PROGRESS') " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findBookedByProfessionalAndDateBetween(
            @Param("professional") ProfessionalProfile professional,
            @Param("startDate") java.time.LocalDate startDate,
            @Param("endDate") java.time.LocalDate endDate
    );
    
    // ==================== QUERIES FILTRADAS POR EMPRESA (V1.0) ====================
    
    /**
     * Encuentra appointments de un profesional en una empresa específica y rango de fechas.
     * Query crítico para multi-tenant - filtra por empresa.
     * V14: Con EntityGraph para cargar room y branch (evita N+1 queries)
     * 
     * @param professional Profesional
     * @param company Empresa
     * @param startDate Fecha de inicio
     * @param endDate Fecha de fin
     * @return Lista de appointments
     */
    @EntityGraph(attributePaths = {"professional", "company", "branch", "room", "room.branch", "service", "client"})
    @Query("SELECT a FROM Appointment a WHERE a.professional = :professional " +
           "AND a.company = :company " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByProfessionalAndCompanyAndDateBetween(
            @Param("professional") ProfessionalProfile professional,
            @Param("company") com.vinda.vinda.model.entity.Company company,
            @Param("startDate") java.time.LocalDate startDate,
            @Param("endDate") java.time.LocalDate endDate
    );
    
    /**
     * Encuentra appointments de un profesional en una empresa con status específico.
     * 
     * @param professional Profesional
     * @param company Empresa
     * @param startDate Fecha de inicio
     * @param endDate Fecha de fin
     * @param status Estado
     * @return Lista de appointments
     */
    @Query("SELECT a FROM Appointment a WHERE a.professional = :professional " +
           "AND a.company = :company " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.status = :status " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByProfessionalAndCompanyAndDateBetweenAndStatus(
            @Param("professional") ProfessionalProfile professional,
            @Param("company") com.vinda.vinda.model.entity.Company company,
            @Param("startDate") java.time.LocalDate startDate,
            @Param("endDate") java.time.LocalDate endDate,
            @Param("status") AppointmentStatus status
    );
    
    /**
     * Encuentra appointments de un cliente en un rango de fechas (query optimizada).
     * Usa índice idx_appointment_client_date.
     *
     * R-PERF-02: @EntityGraph eliminates up to 7 lazy SELECTs per appointment in
     * AppointmentMapper.toDTO() (professional, company, branch, room, service,
     * appointmentClients, appointmentClients.client). Without this, GET /api/client/appointments
     * with 30 results fires up to 270 extra queries (N+1-B + SS-2 combined).
     *
     * @param client Cliente
     * @param startDate Fecha de inicio
     * @param endDate Fecha de fin
     * @return Lista de appointments del cliente
     */
    @EntityGraph(attributePaths = {
            "professional",
            "company",
            "branch",
            "room",
            "service",
            "appointmentClients",
            "appointmentClients.client"
    })
    @Query("SELECT a FROM Appointment a WHERE a.client = :client " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByClientAndDateBetween(
            @Param("client") ClientProfile client,
            @Param("startDate") java.time.LocalDate startDate,
            @Param("endDate") java.time.LocalDate endDate
    );

    /**
     * Appointments de un cliente en un rango de fechas, sin filtrar por sala.
     * Usado para consultar el calendario de un familiar con cuenta VINDA
     * (incluye turnos sin sala asignada).
     */
    @Query("SELECT a FROM Appointment a WHERE a.client = :client " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.status <> 'AVAILABLE' " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByClientAndDateBetweenAllRooms(
            @Param("client") ClientProfile client,
            @Param("startDate") java.time.LocalDate startDate,
            @Param("endDate") java.time.LocalDate endDate
    );
    
    /*
     * DEPRECATED: Este método usa la tabla participants que no existe en el modelo actual.
     * TODO: Migrar a AppointmentParticipantRepository
     * 
     * Obtiene todos los turnos de un profesional en un rango de fechas.
     * 
     * @param professionalId ID del profesional
     * @param startDate Fecha de inicio
     * @param endDate Fecha de fin
     * @return Lista de turnos
     */
    /*
    @EntityGraph(attributePaths = {"company", "branch", "room"})
    @Query("SELECT a FROM Appointment a JOIN a.participants p " +
           "WHERE p.professional.id = :professionalId AND p.isPrimaryProfessional = true " +
           "AND DATE(a.date) BETWEEN :startDate AND :endDate ORDER BY a.date, a.startTime")
    List<Appointment> findByProfessionalAndDateRange(
        @Param("professionalId") Long professionalId,
        @Param("startDate") LocalDate startDate,
        @Param("endDate") LocalDate endDate
    );
    */
    
    /**
     * Busca todos los appointments de un batch específico.
     * NIVEL 2: Actualizado para normalización 3FN (batch es FK ahora)
     */
    @EntityGraph(attributePaths = {"professional", "client", "room", "company", "branch", "batch"})
    @Query("SELECT a FROM Appointment a WHERE a.batch.id = :batchId " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByBatchId(@Param("batchId") String batchId);
    
    /**
     * Busca appointments de un batch en una sala específica.
     * NIVEL 2: Actualizado para normalización 3FN (batch es FK ahora)
     */
    @EntityGraph(attributePaths = {"professional", "client", "room", "company", "branch", "batch"})
    @Query("SELECT a FROM Appointment a WHERE a.batch.id = :batchId " +
           "AND a.room.id = :roomId " +
           "AND a.room.isActive = TRUE " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByBatchIdAndRoomId(@Param("batchId") String batchId, @Param("roomId") Long roomId);
    
    // ==================== QUERIES PARA DISPONIBILIDAD PÚBLICA (V1.1) ====================
    
    /**
     * ✅ V20: Encuentra appointments DISPONIBLES (con capacidad) de un profesional.
     * Incluye:
     * - Appointments con status=AVAILABLE (vacíos)
     * - Appointments con status=CONFIRMED pero con capacidad disponible (turnos grupales parciales)
     * 
     * Usado por endpoints públicos de disponibilidad para clientes.
     */
    @Query("SELECT a FROM Appointment a WHERE a.professional.id = :professionalId " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND (" +
           "  (a.status = 'AVAILABLE') OR " +
           "  (a.status = 'CONFIRMED' AND a.currentParticipants < a.maxCapacity)" +
           ") " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findAvailableByProfessionalAndDateRange(
            @Param("professionalId") Long professionalId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );
    
    /**
     * ✅ V20: Encuentra appointments DISPONIBLES de un profesional en una sucursal específica.
     * Incluye turnos AVAILABLE y CONFIRMED con capacidad disponible.
     */
    @Query("SELECT a FROM Appointment a WHERE a.professional.id = :professionalId " +
           "AND a.room.branch.id = :branchId " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND (" +
           "  (a.status = 'AVAILABLE') OR " +
           "  (a.status = 'CONFIRMED' AND a.currentParticipants < a.maxCapacity)" +
           ") " +
           "AND a.room.isActive = TRUE " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findAvailableByProfessionalBranchAndDateRange(
            @Param("professionalId") Long professionalId,
            @Param("branchId") Long branchId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );
    
    // ==================== QUERIES PARA AI RECEPTIONIST ====================

    /**
     * AI Receptionist: finds AVAILABLE or group-CONFIRMED (with capacity) slots for a company
     * in a date range. Optionally filtered by serviceId.
     * Multi-tenant safe: always filters by companyId.
     */
    @Query("SELECT a FROM Appointment a WHERE a.company.id = :companyId " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND (" +
           "  (a.status = 'AVAILABLE') OR " +
           "  (a.status = 'CONFIRMED' AND a.currentParticipants < a.maxCapacity)" +
           ") " +
           "AND (:serviceId IS NULL OR a.service.id = :serviceId) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findAvailableByCompanyAndDateRange(
            @Param("companyId") Long companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("serviceId") Long serviceId
    );

    // ==================== QUERIES PARA ELIMINACIÓN DE SALAS/SUCURSALES ====================

    /**
     * Cuenta turnos guardados (no disponibles) de una sala.
     * Turnos guardados: CONFIRMED, PENDING, PENDING_APPROVAL, COMPLETED, NO_SHOW
     * Excluye: AVAILABLE, PENDING_PROFESSIONAL_APPROVAL, CANCELLED
     * Filtra por salas activas (soft delete de salas).
     */
    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.room.id = :roomId " +
           "AND a.status IN ('CONFIRMED', 'PENDING', 'PENDING_APPROVAL', 'COMPLETED', 'NO_SHOW') " +
           "AND a.room.isActive = TRUE")
    long countBookedAppointmentsByRoomId(@Param("roomId") Long roomId);
    
    /**
     * Cuenta turnos guardados (no disponibles) de todas las salas de una sucursal.
     * Filtra por salas activas (soft delete de salas).
     */
    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.room.branch.id = :branchId " +
           "AND a.status IN ('CONFIRMED', 'PENDING', 'PENDING_APPROVAL', 'COMPLETED', 'NO_SHOW') " +
           "AND a.room.isActive = TRUE")
    long countBookedAppointmentsByBranchId(@Param("branchId") Long branchId);
    
    /**
     * Encuentra todos los horarios disponibles (AVAILABLE, PENDING_PROFESSIONAL_APPROVAL) de una sala.
     * Usado para eliminación física en cascada.
     * ⚠️ IMPORTANTE: Esta query NO filtra por a.room.isActive porque se usa DURANTE la eliminación
     * de la sala, cuando todavía necesitamos encontrar los appointments antes de desactivar la sala.
     * Los appointments encontrados se eliminarán físicamente.
     */
    @EntityGraph(attributePaths = {"service", "professional"})
    @Query("SELECT a FROM Appointment a WHERE a.room.id = :roomId " +
           "AND a.status IN ('AVAILABLE', 'PENDING_PROFESSIONAL_APPROVAL')")
    List<Appointment> findAvailableAppointmentsByRoomId(@Param("roomId") Long roomId);
    
    /**
     * Encuentra todos los horarios disponibles de todas las salas de una sucursal.
     * Usado para eliminación física en cascada.
     * ⚠️ IMPORTANTE: Esta query NO filtra por a.room.isActive porque se usa DURANTE la eliminación
     * de la sucursal, cuando todavía necesitamos encontrar los appointments antes de desactivar las salas.
     * Los appointments encontrados se eliminarán físicamente.
     */
    @Query("SELECT a FROM Appointment a WHERE a.room.branch.id = :branchId " +
           "AND a.status IN ('AVAILABLE', 'PENDING_PROFESSIONAL_APPROVAL')")
    List<Appointment> findAvailableAppointmentsByBranchId(@Param("branchId") Long branchId);
    
    // ==================== QUERIES PARA GESTIÓN DE SERVICIOS DE PROFESIONALES (V18) ====================
    
    /**
     * ✅ V18: Encuentra appointments de un profesional con un servicio específico.
     * Usado al remover servicio de profesional.
     * 
     * @param professional Profesional
     * @param service Servicio
     * @return Lista de appointments
     */
    @Query("SELECT a FROM Appointment a WHERE a.professional = :professional " +
           "AND a.service = :service " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByProfessionalAndService(
            @Param("professional") ProfessionalProfile professional,
            @Param("service") com.vinda.vinda.model.entity.Service service
    );
    
    /**
     * ✅ V18: Encuentra appointments AVAILABLE de un profesional con un servicio específico.
     * Usado para eliminar turnos sin reservas.
     * 
     * @param professional Profesional
     * @param service Servicio
     * @return Lista de appointments disponibles
     */
    @Query("SELECT a FROM Appointment a WHERE a.professional = :professional " +
           "AND a.service = :service " +
           "AND a.status = 'AVAILABLE' " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findAvailableByProfessionalAndService(
            @Param("professional") ProfessionalProfile professional,
            @Param("service") com.vinda.vinda.model.entity.Service service
    );
    
    /**
     * ✅ V18: Encuentra appointments con reservas de un profesional con un servicio específico.
     * Usado para identificar turnos que no se pueden eliminar.
     * 
     * @param professional Profesional
     * @param service Servicio
     * @return Lista de appointments con reservas
     */
    @Query("SELECT a FROM Appointment a WHERE a.professional = :professional " +
           "AND a.service = :service " +
           "AND a.status IN ('CONFIRMED', 'PENDING', 'IN_PROGRESS') " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findReservedByProfessionalAndService(
            @Param("professional") ProfessionalProfile professional,
            @Param("service") com.vinda.vinda.model.entity.Service service
    );
    
    /**
     * ✅ V18: Encuentra appointments huérfanos (sin profesional pero con reservas).
     * Usado para gestión de turnos que necesitan reasignación.
     * 
     * @param company Empresa
     * @return Lista de appointments huérfanos
     */
    @Query("SELECT a FROM Appointment a WHERE a.company = :company " +
           "AND a.professional IS NULL " +
           "AND a.needsReassignment = TRUE " +
           "AND a.status IN ('CONFIRMED', 'PENDING', 'IN_PROGRESS') " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findOrphanedAppointments(
            @Param("company") com.vinda.vinda.model.entity.Company company
    );
    
    /**
     * ✅ V18: Encuentra appointments huérfanos por servicio.
     * 
     * @param service Servicio
     * @return Lista de appointments huérfanos de ese servicio
     */
    @Query("SELECT a FROM Appointment a WHERE a.service = :service " +
           "AND a.professional IS NULL " +
           "AND a.needsReassignment = TRUE " +
           "AND a.status IN ('CONFIRMED', 'PENDING', 'IN_PROGRESS') " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findOrphanedAppointmentsByService(
            @Param("service") com.vinda.vinda.model.entity.Service service
    );

    // ==================== QUERIES PARA TURNOS DE EMERGENCIA (V1.1) ====================

    /**
     * Encuentra todos los turnos de emergencia pendientes de aprobación de una empresa.
     * Usado por el panel del owner para gestionar aprobaciones.
     *
     * @param company Empresa
     * @return Lista de turnos EMERGENCY_PENDING ordenados por fecha
     */
    @EntityGraph(attributePaths = {"professional", "client", "company", "branch", "room", "service"})
    @Query("SELECT a FROM Appointment a WHERE a.company = :company " +
           "AND a.isEmergency = TRUE " +
           "AND a.status = 'EMERGENCY_PENDING' " +
           "AND (a.room IS NULL OR a.room.isActive = TRUE) " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findPendingEmergencyByCompany(
            @Param("company") com.vinda.vinda.model.entity.Company company);

    /**
     * Busca un appointment AVAILABLE que coincida con los criterios especificados.
     * ✅ FIX ERROR #3: También incluye appointments CONFIRMED con capacidad disponible (turnos grupales).
     * Usado para el flujo de reserva pública.
     * Si professionalId es null, busca cualquier professional disponible.
     * Si serviceId es null, busca sin filtrar por servicio.
     * 
     * @param serviceId ID del servicio (puede ser null)
     * @param branchId ID de la sucursal
     * @param professionalId ID del profesional (puede ser null)
     * @param date Fecha del turno
     * @param startTime Hora de inicio
     * @return Primer appointment que coincide, o null si no se encuentra
     */
    @Query("SELECT a FROM Appointment a WHERE " +
           "(:serviceId IS NULL OR (a.service IS NOT NULL AND a.service.id = :serviceId AND a.service.isActive = TRUE)) " +
           "AND a.room.branch.id = :branchId " +
           "AND a.room.branch.isActive = TRUE " +
           "AND (:professionalId IS NULL OR a.professional.id = :professionalId) " +
           "AND a.professional IS NOT NULL " +
           "AND a.needsReassignment = FALSE " +
           "AND a.date = :date " +
           "AND a.startTime = :startTime " +
           "AND (a.status = 'AVAILABLE' OR (a.status = 'CONFIRMED' AND a.currentParticipants < a.maxCapacity)) " +
           "AND a.room.isActive = TRUE " +
           "ORDER BY a.id")
    List<Appointment> findAvailableBySlot(
            @Param("serviceId") Long serviceId,
            @Param("branchId") Long branchId,
            @Param("professionalId") Long professionalId,
            @Param("date") java.time.LocalDate date,
            @Param("startTime") java.time.LocalTime startTime
    );

    /**
     * Variante para empresas de alquiler de espacios (minProfessionalsRequired=0).
     * Busca appointments donde professional IS NULL (sin profesional asignado).
     */
    @Query("SELECT a FROM Appointment a WHERE " +
           "(:serviceId IS NULL OR (a.service IS NOT NULL AND a.service.id = :serviceId AND a.service.isActive = TRUE)) " +
           "AND a.room.branch.id = :branchId " +
           "AND a.room.branch.isActive = TRUE " +
           "AND a.professional IS NULL " +
           "AND a.needsReassignment = FALSE " +
           "AND a.date = :date " +
           "AND a.startTime = :startTime " +
           "AND (a.status = 'AVAILABLE' OR (a.status = 'CONFIRMED' AND a.currentParticipants < a.maxCapacity)) " +
           "AND a.room.isActive = TRUE " +
           "ORDER BY a.id")
    List<Appointment> findAvailableBySlotNoProfessional(
            @Param("serviceId") Long serviceId,
            @Param("branchId") Long branchId,
            @Param("date") java.time.LocalDate date,
            @Param("startTime") java.time.LocalTime startTime
    );

    // ── Hijos / Familiares (V1.0 #8) ─────────────────────────────────────────

    /**
     * Busca todos los appointments reservados para un familiar específico.
     * Solo devuelve turnos que no estén AVAILABLE (ya reservados).
     *
     * @param familyMemberId ID del familiar
     * @param startDate      Fecha de inicio del rango
     * @param endDate        Fecha de fin del rango
     * @return Lista de appointments del familiar
     */
    @Query("SELECT a FROM Appointment a " +
           "WHERE a.bookedForFamilyMember.id = :familyMemberId " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.status <> 'AVAILABLE' " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByBookedForFamilyMemberAndDateBetween(
            @Param("familyMemberId") Long familyMemberId,
            @Param("startDate") java.time.LocalDate startDate,
            @Param("endDate") java.time.LocalDate endDate
    );

    /**
     * Turnos reservados por/para un usuario como cliente en un rango de fechas.
     * Usado para mostrar los turnos propios de un familiar con cuenta VINDA.
     */
    @Query("SELECT a FROM Appointment a JOIN a.client c " +
           "WHERE c.userAccount.id = :userId " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.status <> 'AVAILABLE' " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByClientUserAccountIdAndDateBetween(
            @Param("userId") Long userId,
            @Param("startDate") java.time.LocalDate startDate,
            @Param("endDate") java.time.LocalDate endDate
    );

    // ── Detección de conflictos de profesional en otras salas (AppointmentGenerationService) ──

    /**
     * Turnos de un profesional en otras salas de la misma empresa, en un rango de fechas.
     * Usado para detectar conflictos al generar turnos en lote.
     */
    @Query("SELECT a FROM Appointment a " +
           "WHERE a.professional.id = :professionalId " +
           "AND a.room IS NOT NULL " +
           "AND a.room.branch.company.id = :companyId " +
           "AND a.room.id <> :excludeRoomId " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.room.isActive = TRUE " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByProfessionalInOtherRoomsAndDateRange(
            @Param("professionalId") Long professionalId,
            @Param("companyId") Long companyId,
            @Param("excludeRoomId") Long excludeRoomId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );

    /**
     * Turnos de un profesional en otras salas de la misma empresa, en una fecha específica.
     * Usado para detectar conflictos al generar un turno individual.
     */
    @Query("SELECT a FROM Appointment a " +
           "WHERE a.professional.id = :professionalId " +
           "AND a.room IS NOT NULL " +
           "AND a.room.branch.company.id = :companyId " +
           "AND a.room.id <> :excludeRoomId " +
           "AND a.date = :date " +
           "AND a.room.isActive = TRUE " +
           "ORDER BY a.startTime")
    List<Appointment> findByProfessionalInOtherRoomsOnDate(
            @Param("professionalId") Long professionalId,
            @Param("companyId") Long companyId,
            @Param("excludeRoomId") Long excludeRoomId,
            @Param("date") LocalDate date
    );

    // ── Sprint 3 #20: Días hábiles por empresa ────────────────────────────────

    /**
     * Verifica si una empresa tiene al menos un turno generado en una fecha dada.
     * Usado para determinar si un día es "hábil" para la empresa (días con turnos activos).
     * Al excluir CANCELLED, refleja los días que la empresa realmente opera.
     */
    @Query("SELECT CASE WHEN COUNT(a) > 0 THEN TRUE ELSE FALSE END FROM Appointment a " +
           "WHERE a.company.id = :companyId " +
           "AND a.date = :date " +
           "AND a.status <> 'CANCELLED'")
    boolean hasAppointmentsOnDate(
            @Param("companyId") Long companyId,
            @Param("date") LocalDate date
    );

    // ── Recordatorios automáticos (Sprint 2 #4) ──────────────────────────────

    /**
     * Turnos CONFIRMADOS en un rango de fechas, con relaciones precargadas
     * para evitar N+1 en el cron de recordatorios.
     *
     * Solo trae los campos necesarios (bookedByUser, professional, service, branch, company).
     * Filtra solo CONFIRMED para no procesar cancelados/disponibles.
     */
    @Query("SELECT a FROM Appointment a " +
           "LEFT JOIN FETCH a.bookedByUser u " +
           "LEFT JOIN FETCH a.professional p " +
           "LEFT JOIN FETCH p.userAccount pu " +
           "LEFT JOIN FETCH a.service s " +
           "LEFT JOIN FETCH a.branch b " +
           "LEFT JOIN FETCH b.company c " +
           "LEFT JOIN FETCH c.owner o " +
           "WHERE a.status = 'CONFIRMED' " +
           "AND a.date >= :startDate " +
           "AND a.date <= :endDate " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findConfirmedForReminderInDateRange(
            @Param("startDate") LocalDate startDate,
            @Param("endDate")   LocalDate endDate
    );

    /**
     * Turnos CONFIRMADOS para UNA empresa en un rango de fechas, con relaciones precargadas.
     * Usado por el cron de recordatorios para filtrar por tenant (multi-tenant compliance).
     */
    @Query("SELECT a FROM Appointment a " +
           "LEFT JOIN FETCH a.bookedByUser u " +
           "LEFT JOIN FETCH a.professional p " +
           "LEFT JOIN FETCH p.userAccount pu " +
           "LEFT JOIN FETCH a.service s " +
           "LEFT JOIN FETCH a.branch b " +
           "LEFT JOIN FETCH b.company c " +
           "LEFT JOIN FETCH c.owner o " +
           "WHERE a.branch.company.id = :companyId " +
           "AND a.status = 'CONFIRMED' " +
           "AND a.date >= :startDate " +
           "AND a.date <= :endDate " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findConfirmedForReminderByCompanyInDateRange(
            @Param("companyId") Long companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate")   LocalDate endDate
    );

    /**
     * Cuenta turnos CONFIRMED para una empresa en una fecha específica.
     * Usado por el resumen diario del owner.
     */
    @Query("SELECT COUNT(a) FROM Appointment a " +
           "WHERE a.branch.company.id = :companyId " +
           "AND a.status = 'CONFIRMED' " +
           "AND a.date = :date")
    long countConfirmedByCompanyAndDate(
            @Param("companyId") Long companyId,
            @Param("date")      LocalDate date
    );

    /**
     * Turnos activos (PENDING, PENDING_APPROVAL, CONFIRMED) de un profesional en un rango de fechas.
     * Usado por ProfessionalAbsenceServiceImpl para notificar clientes afectados (#23).
     */
    @EntityGraph(attributePaths = {"client", "client.userAccount", "professional", "service"})
    @Query("SELECT a FROM Appointment a " +
           "WHERE a.professional = :professional " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.status IN ('PENDING', 'PENDING_APPROVAL', 'CONFIRMED', 'EMERGENCY_PENDING')")
    List<Appointment> findActiveByProfessionalAndDateRange(
            @Param("professional") ProfessionalProfile professional,
            @Param("startDate") LocalDate startDate,
            @Param("endDate")   LocalDate endDate
    );

    /**
     * Cuenta slots activos (no cancelados/no-show) para un profesional en una sala, fecha y hora exacta.
     * Usado como validación anti-duplicados antes de bulk insert.
     */
    @Query("SELECT COUNT(a) FROM Appointment a " +
           "WHERE a.room.id = :roomId " +
           "AND a.professional.id = :professionalId " +
           "AND a.date = :date " +
           "AND a.startTime = :startTime " +
           "AND a.status NOT IN ('CANCELLED', 'NO_SHOW', 'COMPLETED')")
    long countActiveSlot(
            @Param("roomId") Long roomId,
            @Param("professionalId") Long professionalId,
            @Param("date") LocalDate date,
            @Param("startTime") java.time.LocalTime startTime
    );

    /**
     * Cuenta todos los turnos de una empresa.
     *
     * @param company Empresa
     * @return Número total de turnos
     */
    long countByCompany(Company company);

    // ── Briefing diario (#10) ─────────────────────────────────────────────

    /**
     * Cuenta turnos COMPLETED de un cliente con un profesional específico.
     * Usado para calcular visitCount en el briefing.
     */
    @Query("SELECT COUNT(a) FROM Appointment a " +
           "WHERE a.professional = :professional " +
           "AND a.client = :client " +
           "AND a.status = 'COMPLETED'")
    long countCompletedByProfessionalAndClient(
            @Param("professional") ProfessionalProfile professional,
            @Param("client") ClientProfile client);

    /**
     * Obtiene la fecha del último turno COMPLETED de un cliente con un profesional,
     * excluyendo un appointment específico.
     * Usado para calcular daysSinceLastVisit.
     */
    @Query("SELECT MAX(a.date) FROM Appointment a " +
           "WHERE a.professional = :professional " +
           "AND a.client = :client " +
           "AND a.status = 'COMPLETED' " +
           "AND a.id <> :excludeId")
    java.time.LocalDate findLastCompletedDateByProfessionalAndClient(
            @Param("professional") ProfessionalProfile professional,
            @Param("client") ClientProfile client,
            @Param("excludeId") Long excludeId);

    /**
     * Turnos de hoy de un profesional en una empresa (todos los estados excepto CANCELLED).
     * Usado por el briefing diario para mostrar agenda del día.
     */
    @EntityGraph(attributePaths = {"client", "client.userAccount", "service", "room", "room.branch"})
    @Query("SELECT a FROM Appointment a " +
           "WHERE a.professional = :professional " +
           "AND a.company = :company " +
           "AND a.date = :date " +
           "AND a.status NOT IN ('CANCELLED', 'AVAILABLE') " +
           "ORDER BY a.startTime")
    java.util.List<Appointment> findTodayBookedByProfessionalAndCompany(
            @Param("professional") ProfessionalProfile professional,
            @Param("company") Company company,
            @Param("date") java.time.LocalDate date);

    /**
     * All booked appointments for an entire company on a given date.
     * Includes orphaned appointments (professional IS NULL / needsReassignment = true).
     * Excludes CANCELLED and AVAILABLE.
     * Used by the owner day agenda view (MIS-003).
     */
    @EntityGraph(attributePaths = {"professional", "professional.userAccount", "client", "client.userAccount", "service", "room", "room.branch", "bookedForFamilyMember"})
    @Query("SELECT a FROM Appointment a " +
           "WHERE a.company = :company " +
           "AND a.date = :date " +
           "AND a.status NOT IN ('CANCELLED', 'AVAILABLE') " +
           "ORDER BY a.startTime")
    java.util.List<Appointment> findBookedByCompanyAndDate(
            @Param("company") Company company,
            @Param("date") java.time.LocalDate date);

    @Query("SELECT a FROM Appointment a " +
           "WHERE a.professional = :professional " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.status = 'CANCELLED' " +
           "AND a.cancellationReason LIKE '%ausencia%' " +
           "AND (a.currentParticipants IS NULL OR a.currentParticipants = 0)")
    java.util.List<Appointment> findCancelledByAbsenceWithoutClients(
            @Param("professional") ProfessionalProfile professional,
            @Param("startDate") java.time.LocalDate startDate,
            @Param("endDate") java.time.LocalDate endDate);

    /**
     * Returns aggregate counts of booked appointments today, grouped by professional, for a given company.
     * Used by the owner dashboard "working today" panel.
     * Returns Object[] rows: [professionalId (Long), fullName (String), count (Long)]
     */
    @Query("SELECT a.professional.id, a.professional.userAccount.fullName, COUNT(a) " +
           "FROM Appointment a " +
           "WHERE a.company.id = :companyId " +
           "AND a.date = :today " +
           "AND a.status NOT IN ('CANCELLED', 'AVAILABLE') " +
           "AND a.professional IS NOT NULL " +
           "GROUP BY a.professional.id, a.professional.userAccount.fullName " +
           "ORDER BY COUNT(a) DESC")
    java.util.List<Object[]> findProfessionalsWorkingToday(
            @Param("companyId") Long companyId,
            @Param("today") java.time.LocalDate today);

    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.fixedClassEnrollmentId = :enrollmentId " +
           "AND a.status NOT IN (com.vinda.vinda.model.enums.AppointmentStatus.CANCELLED)")
    long countActiveByFixedClassEnrollmentId(@Param("enrollmentId") Long enrollmentId);

    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.fixedClassEnrollmentId = :enrollmentId " +
           "AND a.status NOT IN (com.vinda.vinda.model.enums.AppointmentStatus.CANCELLED) " +
           "AND a.date >= :fromDate")
    long countFutureByFixedClassEnrollmentId(@Param("enrollmentId") Long enrollmentId,
                                              @Param("fromDate") java.time.LocalDate fromDate);

    // ==================== DYNAMIC SLOTS ====================

    @Query("SELECT a FROM Appointment a WHERE a.professional.id = :professionalId " +
           "AND a.status = 'AVAILABLE' AND a.currentParticipants = 0")
    List<Appointment> findAvailableEmptyByProfessionalId(@Param("professionalId") Long professionalId);

    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.professional.id = :professionalId " +
           "AND a.status = 'AVAILABLE' AND a.currentParticipants = 0")
    long countAvailableEmptyByProfessionalId(@Param("professionalId") Long professionalId);

    /**
     * FIX B5 (2026-05-16): soft-delete por IDs vía SQL nativo.
     *
     * Por qué SQL nativo: el lifecycle @PreUpdate de Appointment recomputa active_slot_key
     * en cada save() y rompería el UNIQUE constraint si solo cambiáramos is_active=false
     * (la fila quedaría soft-deleted pero el slot_key seguiría ocupando, impidiendo
     * regenerar AVAILABLE en el mismo slot). El nativo bypassa @PreUpdate.
     *
     * Por qué soft-delete y no DELETE físico: preserva los registros para auditoría +
     * habilita "undo" V1.1 si el owner se arrepiente de activar dynamic slots. El
     * @SQLRestriction("is_active=true") en Appointment filtra automáticamente las queries
     * normales — invisible para el resto del sistema una vez soft-deleted.
     *
     * Side effect deliberado: limpia active_slot_key (NULL) para que el owner pueda regenerar
     * un nuevo AVAILABLE en el mismo R/P/date/startTime sin colisión UNIQUE. La fila viejas
     * queda con is_active=false y slot_key=NULL — solo recuperable vía query nativo dedicado.
     *
     * @return cantidad de filas afectadas (para logueo / undo futuro).
     */
    @Modifying
    @Query(value = "UPDATE appointments SET is_active = false, active_slot_key = NULL " +
                   "WHERE id IN (:ids)", nativeQuery = true)
    int softDeleteAppointmentsByIds(@Param("ids") List<Long> ids);

    /**
     * Lock pesimista sobre todos los appointments activos de un profesional en una fecha.
     * Serializa la creación de turnos dinámicos para evitar race conditions.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Appointment a WHERE a.professional = :professional " +
           "AND a.date = :date AND a.status NOT IN ('CANCELLED', 'NO_SHOW', 'COMPLETED') " +
           "AND a.isActive = true")
    List<Appointment> findByProfessionalAndDateForUpdate(
            @Param("professional") ProfessionalProfile professional,
            @Param("date") LocalDate date);

    /**
     * Lock pesimista sobre appointments de un profesional en un rango de fechas.
     * Usado en validateNoOverlap para serializar el check-then-create y evitar
     * race conditions cuando dos requests llegan al mismo tiempo para el mismo slot.
     * El SELECT ... FOR UPDATE bloquea las filas hasta que la transacción termina.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Appointment a WHERE a.professional = :professional " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.isActive = true " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByProfessionalAndDateBetweenForUpdate(
            @Param("professional") ProfessionalProfile professional,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    // ── Recurring booking queries (V1.0 — GAP #9) ───────────────────────────

    /**
     * Lista appointments pertenecientes a una serie recurrente, ordenados por fecha.
     * Usado en cancelSeries para iterar y cancelar selectivamente los futuros.
     */
    @Query("SELECT a FROM Appointment a WHERE a.recurringBooking.id = :recurringBookingId " +
           "ORDER BY a.date, a.startTime")
    List<Appointment> findByRecurringBookingId(
            @Param("recurringBookingId") Long recurringBookingId);

    // ── Stats queries (Fase 2) ──────────────────────────────────────────────

    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.company.id = :companyId " +
           "AND a.status = :status AND a.date BETWEEN :startDate AND :endDate " +
           "AND (:branchId IS NULL OR a.branch.id = :branchId)")
    long countByCompanyAndStatusAndDateBetween(
            @Param("companyId") Long companyId,
            @Param("status") AppointmentStatus status,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Long branchId);

    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.company.id = :companyId " +
           "AND a.status <> 'AVAILABLE' " +
           "AND a.date BETWEEN :startDate AND :endDate " +
           "AND (:branchId IS NULL OR a.branch.id = :branchId)")
    long countScheduledByCompanyAndDateBetween(
            @Param("companyId") Long companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Long branchId);

    @Query("SELECT COALESCE(SUM(a.paidAmount), 0) FROM Appointment a WHERE a.company.id = :companyId " +
           "AND a.isPaid = true AND a.date BETWEEN :startDate AND :endDate " +
           "AND (:branchId IS NULL OR a.branch.id = :branchId)")
    BigDecimal sumIncomeByCompanyAndDateBetween(
            @Param("companyId") Long companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Long branchId);

    @Query("SELECT a.date, COUNT(a) FROM Appointment a WHERE a.company.id = :companyId " +
           "AND a.status IN ('COMPLETED', 'CONFIRMED', 'NO_SHOW') " +
           "AND a.date BETWEEN :startDate AND :endDate " +
           "AND (:branchId IS NULL OR a.branch.id = :branchId) " +
           "GROUP BY a.date ORDER BY a.date")
    List<Object[]> countPerDayByCompanyAndDateBetween(
            @Param("companyId") Long companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Long branchId);

    @Query("SELECT a.service.id, a.service.name, COUNT(a), COALESCE(SUM(a.paidAmount), 0) " +
           "FROM Appointment a WHERE a.company.id = :companyId " +
           "AND a.status = 'COMPLETED' " +
           "AND a.date BETWEEN :startDate AND :endDate " +
           "AND (:branchId IS NULL OR a.branch.id = :branchId) " +
           "AND a.service IS NOT NULL " +
           "GROUP BY a.service.id, a.service.name ORDER BY COUNT(a) DESC")
    List<Object[]> topServicesByCompanyAndDateBetween(
            @Param("companyId") Long companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Long branchId);

    @Query("SELECT p.id, COALESCE(p.userAccount.fullName, p.userAccount.email), " +
           "SUM(CASE WHEN a.status = 'COMPLETED' THEN 1 ELSE 0 END), " +
           "SUM(CASE WHEN a.status = 'CANCELLED' THEN 1 ELSE 0 END), " +
           "SUM(CASE WHEN a.status = 'NO_SHOW' THEN 1 ELSE 0 END) " +
           "FROM Appointment a JOIN a.professional p WHERE a.company.id = :companyId " +
           "AND a.date BETWEEN :startDate AND :endDate " +
           "AND a.status <> 'AVAILABLE' " +
           "AND (:branchId IS NULL OR a.branch.id = :branchId) " +
           "GROUP BY p.id, p.userAccount.fullName, p.userAccount.email")
    List<Object[]> professionalPerformanceByCompanyAndDateBetween(
            @Param("companyId") Long companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Long branchId);

    @Query("SELECT COUNT(DISTINCT ac.client.id) FROM Appointment a " +
           "JOIN a.appointmentClients ac " +
           "WHERE a.company.id = :companyId " +
           "AND a.status IN ('COMPLETED', 'CONFIRMED', 'PENDING') " +
           "AND a.date BETWEEN :startDate AND :endDate " +
           "AND ac.client IS NOT NULL " +
           "AND (:branchId IS NULL OR a.branch.id = :branchId)")
    long countUniqueClientsByCompanyAndDateBetween(
            @Param("companyId") Long companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Long branchId);

    @EntityGraph(attributePaths = {
            "professional",
            "service",
            "client",
            "appointmentClients",
            "appointmentClients.client",
            "appointmentClients.walkInClient"
    })
    @Query("SELECT a FROM Appointment a WHERE a.company.id = :companyId "
            + "AND a.date BETWEEN :startDate AND :endDate "
            + "AND a.status <> 'AVAILABLE' "
            + "AND (:branchId IS NULL OR a.branch.id = :branchId) "
            + "AND (:professionalId IS NULL OR a.professional.id = :professionalId) "
            + "ORDER BY a.date ASC, a.startTime ASC")
    List<Appointment> findForOwnerReportExport(
            @Param("companyId") Long companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Long branchId,
            @Param("professionalId") Long professionalId);

    // ── Soft delete support (C-02) ─────────────────────────────────────────
    // These methods bypass the @SQLRestriction("is_active = true") by operating
    // at the SQL/JPQL UPDATE level, not via entity load.

    /**
     * Soft-deletes a list of appointments by setting is_active = false.
     * Use instead of deleteAll() when appointments may have linked financial records
     * (CreditTransaction, AppointmentRating) that must not be orphaned.
     *
     * SEC-04: company_id filter added to prevent cross-tenant soft-deletes
     * when native query bypasses the Hibernate tenant filter.
     *
     * @param ids       List of appointment IDs to soft-delete
     * @param companyId Tenant guard — only affects appointments belonging to this company
     */
    @Modifying
    @Transactional
    @Query(value = "UPDATE appointments SET is_active = false WHERE id IN :ids AND company_id = :companyId",
           nativeQuery = true)
    void softDeleteAllById(@Param("ids") List<Long> ids, @Param("companyId") Long companyId);

    /**
     * Soft-deletes all AVAILABLE appointments for a room (is_active = false).
     * Safe to call during room deactivation: AVAILABLE slots have no clients.
     * Using native query to bypass the @SQLRestriction filter on entity-level queries.
     *
     * SEC-04: company_id filter added to prevent cross-tenant soft-deletes
     * when native query bypasses the Hibernate tenant filter.
     *
     * @param roomId    Room ID whose available appointments will be soft-deleted
     * @param companyId Tenant guard — only affects appointments belonging to this company
     */
    @Modifying
    @Transactional
    @Query(value = "UPDATE appointments SET is_active = false " +
                   "WHERE room_id = :roomId AND status = 'AVAILABLE' AND company_id = :companyId",
           nativeQuery = true)
    void softDeleteAvailableByRoomId(@Param("roomId") Long roomId, @Param("companyId") Long companyId);

    /**
     * Soft-deletes all AVAILABLE appointments for a branch (is_active = false).
     * Safe to call during branch deactivation: AVAILABLE slots have no clients.
     *
     * SEC-04: company_id filter added to prevent cross-tenant soft-deletes
     * when native query bypasses the Hibernate tenant filter.
     *
     * @param branchId  Branch ID whose available appointments will be soft-deleted
     * @param companyId Tenant guard — only affects appointments belonging to this company
     */
    @Modifying
    @Transactional
    @Query(value = "UPDATE appointments SET is_active = false " +
                   "WHERE branch_id = :branchId AND status = 'AVAILABLE' AND company_id = :companyId",
           nativeQuery = true)
    void softDeleteAvailableByBranchId(@Param("branchId") Long branchId, @Param("companyId") Long companyId);

    /**
     * Hard-deletes ALL PENDING_PROFESSIONAL_APPROVAL appointments for a specific company.
     * ONLY FOR USE IN DEVELOPMENT (DataSeeder) — removes stale ghost slots that block E2E tests.
     * Filtered by companyId per multi-tenant policy (R-04).
     *
     * <p><b>Security note (@Profile limitation):</b> Spring's {@code @Profile} annotation applies
     * at the bean/class level, not at individual repository method level. Applying it here would
     * require splitting AppointmentRepository into separate interfaces (one per profile), which
     * would break all existing callers. The production guard is implemented at the call site:
     * {@link com.vinda.vinda.config.DataSeeder} checks
     * {@code environment.getActiveProfiles().contains("prod")} (SEC-01) and refuses to execute.
     * This is the correct pattern for Spring Data JPA dev-only operations.</p>
     *
     * @param companyId the tenant to scope the deletion to
     * @return number of rows deleted
     */
    @Modifying
    @Transactional
    @Query(value = "DELETE FROM appointments WHERE status = 'PENDING_PROFESSIONAL_APPROVAL' AND company_id = :companyId",
           nativeQuery = true)
    int deleteAllPendingProfessionalApproval(@Param("companyId") Long companyId);

    /**
     * Hard-deletes all AVAILABLE future appointments for a specific room.
     * ONLY FOR USE IN DEVELOPMENT (DataSeeder) — purges consumed AVAILABLE slots so
     * createSeedAppointments can re-create them without activeSlotKey unique constraint violations.
     * CONFIRMED/BOOKED appointments are NOT touched — real test state is preserved.
     *
     * @param roomId   the room to purge
     * @param fromDate only purge slots on or after this date (typically tomorrow)
     * @return number of rows deleted
     */
    @Modifying
    @Transactional
    @Query(value = "DELETE FROM appointments WHERE room_id = :roomId AND status = 'AVAILABLE' AND date >= :fromDate",
           nativeQuery = true)
    int deleteAvailableFutureByRoom(@Param("roomId") Long roomId, @Param("fromDate") java.time.LocalDate fromDate);

    // ── Professional individual stats queries ───────────────────────────────

    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.professional.id = :professionalId " +
           "AND a.status = :status AND a.date BETWEEN :startDate AND :endDate")
    long countByProfessionalAndStatusAndDateBetween(
            @Param("professionalId") Long professionalId,
            @Param("status") AppointmentStatus status,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @Query("SELECT a.date, COUNT(a) FROM Appointment a WHERE a.professional.id = :professionalId " +
           "AND a.status IN ('COMPLETED', 'CONFIRMED', 'NO_SHOW') " +
           "AND a.date BETWEEN :startDate AND :endDate " +
           "GROUP BY a.date ORDER BY a.date")
    List<Object[]> countPerDayByProfessionalAndDateBetween(
            @Param("professionalId") Long professionalId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    // ── Admin-only queries (global, bypass tenant filter via @Query) ──────────

    /**
     * Count appointments by date range (ignoring status=AVAILABLE — available slots are not real appointments).
     */
    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.date = :date AND a.status <> 'AVAILABLE'")
    long countByDateExcludingAvailable(@Param("date") LocalDate date);

    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.date >= :startDate AND a.date <= :endDate AND a.status <> 'AVAILABLE'")
    long countByDateBetweenExcludingAvailable(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    /**
     * Count all non-AVAILABLE appointments (platform-wide — admin metrics).
     */
    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.status <> 'AVAILABLE'")
    long countNonAvailable();

    /**
     * Sum all paid amounts across the platform (admin metrics).
     */
    @Query("SELECT COALESCE(SUM(a.paidAmount), 0) FROM Appointment a WHERE a.isPaid = true")
    java.math.BigDecimal sumPaidAmount();

    /**
     * Count appointments per company in date range (for last-30-days stats in company list).
     */
    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.company.id = :companyId AND a.date >= :startDate AND a.status <> 'AVAILABLE'")
    long countByCompanyAndDateAfter(@Param("companyId") Long companyId, @Param("startDate") LocalDate startDate);

    /**
     * Checks whether any appointment (any status) already exists for the given room + date + startTime.
     * Used by DemoDataSeeder to avoid activeSlotKey unique constraint violations when re-seeding.
     * Multi-tenant safe: room belongs to a branch which belongs to a company.
     */
    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.room.id = :roomId AND a.date = :date AND a.startTime = :startTime")
    long countByRoomAndDateAndStartTime(@Param("roomId") Long roomId,
                                        @Param("date") LocalDate date,
                                        @Param("startTime") java.time.LocalTime startTime);

    /**
     * Count confirmed/completed bookings for a branch in the last 7 days (social proof).
     * Excludes AVAILABLE (un-booked slots) and CANCELLED appointments.
     * Multi-tenant safe: branch.company.id scopes to one tenant automatically.
     */
    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.branch.id = :branchId " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.status IN ('CONFIRMED', 'COMPLETED', 'PENDING', 'PENDING_APPROVAL')")
    long countBookingsThisWeekByBranch(@Param("branchId") Long branchId,
                                       @Param("startDate") LocalDate startDate,
                                       @Param("endDate") LocalDate endDate);

    /**
     * Last activity date for a company (max appointment date).
     */
    @Query("SELECT MAX(a.date) FROM Appointment a WHERE a.company.id = :companyId AND a.status <> 'AVAILABLE'")
    LocalDate findLastActivityDateByCompany(@Param("companyId") Long companyId);

    /**
     * Admin paginated query — respects is_active filter (normal view).
     * Filters by optional companyId, userId (via client profile), status, date range.
     */
    @Query("SELECT a FROM Appointment a " +
           "LEFT JOIN FETCH a.company " +
           "LEFT JOIN FETCH a.professional prof LEFT JOIN FETCH prof.userAccount " +
           "LEFT JOIN FETCH a.client cl LEFT JOIN FETCH cl.userAccount " +
           "LEFT JOIN FETCH a.service " +
           "WHERE (:companyId IS NULL OR a.company.id = :companyId) " +
           "AND (:status IS NULL OR a.status = :status) " +
           "AND (:dateFrom IS NULL OR a.date >= :dateFrom) " +
           "AND (:dateTo IS NULL OR a.date <= :dateTo) " +
           "ORDER BY a.date DESC, a.startTime DESC")
    org.springframework.data.domain.Page<Appointment> findAllForAdmin(
            @Param("companyId") Long companyId,
            @Param("status") AppointmentStatus status,
            @Param("dateFrom") LocalDate dateFrom,
            @Param("dateTo") LocalDate dateTo,
            org.springframework.data.domain.Pageable pageable);

    /**
     * Admin paginated query — bypasses @SQLRestriction to also return soft-deleted records.
     * Uses native query to ignore is_active filter.
     */
    @Query(value = "SELECT * FROM appointments a " +
                   "WHERE (:companyId IS NULL OR a.company_id = :companyId) " +
                   "AND (:status IS NULL OR a.status = :status) " +
                   "AND (:dateFrom IS NULL OR a.date >= :dateFrom) " +
                   "AND (:dateTo IS NULL OR a.date <= :dateTo) " +
                   "ORDER BY a.date DESC, a.start_time DESC",
           countQuery = "SELECT COUNT(*) FROM appointments a " +
                        "WHERE (:companyId IS NULL OR a.company_id = :companyId) " +
                        "AND (:status IS NULL OR a.status = :status) " +
                        "AND (:dateFrom IS NULL OR a.date >= :dateFrom) " +
                        "AND (:dateTo IS NULL OR a.date <= :dateTo)",
           nativeQuery = true)
    org.springframework.data.domain.Page<Appointment> findAllForAdminIncludingSoftDeleted(
            @Param("companyId") Long companyId,
            @Param("status") String status,
            @Param("dateFrom") java.sql.Date dateFrom,
            @Param("dateTo") java.sql.Date dateTo,
            org.springframework.data.domain.Pageable pageable);

    /**
     * Stuck appointments: PENDING/PENDING_APPROVAL/EMERGENCY_PENDING with date in the past.
     */
    @Query("SELECT a FROM Appointment a " +
           "LEFT JOIN FETCH a.company " +
           "WHERE a.status IN ('PENDING', 'PENDING_APPROVAL', 'EMERGENCY_PENDING') " +
           "AND a.date < :today")
    List<Appointment> findStuckAppointments(@Param("today") LocalDate today);

    /**
     * Cancellation rate data per company for the last N days.
     * Returns Object[]{company_id, company_name, cancelled_count, total_booked}
     */
    @Query("SELECT a.company.id, a.company.name, " +
           "SUM(CASE WHEN a.status = 'CANCELLED' THEN 1 ELSE 0 END), " +
           "COUNT(a) " +
           "FROM Appointment a " +
           "WHERE a.status IN ('CANCELLED', 'CONFIRMED', 'COMPLETED') " +
           "AND a.date >= :startDate " +
           "GROUP BY a.company.id, a.company.name " +
           "HAVING COUNT(a) >= 5")
    List<Object[]> getCancellationRateDataPerCompany(@Param("startDate") LocalDate startDate);

    /**
     * Future appointments for a company with bookable status (for suspend).
     */
    @Query("SELECT a FROM Appointment a WHERE a.company.id = :companyId " +
           "AND a.date >= :today " +
           "AND a.status IN ('CONFIRMED', 'PENDING', 'PENDING_APPROVAL', 'EMERGENCY_PENDING')")
    List<Appointment> findFutureBookedByCompany(@Param("companyId") Long companyId, @Param("today") LocalDate today);

    /**
     * Future AVAILABLE slots for a company (for suspend — deactivate open slots).
     * These are slots that clients could still book; suspending the company should hide them.
     */
    @Query("SELECT a FROM Appointment a WHERE a.company.id = :companyId " +
           "AND a.date >= :today " +
           "AND a.status = 'AVAILABLE'")
    List<Appointment> findFutureAvailableByCompany(@Param("companyId") Long companyId, @Param("today") LocalDate today);

    /**
     * Count future slots (AVAILABLE or bookable) for a company.
     * Used to determine if the business is ready to receive bookings (dashboard banner).
     */
    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.company.id = :companyId " +
           "AND a.date >= :today " +
           "AND a.status IN ('AVAILABLE', 'CONFIRMED', 'PENDING')")
    long countFutureActiveSlotsForCompany(@Param("companyId") Long companyId, @Param("today") LocalDate today);

    /**
     * Count appointments requiring manual approval for a company (PV-19).
     * Includes PENDING_APPROVAL (strike limit) and EMERGENCY_PENDING (last-minute bookings).
     * Used by the owner dashboard badge.
     */
    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.company.id = :companyId " +
           "AND a.date >= :today " +
           "AND a.status IN ('PENDING_APPROVAL', 'EMERGENCY_PENDING')")
    long countPendingApprovalsByCompany(@Param("companyId") Long companyId, @Param("today") LocalDate today);

    /**
     * Returns aggregated client stats for the owner's "Mis Clientes" list.
     * Each row: [clientId, fullName, email, phone, totalAppointments, lastVisitDate, firstVisitAt]
     * Only includes clients who have at least one non-AVAILABLE appointment (i.e., booked at least once).
     * Filters by companyId to enforce multi-tenant isolation.
     */
    @Query("SELECT a.client.id, " +
           "a.client.fullName, " +
           "a.client.userAccount.email, " +
           "a.client.phone, " +
           "COUNT(a), " +
           "MAX(a.date), " +
           "MIN(a.createdAt) " +
           "FROM Appointment a " +
           "WHERE a.company.id = :companyId " +
           "AND a.client IS NOT NULL " +
           "AND a.status NOT IN ('AVAILABLE') " +
           "GROUP BY a.client.id, a.client.fullName, a.client.userAccount.email, a.client.phone " +
           "ORDER BY MAX(a.date) DESC")
    List<Object[]> findClientSummariesByCompany(@Param("companyId") Long companyId);

    /**
     * WAVE-B4 fix CAT09-P-008 (audit 2026-04-25): defensive paginated variant of findClientSummariesByCompany.
     * Pagination at the contract level requires a frontend change (out of scope for this wave); the
     * controller currently uses Pageable to cap results at MAX_OWNER_CLIENT_LIST internally without
     * changing the response contract.
     */
    @Query("SELECT a.client.id, " +
           "a.client.fullName, " +
           "a.client.userAccount.email, " +
           "a.client.phone, " +
           "COUNT(a), " +
           "MAX(a.date), " +
           "MIN(a.createdAt) " +
           "FROM Appointment a " +
           "WHERE a.company.id = :companyId " +
           "AND a.client IS NOT NULL " +
           "AND a.status NOT IN ('AVAILABLE') " +
           "GROUP BY a.client.id, a.client.fullName, a.client.userAccount.email, a.client.phone " +
           "ORDER BY MAX(a.date) DESC")
    List<Object[]> findClientSummariesByCompanyPaged(
            @Param("companyId") Long companyId,
            org.springframework.data.domain.Pageable pageable);

    /**
     * Verifica si existe al menos un appointment (de cualquier estado) para la empresa.
     * Usado por el onboarding status check (MIS-001) para el flag firstSlotCreated.
     *
     * @param companyId ID de la empresa
     * @return true si existe al menos un appointment
     */
    boolean existsByCompany_Id(Long companyId);

    /**
     * Returns the last 50 appointments for a specific client in a company, ordered by date DESC.
     * Used in CRM client detail (MIS-002).
     * Filters by companyId to enforce multi-tenant isolation.
     * Excludes AVAILABLE slots (those are unbooked slots, not client history).
     */
    @Query("SELECT a FROM Appointment a " +
           "LEFT JOIN FETCH a.service " +
           "LEFT JOIN FETCH a.professional " +
           "LEFT JOIN FETCH a.branch " +
           "WHERE a.company.id = :companyId " +
           "AND a.client.id = :clientProfileId " +
           "AND a.status NOT IN ('AVAILABLE') " +
           "ORDER BY a.date DESC, a.startTime DESC")
    org.springframework.data.domain.Page<Appointment> findClientHistoryByCompany(
            @Param("companyId") Long companyId,
            @Param("clientProfileId") Long clientProfileId,
            org.springframework.data.domain.Pageable pageable);

    /**
     * Counts appointments by status for a specific client in a company.
     * Returns [status, count] pairs.
     * Used in CRM client detail stats (MIS-002).
     */
    @Query("SELECT a.status, COUNT(a) FROM Appointment a " +
           "WHERE a.company.id = :companyId " +
           "AND a.client.id = :clientProfileId " +
           "AND a.status NOT IN ('AVAILABLE') " +
           "GROUP BY a.status")
    List<Object[]> countAppointmentsByStatusForClient(
            @Param("companyId") Long companyId,
            @Param("clientProfileId") Long clientProfileId);

    // ── Admin Finance Queries (cross-company, ADMINISTRATOR role only) ──────────────
    // These queries intentionally omit companyId — admin has global visibility.
    // Never use these from owner/professional/client endpoints.

    /**
     * Platform-wide GMV: sum of all paid amounts across all companies in a date range.
     */
    @Query("SELECT COALESCE(SUM(a.paidAmount), 0) FROM Appointment a " +
           "WHERE a.isPaid = true AND a.date BETWEEN :startDate AND :endDate")
    BigDecimal sumPlatformGMV(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Platform-wide GMV broken down by payment method.
     * Returns rows of [ManualPaymentMethod, BigDecimal sum].
     */
    @Query("SELECT a.manualPaymentMethod, COALESCE(SUM(a.paidAmount), 0) " +
           "FROM Appointment a WHERE a.isPaid = true " +
           "AND a.date BETWEEN :startDate AND :endDate " +
           "GROUP BY a.manualPaymentMethod")
    List<Object[]> sumPlatformGMVByPaymentMethod(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Count of distinct companies that had at least one paid appointment (paidAmount > 0) in the period.
     */
    @Query("SELECT COUNT(DISTINCT a.company.id) FROM Appointment a " +
           "WHERE a.isPaid = true AND a.paidAmount > 0 " +
           "AND a.date BETWEEN :startDate AND :endDate")
    long countCompaniesWithRevenue(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Revenue and appointment counts per company in a date range.
     * Returns rows of [companyId, companyName, subscriptionPlan, sumPaidAmount, paidCount, totalCount].
     * Ordered by revenue descending.
     */
    @Query("SELECT a.company.id, a.company.name, a.company.subscriptionPlan, " +
           "COALESCE(SUM(CASE WHEN a.isPaid = true THEN a.paidAmount ELSE 0 END), 0), " +
           "SUM(CASE WHEN a.isPaid = true THEN 1 ELSE 0 END), " +
           "COUNT(a) " +
           "FROM Appointment a WHERE a.date BETWEEN :startDate AND :endDate " +
           "AND a.status <> 'AVAILABLE' " +
           "GROUP BY a.company.id, a.company.name, a.company.subscriptionPlan " +
           "ORDER BY SUM(CASE WHEN a.isPaid = true THEN a.paidAmount ELSE 0 END) DESC")
    List<Object[]> revenuePerCompany(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Revenue per payment method for a specific company in a date range.
     * Returns rows of [ManualPaymentMethod, BigDecimal sum].
     */
    @Query("SELECT a.manualPaymentMethod, COALESCE(SUM(a.paidAmount), 0) " +
           "FROM Appointment a WHERE a.company.id = :companyId " +
           "AND a.isPaid = true AND a.date BETWEEN :startDate AND :endDate " +
           "GROUP BY a.manualPaymentMethod")
    List<Object[]> revenueByPaymentMethodForCompany(
            @Param("companyId") Long companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Most recent paid appointment date for a company (platform-wide admin query).
     * Returns null if the company has never had a paid appointment.
     */
    @Query("SELECT MAX(a.date) FROM Appointment a " +
           "WHERE a.company.id = :companyId AND a.isPaid = true")
    LocalDate findLastPaidAppointmentDate(@Param("companyId") Long companyId);

    /**
     * Count paid appointments for a company in a date range (admin finance view).
     */
    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.company.id = :companyId " +
           "AND a.isPaid = true AND a.date BETWEEN :startDate AND :endDate")
    long countPaidByCompanyAndDateBetween(
            @Param("companyId") Long companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Count total (non-AVAILABLE) appointments for a company in a date range.
     */
    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.company.id = :companyId " +
           "AND a.status <> 'AVAILABLE' AND a.date BETWEEN :startDate AND :endDate")
    long countTotalByCompanyAndDateBetween(
            @Param("companyId") Long companyId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Batch count non-AVAILABLE appointments per company — avoids N+1 in admin health endpoint.
     * Returns List of [companyId, appointmentCount].
     */
    @Query("SELECT a.company.id, COUNT(a) FROM Appointment a " +
           "WHERE a.company.id IN :companyIds AND a.status <> 'AVAILABLE' " +
           "GROUP BY a.company.id")
    List<Object[]> countNonAvailableByCompanyIdIn(@Param("companyIds") List<Long> companyIds);

    /**
     * Batch fetch last paid appointment date per company — avoids N+1 in admin finance endpoint.
     * Returns List of [companyId, maxDate].
     */
    @Query("SELECT a.company.id, MAX(a.date) FROM Appointment a " +
           "WHERE a.company.id IN :companyIds AND a.isPaid = true " +
           "GROUP BY a.company.id")
    List<Object[]> findLastPaidAppointmentDateBatch(@Param("companyIds") List<Long> companyIds);

    // ── N-23: Briefing batch queries (avoids N queries in per-appointment loop) ──

    /**
     * N-23: Batch count of COMPLETED appointments per client for a professional.
     * Returns [clientId, count] pairs.
     */
    @Query("SELECT a.client.id, COUNT(a) FROM Appointment a " +
           "WHERE a.professional = :professional " +
           "AND a.client.id IN :clientIds " +
           "AND a.status = 'COMPLETED' " +
           "GROUP BY a.client.id")
    List<Object[]> countCompletedPerClientByProfessional(
            @Param("professional") ProfessionalProfile professional,
            @Param("clientIds") java.util.Set<Long> clientIds);

    /**
     * N-23: Batch last completed date per client for a professional.
     * Returns [clientId, maxDate] pairs. Excludes appointment IDs in excludeIds.
     */
    @Query("SELECT a.client.id, MAX(a.date) FROM Appointment a " +
           "WHERE a.professional = :professional " +
           "AND a.client.id IN :clientIds " +
           "AND a.status = 'COMPLETED' " +
           "AND a.id NOT IN :excludeIds " +
           "GROUP BY a.client.id")
    List<Object[]> findLastCompletedDatePerClientByProfessional(
            @Param("professional") ProfessionalProfile professional,
            @Param("clientIds") java.util.Set<Long> clientIds,
            @Param("excludeIds") java.util.Set<Long> excludeIds);

    // ── N-24: EntityGraph on hot-path findBy methods ─────────────────────────

    /**
     * N-24: Agenda + briefing hot path — loads professional + client eagerly.
     * Avoids lazy-loading N+1 when iterating results in briefing and agenda views.
     */
    @EntityGraph(attributePaths = {"professional", "client", "client.userAccount", "service", "room", "room.branch"})
    @Query("SELECT a FROM Appointment a " +
           "WHERE a.professional = :professional " +
           "AND a.company = :company " +
           "AND a.date = :date " +
           "AND a.status NOT IN ('CANCELLED', 'AVAILABLE') " +
           "ORDER BY a.startTime")
    List<Appointment> findTodayBookedByProfessionalAndCompanyWithGraph(
            @Param("professional") ProfessionalProfile professional,
            @Param("company") Company company,
            @Param("date") java.time.LocalDate date);

    /**
     * Delete all appointments for a company (used by demo reset endpoint).
     * Multi-tenant safe: scoped by company.
     */
    @Modifying
    @Transactional
    @Query("DELETE FROM Appointment a WHERE a.company.id = :companyId")
    int deleteAllByCompanyId(@Param("companyId") Long companyId);

    /**
     * Count all appointments for a company by ID.
     */
    @Query("SELECT COUNT(a) FROM Appointment a WHERE a.company.id = :companyId")
    long countByCompanyId(@Param("companyId") Long companyId);

    // ==================== REMAINING PAYMENT SCHEDULER QUERIES (LF-2 2026-04-28) ====================

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Appointment a " +
           "LEFT JOIN FETCH a.company c " +
           "LEFT JOIN FETCH a.client cl " +
           "LEFT JOIN FETCH a.service s " +
           "WHERE a.remainingPaymentStatus = com.vinda.vinda.model.enums.OnlinePaymentStatus.PENDING " +
           "AND a.remainingPaymentDeadline <= :now " +
           "AND a.date >= :today " +
           "AND a.status NOT IN ('CANCELLED', 'COMPLETED', 'NO_SHOW') " +
           "ORDER BY a.remainingPaymentDeadline ASC")
    List<Appointment> findExpiredRemainingPaymentDeadlinesForUpdate(
            @Param("now") LocalDateTime now,
            @Param("today") LocalDate today);

    // LF-2: Appointment entity has no 'startAt' field — date (LocalDate) + startTime (LocalTime) are
    // stored separately. Filter by date >= today; fine-grained time check done in scheduler via getStartAt().
    @Query("SELECT a FROM Appointment a " +
           "LEFT JOIN FETCH a.company c " +
           "LEFT JOIN FETCH a.client cl " +
           "LEFT JOIN FETCH a.service s " +
           "WHERE a.company = :company " +
           "AND a.remainingAmount IS NOT NULL " +
           "AND a.remainingAmount > 0 " +
           "AND a.remainingPaymentStatus IS NULL " +
           "AND a.status = 'CONFIRMED' " +
           "AND a.date >= :today " +
           "ORDER BY a.date ASC, a.startTime ASC")
    List<Appointment> findConfirmedWithPendingRemainingLinkByCompany(
            @Param("company") Company company,
            @Param("today") LocalDate today);

    // ==================== PAYPAL WEBHOOK RECONCILIATION (PP-T2 2026-05-06) ====================

    /**
     * Lookup de turno por PayPal order ID — usado por el webhook handler para correlacionar
     * el evento PAYMENT.CAPTURE.COMPLETED con el turno correcto.
     *
     * Performance: idx_appointment_paypal_order cubre esta query (PP-T1 schema).
     * Sin ese índice = full-table scan en cada webhook recibido.
     *
     * Anti-IDOR (R-04): el paypalOrderId es generado por PayPal y enviado de vuelta al backend
     * — el atacante no puede predecir IDs de otros turnos para falsear webhooks.
     * La validación multi-tenant adicional se hace en el webhook handler verificando
     * que appointment.company.paypalMerchantId == receiver_id del webhook.
     *
     * Cross-tenant: el webhook PayPal no incluye companyId — el routing se hace por
     * paypalOrderId → appointment → company. R-04 exclusión aplica (routing de sistema,
     * no query user-facing).
     *
     * @param paypalOrderId el order ID de PayPal (ej: "1AB23456CD789012E")
     * @return el turno con ese order ID, o empty si no existe o ya fue procesado
     */
    Optional<Appointment> findByPaypalOrderId(String paypalOrderId);

    // ==================== PENDING MP PAYMENTS (Bloque C — desconexión segura) ====================

    /**
     * Cuenta y suma los montos de turnos con seña pendiente de cobro vía MercadoPago
     * para una empresa específica.
     *
     * Se usa en el modal de confirmación al desconectar MP: muestra al owner cuántos
     * cobros quedarían en limbo si desconecta ahora.
     *
     * Filtros:
     * - onlinePaymentProvider = MERCADOPAGO (excluye PayPal)
     * - onlinePaymentStatus = PENDING (seña generada pero no cobrada aún)
     * - company = :company (multi-tenant R-04)
     *
     * Performance: una sola query COUNT + SUM evita N+1. Sin JOIN FETCH porque
     * solo necesitamos agregados, no entidades completas.
     *
     * @param company empresa del owner autenticado
     * @return List con un único elemento Object[] donde [0]=count(Long), [1]=sum(BigDecimal, null si no hay filas con onlinePaymentAmount no nulo)
     */
    @Query("SELECT COUNT(a), SUM(COALESCE(a.onlinePaymentAmount, 0)) " +
           "FROM Appointment a " +
           "WHERE a.company = :company " +
           "AND a.onlinePaymentProvider = com.vinda.vinda.model.enums.PaymentProvider.MERCADOPAGO " +
           "AND a.onlinePaymentStatus = com.vinda.vinda.model.enums.OnlinePaymentStatus.PENDING")
    // Retorna List<Object[]> (no Object[] directo): Hibernate 6 + Spring Data JPA no hace unwrap
    // automático en queries multi-columna sin GROUP BY. Sin List, el consumer recibe Object[][]
    // y lanza ClassCastException "[Ljava.lang.Object; cannot be cast to Number" — fix 2026-05-12.
    List<Object[]> countAndSumPendingMpPaymentsByCompany(@Param("company") Company company);

    // ── Team view: batch upcoming count per professional (avoids N+1) ──────────

    /**
     * Batch-fetch de turnos próximos por lista de ProfessionalProfile IDs para
     * una empresa específica.
     *
     * Usado en TeamServiceImpl.getTeam() para calcular upcomingAppointmentsCount
     * sin lanzar una query individual por profesional (N+1 problem).
     *
     * "Próximo" = fecha >= hoy Y status CONFIRMED o AVAILABLE (slot abierto).
     * La definición excluye CANCELLED, COMPLETED, NO_SHOW — solo cuenta turnos
     * que efectivamente van a suceder o están disponibles para ser reservados.
     *
     * R-04 compliant: filtra por a.company.id = :companyId (multi-tenant).
     * El filtro por professionalId IN :professionalIds es scope adicional de seguridad.
     *
     * Retorna List<Object[]> donde cada fila es [professionalId (Long), count (Long)].
     * Profesionales sin turnos próximos NO aparecen en la lista (GROUP BY excluye ceros).
     * El service mapea a Map<Long, Integer> y usa getOrDefault(0) para los ausentes.
     *
     * @param professionalIds lista de IDs de ProfessionalProfile a consultar
     * @param companyId ID de la empresa (tenant boundary)
     * @param today fecha de hoy (inclusive) — turnos de hoy en adelante
     * @return pares [professionalId, count] para los que tienen turnos próximos
     */
    @Query("SELECT a.professional.id, COUNT(a) FROM Appointment a " +
           "WHERE a.professional.id IN :professionalIds " +
           "AND a.company.id = :companyId " +
           "AND a.date >= :today " +
           "AND a.status IN ('CONFIRMED', 'AVAILABLE') " +
           "GROUP BY a.professional.id")
    List<Object[]> countUpcomingByProfessionalIdsAndCompany(
            @Param("professionalIds") List<Long> professionalIds,
            @Param("companyId") Long companyId,
            @Param("today") LocalDate today);

    // ==================== CONFIRMACIÓN MANUAL / FLUJO LAURA (V1.0 2026-05-21) ====================

    /**
     * Lista de turnos PENDING en modo confirmación manual para una empresa.
     * Usados por el panel del coordinador (Andy) para ver la cola de espera.
     *
     * Filtros multi-tenant: company = :company (R-04).
     * manualPendingConfirm = true distingue estos PENDING de los PENDING_APPROVAL/EMERGENCY_PENDING.
     * Orden: createdAt ASC (cola FIFO — el más antiguo primero).
     */
    @Query("SELECT a FROM Appointment a " +
           "LEFT JOIN FETCH a.company c " +
           "LEFT JOIN FETCH a.client cl " +
           "LEFT JOIN FETCH a.professional p " +
           "LEFT JOIN FETCH a.service s " +
           "WHERE a.company = :company " +
           "AND a.manualPendingConfirm = true " +
           "AND a.status = 'PENDING' " +
           "ORDER BY a.createdAt ASC")
    List<Appointment> findManualPendingByCompany(@Param("company") Company company);

    /**
     * Para el scheduler de expiración (E8): turnos PENDING manualPendingConfirm=true
     * creados antes de :cutoff. Usa PESSIMISTIC_WRITE para prevenir race condition
     * entre el scheduler y el owner que confirma simultáneamente.
     *
     * @param company  empresa (multi-tenant R-04)
     * @param cutoff   now - pendingManualExpiryHours (calculado en el scheduler)
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Appointment a " +
           "WHERE a.company = :company " +
           "AND a.manualPendingConfirm = true " +
           "AND a.status = 'PENDING' " +
           "AND a.createdAt < :cutoff")
    List<Appointment> findExpiredManualPendingForUpdate(
            @Param("company") Company company,
            @Param("cutoff") LocalDateTime cutoff);
}
