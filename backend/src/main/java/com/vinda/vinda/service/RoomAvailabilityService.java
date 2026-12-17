package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.availability.RoomAvailabilityResponseDTO;

import java.time.LocalDate;

/**
 * Servicio para calcular disponibilidad de salas.
 * 
 * @author VINDA Team
 * @since 2026-02-09
 */
public interface RoomAvailabilityService {
    
    /**
     * Obtiene los slots disponibles de una sala en una fecha específica.
     * Cada slot incluye los profesionales que están disponibles en ese horario.
     * 
     * @param companyId ID de la empresa
     * @param branchId ID de la sucursal
     * @param roomId ID de la sala
     * @param date Fecha a consultar
     * @param slotMinutes Duración de cada slot en minutos
     * @return Respuesta con slots y profesionales disponibles
     */
    RoomAvailabilityResponseDTO getRoomAvailability(
            Long companyId, 
            Long branchId, 
            Long roomId, 
            LocalDate date, 
            Integer slotMinutes
    );
}

