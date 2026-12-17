package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ProfessionalRoomAssignment;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.enums.AssignmentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

/**
 * Repositorio para ProfessionalRoomAssignment.
 * Permite consultar asignaciones de profesionales a salas con workflow.
 */
@Repository
public interface ProfessionalRoomAssignmentRepository extends JpaRepository<ProfessionalRoomAssignment, Long> {

    /**
     * Obtiene todas las asignaciones de un profesional.
     */
    List<ProfessionalRoomAssignment> findByProfessional(ProfessionalProfile professional);

    /**
     * Obtiene todas las asignaciones activas de un profesional.
     */
    List<ProfessionalRoomAssignment> findByProfessionalAndIsActiveTrue(ProfessionalProfile professional);

    /**
     * Obtiene asignaciones de un profesional por estado.
     */
    @Query("SELECT pra FROM ProfessionalRoomAssignment pra " +
           "WHERE pra.professional.id = :professionalId " +
           "AND pra.status = :status " +
           "ORDER BY pra.createdAt DESC")
    List<ProfessionalRoomAssignment> findByProfessionalIdAndStatus(
        @Param("professionalId") Long professionalId,
        @Param("status") AssignmentStatus status
    );

    /**
     * Obtiene asignaciones pendientes de un profesional.
     */
    @Query("SELECT pra FROM ProfessionalRoomAssignment pra " +
           "WHERE pra.professional.id = :professionalId " +
           "AND pra.status = 'PENDING' " +
           "ORDER BY pra.assignedAt DESC")
    List<ProfessionalRoomAssignment> findPendingByProfessionalId(@Param("professionalId") Long professionalId);

    /**
     * Obtiene asignaciones aceptadas de un profesional.
     */
    @Query("SELECT pra FROM ProfessionalRoomAssignment pra " +
           "WHERE pra.professional.id = :professionalId " +
           "AND pra.status = 'ACCEPTED' " +
           "AND pra.isActive = true " +
           "ORDER BY pra.acceptedAt DESC")
    List<ProfessionalRoomAssignment> findAcceptedByProfessionalId(@Param("professionalId") Long professionalId);

    /**
     * Obtiene todas las asignaciones de una sala.
     */
    List<ProfessionalRoomAssignment> findByRoom(Room room);

    /**
     * Obtiene todas las asignaciones activas de una sala.
     */
    List<ProfessionalRoomAssignment> findByRoomAndIsActiveTrue(Room room);

    /**
     * Obtiene asignaciones de una sala por ID.
     */
    @Query("SELECT pra FROM ProfessionalRoomAssignment pra " +
           "WHERE pra.room.id = :roomId " +
           "ORDER BY pra.createdAt DESC")
    List<ProfessionalRoomAssignment> findByRoomId(@Param("roomId") Long roomId);

    /**
     * Obtiene asignaciones activas de una sala para un día específico.
     */
    @Query("SELECT pra FROM ProfessionalRoomAssignment pra WHERE pra.room.id = :roomId " +
           "AND (pra.weekday IS NULL OR pra.weekday = :weekday) " +
           "AND pra.isActive = true")
    List<ProfessionalRoomAssignment> findActiveByRoomIdAndWeekday(
        @Param("roomId") Long roomId,
        @Param("weekday") com.vinda.vinda.model.enums.Weekday weekday
    );

    /**
     * Obtiene profesionales disponibles para una sala en un horario específico.
     */
    @Query("SELECT pra FROM ProfessionalRoomAssignment pra WHERE pra.room.id = :roomId " +
           "AND (pra.weekday IS NULL OR pra.weekday = :weekday) " +
           "AND (pra.startTime IS NULL OR pra.startTime <= :time) " +
           "AND (pra.endTime IS NULL OR pra.endTime > :time) " +
           "AND pra.isActive = true")
    List<ProfessionalRoomAssignment> findAvailableProfessionalsForRoomAndTime(
        @Param("roomId") Long roomId,
        @Param("weekday") com.vinda.vinda.model.enums.Weekday weekday,
        @Param("time") LocalTime time
    );

    /**
     * Verifica si existe una asignación activa de un profesional en una sala.
     */
    boolean existsByProfessionalAndRoomAndIsActiveTrue(ProfessionalProfile professional, Room room);

    /**
     * Cuenta profesionales únicos con asignaciones activas en una sucursal.
     */
    @Query("SELECT COUNT(DISTINCT pra.professional.id) FROM ProfessionalRoomAssignment pra " +
           "WHERE pra.room.branch.id = :branchId " +
           "AND pra.status = 'ACCEPTED' " +
           "AND pra.isActive = true")
    int countDistinctProfessionalsByBranchId(@Param("branchId") Long branchId);

    /**
     * Cuenta sucursales únicas donde un profesional tiene asignaciones activas.
     */
    @Query("SELECT COUNT(DISTINCT pra.room.branch.id) FROM ProfessionalRoomAssignment pra " +
           "WHERE pra.professional.id = :professionalId " +
           "AND pra.status = 'ACCEPTED' " +
           "AND pra.isActive = true")
    int countDistinctBranchesByProfessionalId(@Param("professionalId") Long professionalId);
    
    /**
     * Encuentra todas las asignaciones activas de una sala.
     * Usado para desasignar profesionales al eliminar una sala.
     */
    @Query("SELECT pra FROM ProfessionalRoomAssignment pra WHERE pra.room.id = :roomId " +
           "AND pra.isActive = true")
    List<ProfessionalRoomAssignment> findActiveByRoomId(@Param("roomId") Long roomId);
    
    /**
     * Encuentra todas las asignaciones activas de todas las salas de una sucursal.
     * Usado para desasignar profesionales al eliminar una sucursal.
     */
    @Query("SELECT pra FROM ProfessionalRoomAssignment pra WHERE pra.room.branch.id = :branchId " +
           "AND pra.isActive = true")
    List<ProfessionalRoomAssignment> findActiveByBranchId(@Param("branchId") Long branchId);

    /**
     * Encuentra todas las asignaciones activas de un profesional en una empresa específica.
     * Usado para cascade de desactivación PCA → PRA.
     */
    @Query("SELECT pra FROM ProfessionalRoomAssignment pra " +
           "WHERE pra.professional.id = :professionalId " +
           "AND pra.room.branch.company.id = :companyId " +
           "AND pra.isActive = true")
    List<ProfessionalRoomAssignment> findActiveByProfessionalIdAndCompanyId(
        @Param("professionalId") Long professionalId,
        @Param("companyId") Long companyId);

    /**
     * Obtiene una asignación por profesional y sala.
     *
     * @param professional Profesional
     * @param room Sala
     * @return Optional con la asignación si existe
     */
    Optional<ProfessionalRoomAssignment> findByProfessionalAndRoom(ProfessionalProfile professional, Room room);
}


