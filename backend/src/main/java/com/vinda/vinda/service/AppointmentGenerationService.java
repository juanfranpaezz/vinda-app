package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.appointment.GenerateAppointmentsDTO;
import com.vinda.vinda.model.dto.appointment.GenerateAppointmentsResponseDTO;
import com.vinda.vinda.model.dto.appointment.SingleAppointmentDTO;

/**
 * Servicio para generación masiva de appointments (turnos disponibles).
 * 
 * Este servicio simplifica la arquitectura eliminando la necesidad de templates:
 * - Los turnos se crean directamente con status=AVAILABLE
 * - Se pueden reservar cambiando status a CONFIRMED
 * - Se pueden eliminar masivamente por batch_id
 */
public interface AppointmentGenerationService {
    
    /**
     * Genera appointments masivamente para una sala.
     * 
     * @param roomId ID de la sala
     * @param dto Configuración de generación
     * @return Resumen de appointments creados
     */
    GenerateAppointmentsResponseDTO generateAppointments(Long roomId, GenerateAppointmentsDTO dto);
    
    /**
     * Elimina appointments de un lote específico que estén disponibles.
     * 
     * @param roomId ID de la sala
     * @param batchId ID del lote a eliminar
     * @return Cantidad de appointments eliminados
     */
    int deleteAppointmentsByBatch(Long roomId, String batchId);
    
    /**
     * Obtiene vista previa de cuántos appointments se generarían.
     * 
     * @param roomId ID de la sala
     * @param dto Configuración de generación
     * @return Resumen sin crear appointments
     */
    GenerateAppointmentsResponseDTO previewGeneration(Long roomId, GenerateAppointmentsDTO dto);
    
    /**
     * Crea un appointment único para una fecha y hora específica.
     * 
     * @param roomId ID de la sala
     * @param dto Datos del appointment único
     * @return Resumen de appointment creado
     */
    GenerateAppointmentsResponseDTO createSingleAppointment(Long roomId, SingleAppointmentDTO dto);
    
    /**
     * Obtiene vista previa de edición masiva de appointments.
     * 
     * @param roomId ID de la sala
     * @param request Filtros y cambios a aplicar
     * @return Preview con estadísticas y validaciones
     */
    com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO previewBulkEdit(
            Long roomId, 
            com.vinda.vinda.model.dto.appointment.BulkEditRequestDTO request);
    
    /**
     * Aplica edición masiva de appointments.
     * 
     * @param roomId ID de la sala
     * @param request Filtros y cambios a aplicar
     * @return Resumen de cambios aplicados
     */
    com.vinda.vinda.model.dto.appointment.BulkEditPreviewDTO applyBulkEdit(
            Long roomId, 
            com.vinda.vinda.model.dto.appointment.BulkEditRequestDTO request);
}

