package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.ProfessionalRoomAssignment;
import com.vinda.vinda.model.entity.RoomAssignmentChangeRequest;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AssignmentChangeType;

import java.time.LocalTime;
import java.util.List;

/**
 * Servicio para gestión de asignaciones de profesionales a salas.
 * 
 * Responsabilidades (Single Responsibility Principle):
 * - CRUD de asignaciones
 * - Workflow de aceptación/rechazo
 * - Sincronización con calendario del profesional
 * - Gestión de solicitudes de cambio
 * 
 * Aplica varios patrones:
 * - State Pattern: manejo de estados de asignación
 * - Observer Pattern: notificaciones en cambios de estado
 * - Command Pattern: solicitudes de cambio como comandos
 */
public interface ProfessionalRoomAssignmentService {

    // ============================================================
    // CRUD Básico
    // ============================================================

    /**
     * Crea una nueva asignación de profesional a sala.
     * 
     * FLUJO:
     * 1. Valida que room y professional existan
     * 2. Crea assignment con status = PENDING
     * 3. Envía notificación ROOM_SCHEDULE_ASSIGNED al profesional
     * 4. Retorna assignment creado
     * 
     * @param roomId ID de la sala
     * @param professionalId ID del profesional
     * @param weekday Día de la semana (1-7) - nullable
     * @param startTime Hora inicio - nullable
     * @param endTime Hora fin - nullable
     * @param assignedBy Usuario que crea la asignación
     * @return Asignación creada
     */
    ProfessionalRoomAssignment createAssignment(
            Long roomId,
            Long professionalId,
            com.vinda.vinda.model.enums.Weekday weekday,
            LocalTime startTime,
            LocalTime endTime,
            UserAccount assignedBy
    );

    /**
     * Obtiene todas las asignaciones de un profesional (cualquier estado).
     */
    List<ProfessionalRoomAssignment> getAssignmentsByProfessional(Long professionalId);

    /**
     * Obtiene asignaciones pendientes de un profesional.
     */
    List<ProfessionalRoomAssignment> getPendingAssignmentsByProfessional(Long professionalId);

    /**
     * Obtiene asignaciones aceptadas de un profesional.
     */
    List<ProfessionalRoomAssignment> getAcceptedAssignmentsByProfessional(Long professionalId);

    /**
     * Obtiene todas las asignaciones de una sala.
     */
    List<ProfessionalRoomAssignment> getAssignmentsByRoom(Long roomId);

    /**
     * Obtiene un assignment por ID.
     */
    ProfessionalRoomAssignment findById(Long assignmentId);

    // ============================================================
    // Workflow: Aceptar/Rechazar
    // ============================================================

    /**
     * Profesional acepta asignación.
     * 
     * FLUJO:
     * 1. Valida que assignment está PENDING
     * 2. Valida que el profesional es el dueño
     * 3. Cambia status a ACCEPTED
     * 4. Llama a syncToCalendar() → crea ProfessionalSchedule
     * 5. Envía notificación ROOM_ASSIGNMENT_ACCEPTED al owner
     * 
     * @param assignmentId ID de la asignación
     * @param professionalId ID del profesional (validación)
     * @return Assignment actualizado
     */
    ProfessionalRoomAssignment acceptAssignment(Long assignmentId, Long professionalId);

    /**
     * Profesional rechaza asignación.
     * 
     * FLUJO:
     * 1. Valida que assignment está PENDING
     * 2. Valida que el profesional es el dueño
     * 3. Cambia status a REJECTED
     * 4. Guarda razón del rechazo
     * 5. Envía notificación ROOM_ASSIGNMENT_REJECTED al owner
     * 
     * @param assignmentId ID de la asignación
     * @param professionalId ID del profesional (validación)
     * @param reason Razón del rechazo
     * @return Assignment actualizado
     */
    ProfessionalRoomAssignment rejectAssignment(Long assignmentId, Long professionalId, String reason);

    /**
     * Owner cancela asignación.
     * 
     * FLUJO:
     * 1. Cambia status a CANCELLED
     * 2. Si estaba ACCEPTED, remueve de calendario (removeFromCalendar)
     * 3. Envía notificación al profesional
     * 
     * @param assignmentId ID de la asignación
     * @param ownerId ID del owner (validación)
     * @return Assignment actualizado
     */
    ProfessionalRoomAssignment cancelAssignment(Long assignmentId, Long ownerId);

    // ============================================================
    // Sincronización con Calendario
    // ============================================================

    /**
     * Sincroniza assignment al calendario del profesional.
     * Crea entrada en ProfessionalSchedule con:
     * - source = "ROOM_ASSIGNMENT"
     * - isEditable = false
     * - roomAssignmentId = assignmentId
     * 
     * @param assignmentId ID de la asignación
     */
    void syncToCalendar(Long assignmentId);

    /**
     * Remueve horarios del calendario que provienen de este assignment.
     * Busca ProfessionalSchedule donde roomAssignmentId = assignmentId y los elimina.
     * 
     * @param assignmentId ID de la asignación
     */
    void removeFromCalendar(Long assignmentId);

    // ============================================================
    // Solicitudes de Cambio
    // ============================================================

    /**
     * Profesional solicita cambio en asignación.
     * 
     * FLUJO:
     * 1. Valida que assignment está ACCEPTED
     * 2. Valida que el profesional es el dueño
     * 3. Crea RoomAssignmentChangeRequest con status = PENDING
     * 4. Envía notificación ROOM_ASSIGNMENT_CHANGE_REQUESTED al owner
     * 
     * @param assignmentId ID de la asignación
     * @param professionalId ID del profesional
     * @param changeType Tipo de cambio (CANCEL, MODIFY_TIME, REMOVE_DAY)
     * @param reason Razón de la solicitud
     * @param proposedWeekday Día propuesto (si aplica)
     * @param proposedStartTime Hora inicio propuesta (si aplica)
     * @param proposedEndTime Hora fin propuesta (si aplica)
     * @return Solicitud creada
     */
    RoomAssignmentChangeRequest requestChange(
            Long assignmentId,
            Long professionalId,
            AssignmentChangeType changeType,
            String reason,
            com.vinda.vinda.model.enums.Weekday proposedWeekday,
            LocalTime proposedStartTime,
            LocalTime proposedEndTime
    );

    /**
     * Owner aprueba solicitud de cambio.
     * 
     * FLUJO:
     * 1. Valida que request está PENDING
     * 2. Marca request como APPROVED
     * 3. Aplica el cambio según tipo:
     *    - CANCEL → cancelAssignment()
     *    - MODIFY_TIME → actualiza assignment + syncToCalendar()
     *    - REMOVE_DAY → elimina assignment + removeFromCalendar()
     * 4. Envía notificación ROOM_ASSIGNMENT_CHANGE_APPROVED al profesional
     * 
     * @param requestId ID de la solicitud
     * @param ownerId ID del owner (validación)
     * @param responseReason Razón de aprobación (opcional)
     */
    void approveChangeRequest(Long requestId, Long ownerId, String responseReason);

    /**
     * Owner rechaza solicitud de cambio.
     * 
     * FLUJO:
     * 1. Valida que request está PENDING
     * 2. Marca request como REJECTED
     * 3. Guarda razón del rechazo
     * 4. Envía notificación ROOM_ASSIGNMENT_CHANGE_REJECTED al profesional
     * 
     * @param requestId ID de la solicitud
     * @param ownerId ID del owner (validación)
     * @param responseReason Razón de rechazo (obligatorio)
     */
    void rejectChangeRequest(Long requestId, Long ownerId, String responseReason);

    /**
     * Obtiene solicitudes pendientes de una asignación.
     */
    List<RoomAssignmentChangeRequest> getPendingChangeRequests(Long assignmentId);

    /**
     * Obtiene todas las solicitudes de cambio de un profesional.
     */
    List<RoomAssignmentChangeRequest> getChangeRequestsByProfessional(Long professionalId);

    /**
     * Obtiene todas las solicitudes pendientes de rooms de una empresa.
     */
    List<RoomAssignmentChangeRequest> getPendingChangeRequestsByCompany(Long companyId);
}

