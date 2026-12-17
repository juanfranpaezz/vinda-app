package com.vinda.vinda.model.dto.assignment;

import com.vinda.vinda.model.entity.ProfessionalRoomAssignment;
import com.vinda.vinda.model.entity.RoomAssignmentChangeRequest;

/**
 * Mapper para convertir entidades de assignment a DTOs.
 */
public class AssignmentMapper {

    public static RoomAssignmentResponseDTO toResponseDTO(ProfessionalRoomAssignment assignment) {
        return RoomAssignmentResponseDTO.builder()
                .id(assignment.getId())
                .roomId(assignment.getRoom().getId())
                .roomName(assignment.getRoom().getName())
                .branchId(assignment.getRoom().getBranch().getId())
                .branchName(assignment.getRoom().getBranch().getName())
                .companyId(assignment.getRoom().getBranch().getCompany().getId())
                .companyName(assignment.getRoom().getBranch().getCompany().getName())
                .professionalId(assignment.getProfessional().getId())
                .professionalName(assignment.getProfessional().getFullName())
                .professionalEmail(assignment.getProfessional().getUserAccount().getEmail())
                .weekday(assignment.getWeekday())
                .startTime(assignment.getStartTime())
                .endTime(assignment.getEndTime())
                .status(assignment.getStatus())
                .isActive(assignment.getIsActive())
                .autoSyncedToSchedule(assignment.getAutoSyncedToSchedule())
                .assignedByUserId(assignment.getAssignedBy() != null ? assignment.getAssignedBy().getId() : null)
                .assignedByEmail(assignment.getAssignedBy() != null ? assignment.getAssignedBy().getEmail() : null)
                .assignedByName(assignment.getAssignedBy() != null ? assignment.getAssignedBy().getFullName() : null)
                .assignedAt(assignment.getAssignedAt())
                .acceptedAt(assignment.getAcceptedAt())
                .rejectedAt(assignment.getRejectedAt())
                .rejectionReason(assignment.getRejectionReason())
                .build();
    }

    public static ChangeRequestResponseDTO toResponseDTO(RoomAssignmentChangeRequest request) {
        return ChangeRequestResponseDTO.builder()
                .id(request.getId())
                .assignmentId(request.getAssignment().getId())
                .professionalId(request.getRequestedBy().getId())
                .professionalName(request.getRequestedBy().getFullName())
                .professionalEmail(request.getRequestedBy().getUserAccount().getEmail())
                .changeType(request.getChangeType())
                .status(request.getStatus())
                .requestReason(request.getRequestReason())
                .proposedWeekday(request.getProposedWeekday())
                .proposedStartTime(request.getProposedStartTime())
                .proposedEndTime(request.getProposedEndTime())
                .reviewedByUserId(request.getReviewedBy() != null ? request.getReviewedBy().getId() : null)
                .reviewedByEmail(request.getReviewedBy() != null ? request.getReviewedBy().getEmail() : null)
                .reviewedByName(request.getReviewedBy() != null ? request.getReviewedBy().getFullName() : null)
                .reviewedAt(request.getReviewedAt())
                .responseReason(request.getResponseReason())
                .createdAt(request.getCreatedAt())
                .roomName(request.getAssignment().getRoom().getName())
                .branchName(request.getAssignment().getRoom().getBranch().getName())
                .companyName(request.getAssignment().getRoom().getBranch().getCompany().getName())
                .build();
    }
}

