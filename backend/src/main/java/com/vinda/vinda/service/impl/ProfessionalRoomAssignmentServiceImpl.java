package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.assignment.AssignmentNotFoundException;
import com.vinda.vinda.exception.assignment.InvalidAssignmentStateException;
import com.vinda.vinda.exception.assignment.UnauthorizedAssignmentAccessException;
import com.vinda.vinda.exception.request.ChangeRequestNotFoundException;
import com.vinda.vinda.exception.request.InvalidRequestStateException;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AssignmentStatus;
import com.vinda.vinda.model.enums.AssignmentChangeType;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.model.enums.AssignmentChangeStatus;
import com.vinda.vinda.model.enums.ScheduleSource;
import com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalScheduleRepository;
import com.vinda.vinda.repository.RoomAssignmentChangeRequestRepository;
import com.vinda.vinda.service.*;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Implementación del servicio de asignaciones de sala.
 * 
 * Aplica patrones:
 * - Transaction Script: cada método es una transacción completa
 * - Observer: notificaciones en cambios de estado
 * - State: validación de transiciones de estado
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProfessionalRoomAssignmentServiceImpl implements ProfessionalRoomAssignmentService {

    private final ProfessionalRoomAssignmentRepository assignmentRepository;
    private final ProfessionalScheduleRepository scheduleRepository;
    private final RoomAssignmentChangeRequestRepository changeRequestRepository;
    private final RoomService roomService;
    private final ProfessionalProfileService professionalProfileService;
    private final UserAccountService userAccountService;
    private final RealTimeNotificationService notificationService;
    private final com.vinda.vinda.repository.ProfessionalSchedulePermissionRepository schedulePermissionRepository; // ✅ NUEVO
    private final com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository; // ✅ NUEVO
    private final SecurityUtils securityUtils;

    // ============================================================
    // CRUD Básico
    // ============================================================

    @Override
    @Transactional
    public ProfessionalRoomAssignment createAssignment(
            Long roomId,
            Long professionalId,
            com.vinda.vinda.model.enums.Weekday weekday,
            LocalTime startTime,
            LocalTime endTime,
            UserAccount assignedBy
    ) {
        log.info("Creating room assignment: room={}, professional={}, weekday={}", 
                roomId, professionalId, weekday);

        // 1. Validar que room y professional existan
        Room room = roomService.findById(roomId);
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);

        // 1.1. ✅ NUEVO: Verificar permiso de gestión de horarios del profesional en esta empresa
        boolean allowsFullManagement = checkScheduleManagementPermission(professional, room.getBranch().getCompany());
        log.info("Professional {} allowsFullManagement in company {}: {}", 
                professionalId, room.getBranch().getCompany().getId(), allowsFullManagement);

        // 2. Decidir el estado inicial basado en el permiso
        AssignmentStatus initialStatus;
        LocalDateTime acceptedAt = null;
        
        if (allowsFullManagement) {
            // ✅ Si permite gestión completa → Auto-aceptar
            initialStatus = AssignmentStatus.ACCEPTED;
            acceptedAt = TimezoneUtils.nowDateTimeFallback();
            log.info("Auto-accepting assignment for professional {} (allows full management)", professionalId);
        } else {
            // ⚠️ Si NO permite → Crear como PENDING (requiere aceptación manual)
            initialStatus = AssignmentStatus.PENDING;
            log.info("Creating PENDING assignment for professional {} (requires manual acceptance)", professionalId);
        }

        // 3. Crear assignment con el estado apropiado
        ProfessionalRoomAssignment assignment = ProfessionalRoomAssignment.builder()
                .room(room)
                .professional(professional)
                .weekday(weekday)
                .startTime(startTime)
                .endTime(endTime)
                .status(initialStatus) // ✅ Condicional basado en permiso
                .assignedBy(assignedBy)
                .acceptedAt(acceptedAt) // ✅ Setear si auto-acepta
                .isActive(true)
                .autoSyncedToSchedule(false)
                .build();

        assignment = assignmentRepository.save(assignment);

        // 4. Si auto-aceptó, sincronizar inmediatamente al calendario
        if (initialStatus == AssignmentStatus.ACCEPTED) {
            log.info("Auto-accepted: syncing assignment {} to calendar", assignment.getId());
            syncToCalendar(assignment.getId());
        } else {
            // Si es PENDING, enviar notificación al profesional para que acepte
            log.info("PENDING: sending notification to professional for assignment {}", assignment.getId());
            sendAssignmentNotification(assignment, professional.getUserAccount());
        }

        log.info("Assignment created with ID={}, status={}", assignment.getId(), initialStatus);
        return assignment;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProfessionalRoomAssignment> getAssignmentsByProfessional(Long professionalId) {
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        return assignmentRepository.findByProfessional(professional);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProfessionalRoomAssignment> getPendingAssignmentsByProfessional(Long professionalId) {
        return assignmentRepository.findPendingByProfessionalId(professionalId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProfessionalRoomAssignment> getAcceptedAssignmentsByProfessional(Long professionalId) {
        return assignmentRepository.findAcceptedByProfessionalId(professionalId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProfessionalRoomAssignment> getAssignmentsByRoom(Long roomId) {
        return assignmentRepository.findByRoomId(roomId);
    }

    @Override
    @Transactional(readOnly = true)
    public ProfessionalRoomAssignment findById(Long assignmentId) {
        return assignmentRepository.findById(assignmentId)
                .orElseThrow(() -> new AssignmentNotFoundException("Assignment not found: " + assignmentId));
    }

    // ============================================================
    // Workflow: Aceptar/Rechazar
    // ============================================================

    @Override
    @Transactional
    public ProfessionalRoomAssignment acceptAssignment(Long assignmentId, Long professionalId) {
        log.info("Professional {} accepting assignment {}", professionalId, assignmentId);

        ProfessionalRoomAssignment assignment = findById(assignmentId);

        // Validaciones
        validateProfessionalOwnsAssignment(assignment, professionalId);
        validateAssignmentInState(assignment, AssignmentStatus.PENDING);

        // Cambiar estado
        assignment.setStatus(AssignmentStatus.ACCEPTED);
        assignment.setAcceptedAt(TimezoneUtils.nowDateTimeFallback());
        assignment = assignmentRepository.save(assignment);

        // Sincronizar al calendario
        syncToCalendar(assignment.getId());

        // Notificar al owner
        sendAcceptedNotification(assignment);

        log.info("Assignment {} accepted and synced to calendar", assignmentId);
        return assignment;
    }

    @Override
    @Transactional
    public ProfessionalRoomAssignment rejectAssignment(Long assignmentId, Long professionalId, String reason) {
        log.info("Professional {} rejecting assignment {}", professionalId, assignmentId);

        ProfessionalRoomAssignment assignment = findById(assignmentId);

        // Validaciones
        validateProfessionalOwnsAssignment(assignment, professionalId);
        validateAssignmentInState(assignment, AssignmentStatus.PENDING);

        // Cambiar estado
        assignment.setStatus(AssignmentStatus.REJECTED);
        assignment.setRejectedAt(TimezoneUtils.nowDateTimeFallback());
        assignment.setRejectionReason(reason);
        assignment = assignmentRepository.save(assignment);

        // Notificar al owner
        sendRejectedNotification(assignment);

        log.info("Assignment {} rejected", assignmentId);
        return assignment;
    }

    @Override
    @Transactional
    public ProfessionalRoomAssignment cancelAssignment(Long assignmentId, Long ownerId) {
        log.info("Owner {} cancelling assignment {}", ownerId, assignmentId);

        ProfessionalRoomAssignment assignment = findById(assignmentId);

        UserAccount owner = userAccountService.findById(ownerId);
        Company company = assignment.getRoom().getBranch().getCompany();
        securityUtils.validateCompanyAccess(owner, company);

        boolean wasAccepted = assignment.isAccepted();

        // Cambiar estado
        assignment.setStatus(AssignmentStatus.CANCELLED);
        assignment.setIsActive(false);
        assignment = assignmentRepository.save(assignment);

        // Si estaba aceptado, remover del calendario
        if (wasAccepted) {
            removeFromCalendar(assignment.getId());
        }

        // Notificar al profesional (TODO: implementar notificación de cancelación)

        log.info("Assignment {} cancelled", assignmentId);
        return assignment;
    }

    // ============================================================
    // Sincronización con Calendario
    // ============================================================

    @Override
    @Transactional
    public void syncToCalendar(Long assignmentId) {
        ProfessionalRoomAssignment assignment = findById(assignmentId);

        if (assignment.getAutoSyncedToSchedule()) {
            log.warn("Assignment {} already synced to calendar", assignmentId);
            return;
        }

        log.info("Syncing assignment {} to professional calendar", assignmentId);

        // Crear entrada en ProfessionalSchedule
        ProfessionalSchedule schedule = ProfessionalSchedule.builder()
                .professional(assignment.getProfessional())
                .company(assignment.getRoom().getBranch().getCompany())
                .branch(assignment.getRoom().getBranch())
                .room(assignment.getRoom())
                .weekday(assignment.getWeekday())
                .startTime(assignment.getStartTime())
                .endTime(assignment.getEndTime())
                .source(ScheduleSource.ROOM_ASSIGNMENT)  // ENUM optimizado
                .roomAssignmentId(assignment.getId())
                .isEditable(false)
                .isActive(true)
                .build();

        scheduleRepository.save(schedule);

        // Marcar como sincronizado
        assignment.setAutoSyncedToSchedule(true);
        assignmentRepository.save(assignment);

        log.info("Assignment {} synced successfully", assignmentId);
    }

    @Override
    @Transactional
    public void removeFromCalendar(Long assignmentId) {
        log.info("Removing assignment {} from professional calendar", assignmentId);

        // Buscar todos los ProfessionalSchedule vinculados
        List<ProfessionalSchedule> schedules = scheduleRepository
                .findByRoomAssignmentId(assignmentId);

        if (!schedules.isEmpty()) {
            scheduleRepository.deleteAll(schedules);
            log.info("Removed {} schedule entries for assignment {}", schedules.size(), assignmentId);
        }

        // Actualizar flag
        ProfessionalRoomAssignment assignment = findById(assignmentId);
        assignment.setAutoSyncedToSchedule(false);
        assignmentRepository.save(assignment);
    }

    // ============================================================
    // Solicitudes de Cambio
    // ============================================================

    @Override
    @Transactional
    public RoomAssignmentChangeRequest requestChange(
            Long assignmentId,
            Long professionalId,
            AssignmentChangeType changeType,
            String reason,
            com.vinda.vinda.model.enums.Weekday proposedWeekday,
            LocalTime proposedStartTime,
            LocalTime proposedEndTime
    ) {
        log.info("Professional {} requesting change for assignment {}, type={}", 
                professionalId, assignmentId, changeType);

        ProfessionalRoomAssignment assignment = findById(assignmentId);
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);

        // Validaciones
        validateProfessionalOwnsAssignment(assignment, professionalId);
        if (!assignment.isAccepted()) {
            throw new InvalidAssignmentStateException(
                    "Can only request changes for ACCEPTED assignments");
        }

        // Crear solicitud
        RoomAssignmentChangeRequest request = RoomAssignmentChangeRequest.builder()
                .assignment(assignment)
                .requestedBy(professional)
                .changeType(changeType)
                .status(AssignmentChangeStatus.PENDING)
                .requestReason(reason)
                .proposedWeekday(proposedWeekday)
                .proposedStartTime(proposedStartTime)
                .proposedEndTime(proposedEndTime)
                .build();

        request = changeRequestRepository.save(request);

        // Notificar al owner
        sendChangeRequestedNotification(request);

        log.info("Change request {} created", request.getId());
        return request;
    }

    @Override
    @Transactional
    public void approveChangeRequest(Long requestId, Long ownerId, String responseReason) {
        log.info("Owner {} approving change request {}", ownerId, requestId);

        RoomAssignmentChangeRequest request = findChangeRequestById(requestId);
        UserAccount owner = userAccountService.findById(ownerId);

        // Validar estado
        if (!request.isPending()) {
            throw new InvalidRequestStateException("Can only approve PENDING requests");
        }

        // Marcar como aprobada
        request.approve(owner, responseReason);
        changeRequestRepository.save(request);

        // Aplicar cambio según tipo
        applyChange(request);

        // Notificar al profesional
        sendChangeApprovedNotification(request);

        log.info("Change request {} approved and applied", requestId);
    }

    @Override
    @Transactional
    public void rejectChangeRequest(Long requestId, Long ownerId, String responseReason) {
        log.info("Owner {} rejecting change request {}", ownerId, requestId);

        RoomAssignmentChangeRequest request = findChangeRequestById(requestId);
        UserAccount owner = userAccountService.findById(ownerId);

        // Validar estado
        if (!request.isPending()) {
            throw new InvalidRequestStateException("Can only reject PENDING requests");
        }

        // Marcar como rechazada
        request.reject(owner, responseReason);
        changeRequestRepository.save(request);

        // Notificar al profesional
        sendChangeRejectedNotification(request);

        log.info("Change request {} rejected", requestId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RoomAssignmentChangeRequest> getPendingChangeRequests(Long assignmentId) {
        return changeRequestRepository.findPendingByAssignmentId(assignmentId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RoomAssignmentChangeRequest> getChangeRequestsByProfessional(Long professionalId) {
        return changeRequestRepository.findByProfessionalId(professionalId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RoomAssignmentChangeRequest> getPendingChangeRequestsByCompany(Long companyId) {
        return changeRequestRepository.findPendingByCompanyId(companyId);
    }

    // ============================================================
    // Métodos Privados de Ayuda
    // ============================================================

    private void applyChange(RoomAssignmentChangeRequest request) {
        ProfessionalRoomAssignment assignment = request.getAssignment();

        switch (request.getChangeType()) {
            case CANCEL:
                // Cancelar toda la asignación
                cancelAssignment(assignment.getId(), request.getReviewedBy().getId());
                break;

            case MODIFY_TIME:
                // Actualizar horarios
                assignment.setWeekday(request.getProposedWeekday());
                assignment.setStartTime(request.getProposedStartTime());
                assignment.setEndTime(request.getProposedEndTime());
                assignmentRepository.save(assignment);

                // Re-sincronizar calendario
                removeFromCalendar(assignment.getId());
                syncToCalendar(assignment.getId());
                break;

            case REMOVE_DAY:
                // Si es un día específico, desactivar assignment
                assignment.setIsActive(false);
                assignmentRepository.save(assignment);
                removeFromCalendar(assignment.getId());
                break;
        }
    }

    private RoomAssignmentChangeRequest findChangeRequestById(Long requestId) {
        return changeRequestRepository.findById(requestId)
                .orElseThrow(() -> new ChangeRequestNotFoundException("Change request not found: " + requestId));
    }

    private void validateProfessionalOwnsAssignment(ProfessionalRoomAssignment assignment, Long professionalId) {
        if (!assignment.getProfessional().getId().equals(professionalId)) {
            throw new UnauthorizedAssignmentAccessException(
                    "Professional " + professionalId + " does not own assignment " + assignment.getId());
        }
    }

    private void validateAssignmentInState(ProfessionalRoomAssignment assignment, AssignmentStatus expectedStatus) {
        if (assignment.getStatus() != expectedStatus) {
            throw new InvalidAssignmentStateException(
                    "Assignment " + assignment.getId() + " is in state " + assignment.getStatus() +
                            ", expected " + expectedStatus);
        }
    }

    // ============================================================
    // Notificaciones
    // ============================================================

    private void sendAssignmentNotification(ProfessionalRoomAssignment assignment, UserAccount professional) {
        Map<String, Object> data = new HashMap<>();
        data.put("assignmentId", assignment.getId());
        data.put("roomId", assignment.getRoom().getId());
        data.put("roomName", assignment.getRoom().getName());
        data.put("branchName", assignment.getRoom().getBranch().getName());
        data.put("companyName", assignment.getRoom().getBranch().getCompany().getName());
        data.put("assignedByName", assignment.getAssignedBy().getFullName());
        data.put("assignedByEmail", assignment.getAssignedBy().getEmail());

        if (assignment.getWeekday() != null) {
            data.put("weekdayName", assignment.getWeekday().getDisplayName());
        }
        if (assignment.getStartTime() != null) {
            data.put("startTime", assignment.getStartTime().toString());
        }
        if (assignment.getEndTime() != null) {
            data.put("endTime", assignment.getEndTime().toString());
        }

        notificationService.createAndSendNotification(
                professional,
                NotificationType.ROOM_SCHEDULE_ASSIGNED,
                data
        );
    }

    private void sendAcceptedNotification(ProfessionalRoomAssignment assignment) {
        Map<String, Object> data = new HashMap<>();
        data.put("assignmentId", assignment.getId());
        data.put("professionalName", assignment.getProfessional().getFullName());
        data.put("roomName", assignment.getRoom().getName());
        data.put("branchName", assignment.getRoom().getBranch().getName());

        notificationService.createAndSendNotification(
                assignment.getAssignedBy(),
                NotificationType.ROOM_ASSIGNMENT_ACCEPTED,
                data
        );
    }

    private void sendRejectedNotification(ProfessionalRoomAssignment assignment) {
        Map<String, Object> data = new HashMap<>();
        data.put("assignmentId", assignment.getId());
        data.put("professionalName", assignment.getProfessional().getFullName());
        data.put("roomName", assignment.getRoom().getName());
        data.put("branchName", assignment.getRoom().getBranch().getName());
        data.put("rejectionReason", assignment.getRejectionReason());

        notificationService.createAndSendNotification(
                assignment.getAssignedBy(),
                NotificationType.ROOM_ASSIGNMENT_REJECTED,
                data
        );
    }

    private void sendChangeRequestedNotification(RoomAssignmentChangeRequest request) {
        Map<String, Object> data = new HashMap<>();
        data.put("changeRequestId", request.getId());
        data.put("professionalName", request.getRequestedBy().getFullName());
        data.put("changeType", request.getChangeType().name());
        data.put("roomName", request.getAssignment().getRoom().getName());
        data.put("branchName", request.getAssignment().getRoom().getBranch().getName());
        data.put("requestReason", request.getRequestReason());

        if (request.getChangeType() == AssignmentChangeType.MODIFY_TIME && 
            request.getProposedStartTime() != null) {
            data.put("proposedTime", request.getProposedStartTime() + " - " + request.getProposedEndTime());
        }

        notificationService.createAndSendNotification(
                request.getAssignment().getAssignedBy(),
                NotificationType.ROOM_ASSIGNMENT_CHANGE_REQUESTED,
                data
        );
    }

    private void sendChangeApprovedNotification(RoomAssignmentChangeRequest request) {
        Map<String, Object> data = new HashMap<>();
        data.put("changeRequestId", request.getId());
        data.put("roomName", request.getAssignment().getRoom().getName());
        data.put("branchName", request.getAssignment().getRoom().getBranch().getName());
        data.put("responseReason", request.getResponseReason());
        data.put("appliedChange", getChangeDescription(request));

        notificationService.createAndSendNotification(
                request.getRequestedBy().getUserAccount(),
                NotificationType.ROOM_ASSIGNMENT_CHANGE_APPROVED,
                data
        );
    }

    private void sendChangeRejectedNotification(RoomAssignmentChangeRequest request) {
        Map<String, Object> data = new HashMap<>();
        data.put("changeRequestId", request.getId());
        data.put("roomName", request.getAssignment().getRoom().getName());
        data.put("branchName", request.getAssignment().getRoom().getBranch().getName());
        data.put("responseReason", request.getResponseReason());

        notificationService.createAndSendNotification(
                request.getRequestedBy().getUserAccount(),
                NotificationType.ROOM_ASSIGNMENT_CHANGE_REJECTED,
                data
        );
    }

    private String getChangeDescription(RoomAssignmentChangeRequest request) {
        return switch (request.getChangeType()) {
            case CANCEL -> "Asignación cancelada";
            case MODIFY_TIME -> "Horario modificado a " + request.getProposedStartTime() + " - " + request.getProposedEndTime();
            case REMOVE_DAY -> "Día removido del horario";
        };
    }

    // ============================================================
    // Helper: Verificar Permiso de Gestión de Horarios
    // ============================================================

    /**
     * Verifica si el profesional permite gestión completa de horarios en una empresa.
     * 
     * @param professional Profesional a verificar
     * @param company Empresa en cuestión
     * @return true si permite gestión completa, false si requiere aprobación manual
     */
    private boolean checkScheduleManagementPermission(ProfessionalProfile professional, Company company) {
        log.debug("Checking schedule management permission for professional {} in company {}", 
                professional.getId(), company.getId());
        
        try {
            // 1. Buscar la asignación profesional-empresa
            java.util.Optional<ProfessionalCompanyAssignment> assignmentOpt = 
                professionalCompanyAssignmentRepository.findByProfessionalAndCompanyAndIsActiveTrue(professional, company);
            
            if (assignmentOpt.isEmpty()) {
                log.warn("No active assignment found for professional {} in company {}", 
                        professional.getId(), company.getId());
                return false; // No está en la empresa = no hay permiso
            }
            
            ProfessionalCompanyAssignment assignment = assignmentOpt.get();
            
            // 2. Buscar el permiso de gestión de horarios
            java.util.Optional<ProfessionalSchedulePermission> permissionOpt = 
                schedulePermissionRepository.findByAssignment(assignment);
            
            if (permissionOpt.isEmpty()) {
                log.warn("No schedule permission found for professional {} in company {} (assignment {}). Using default: true", 
                        professional.getId(), company.getId(), assignment.getId());
                // ✅ CAMBIO: Por defecto permitir gestión completa para no romper funcionalidad existente
                // Si el profesional NO configuró explícitamente su preferencia, asumimos que permite
                return true; 
            }
            
            ProfessionalSchedulePermission permission = permissionOpt.get();
            boolean allows = permission.getAllowsFullManagement();
            
            log.info("Schedule permission for professional {} in company {}: allowsFullManagement={}", 
                    professional.getId(), company.getId(), allows);
            
            return allows;
            
        } catch (Exception e) {
            log.error("Error checking schedule management permission: {}", e.getMessage(), e);
            // ✅ CAMBIO: En caso de error, permitir por defecto (menos disruptivo)
            return true;
        }
    }
}

