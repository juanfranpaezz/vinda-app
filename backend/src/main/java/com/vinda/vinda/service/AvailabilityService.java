package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.schedule.AvailableSlotDTO;
import com.vinda.vinda.model.entity.ProfessionalProfile;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface AvailabilityService {
    
    /**
     * Calculate available time slots for a professional on a specific date.
     * Combines base schedule + extra slots - blocked slots - existing appointments.
     * 
     * @param professional The professional profile
     * @param date The date to calculate availability for
     * @param slotMinutes Duration of each slot in minutes
     * @return List of available time slots
     */
    List<AvailableSlotDTO> getAvailableSlots(ProfessionalProfile professional,
                                             LocalDate date,
                                             Integer slotMinutes);
    
    /**
     * Check if a specific time slot is available (not blocked and not overlapping with appointments).
     * 
     * @param professional The professional profile
     * @param date The date
     * @param startTime Start time of the slot
     * @param endTime End time of the slot
     * @return true if the slot is available
     */
    boolean isSlotAvailable(ProfessionalProfile professional,
                           LocalDate date,
                           java.time.LocalTime startTime,
                           java.time.LocalTime endTime);

    /**
     * V1.0: Calcula disponibilidad dinámica para múltiples servicios.
     * 
     * Lógica:
     * 1. Profesional carga múltiples servicios (A, B, C) con duraciones distintas
     * 2. Hasta que no se reserve, todos los horarios son "posibles"
     * 3. Al reservar servicio A, los otros horarios se recalculan automáticamente
     * 4. El recálculo considera:
     *    - Duración del servicio reservado
     *    ✅ V17: Eliminado breakAfterMinutes - los servicios no tienen descanso
     *    - Horarios de cierre (no exceder límite)
     * 
     * @param professional Profesional
     * @param date Fecha
     * @param services Lista de servicios del profesional
     * @return Mapa de serviceId -> lista de slots disponibles
     */
    Map<Long, List<AvailableSlotDTO>> getDynamicAvailabilitySlotsForMultipleServices(
            ProfessionalProfile professional,
            LocalDate date,
            List<com.vinda.vinda.model.entity.Service> services);

    /**
     * V1.0: Calcula disponibilidad dinámica para UN servicio específico.
     * Considera appointments confirmados del día para ajustar los horarios.
     * 
     * @param professional Profesional
     * @param date Fecha
     * @param service Servicio específico
     * @return Lista de slots disponibles para ese servicio
     */
    List<AvailableSlotDTO> getDynamicAvailabilitySlotsForService(
            ProfessionalProfile professional,
            LocalDate date,
            com.vinda.vinda.model.entity.Service service);

    /**
     * Calcula disponibilidad dinámica con buffer entre turnos.
     * Usado cuando isDynamicSlots = true para un profesional.
     *
     * @param professional Profesional
     * @param date Fecha
     * @param service Servicio específico
     * @param bufferMinutes Minutos de descanso entre turnos
     * @return Lista de slots disponibles
     */
    List<AvailableSlotDTO> getDynamicSlotsWithBuffer(
            ProfessionalProfile professional,
            LocalDate date,
            com.vinda.vinda.model.entity.Service service,
            int bufferMinutes);

    /**
     * Calcula disponibilidad dinámica con buffer para múltiples servicios.
     */
    Map<Long, List<AvailableSlotDTO>> getDynamicSlotsWithBufferForMultipleServices(
            ProfessionalProfile professional,
            LocalDate date,
            List<com.vinda.vinda.model.entity.Service> services,
            int bufferMinutes);
}

