package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ProfessionalRoomAssignment;
import com.vinda.vinda.model.entity.RoomAssignmentChangeRequest;
import com.vinda.vinda.model.enums.AssignmentChangeStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Repositorio para gestionar solicitudes de cambio de asignaciones de sala.
 */
@Repository
public interface RoomAssignmentChangeRequestRepository extends JpaRepository<RoomAssignmentChangeRequest, Long> {

    List<RoomAssignmentChangeRequest> findByAssignment(ProfessionalRoomAssignment assignment);

    @Query("SELECT r FROM RoomAssignmentChangeRequest r " +
           "WHERE r.assignment.id = :assignmentId " +
           "AND r.status = 'PENDING' " +
           "ORDER BY r.createdAt DESC")
    List<RoomAssignmentChangeRequest> findPendingByAssignmentId(@Param("assignmentId") Long assignmentId);

    @Query("SELECT r FROM RoomAssignmentChangeRequest r " +
           "WHERE r.requestedBy.id = :professionalId " +
           "ORDER BY r.createdAt DESC")
    List<RoomAssignmentChangeRequest> findByProfessionalId(@Param("professionalId") Long professionalId);

    @Query("SELECT r FROM RoomAssignmentChangeRequest r " +
           "WHERE r.requestedBy.id = :professionalId " +
           "AND r.status = 'PENDING' " +
           "ORDER BY r.createdAt DESC")
    List<RoomAssignmentChangeRequest> findPendingByProfessionalId(@Param("professionalId") Long professionalId);

    @Query("SELECT r FROM RoomAssignmentChangeRequest r " +
           "WHERE r.assignment.room.branch.company.id = :companyId " +
           "AND r.status = 'PENDING' " +
           "ORDER BY r.createdAt DESC")
    List<RoomAssignmentChangeRequest> findPendingByCompanyId(@Param("companyId") Long companyId);

    @Query("SELECT r FROM RoomAssignmentChangeRequest r " +
           "WHERE r.requestedBy.id = :professionalId " +
           "AND r.assignment.room.branch.company.id = :companyId " +
           "ORDER BY r.createdAt DESC")
    List<RoomAssignmentChangeRequest> findByProfessionalIdAndCompanyId(
        @Param("professionalId") Long professionalId,
        @Param("companyId") Long companyId
    );

    @Query("SELECT COUNT(r) FROM RoomAssignmentChangeRequest r " +
           "WHERE r.requestedBy.id = :professionalId " +
           "AND r.status = 'PENDING'")
    long countPendingByProfessionalId(@Param("professionalId") Long professionalId);

    @Query("SELECT COUNT(r) FROM RoomAssignmentChangeRequest r " +
           "WHERE r.assignment.room.branch.company.id = :companyId " +
           "AND r.status = 'PENDING'")
    long countPendingByCompanyId(@Param("companyId") Long companyId);
}

