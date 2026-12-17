package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.availability.BranchServiceAvailabilityDTO;
import com.vinda.vinda.model.dto.professional.ProfessionalBasicDTO;

import java.time.LocalDate;
import java.util.List;

/**
 * Servicio para calcular disponibilidad agregada de sucursales.
 * NO expone salas individuales, solo slots agregados por fecha/hora.
 */
public interface BranchAvailabilityService {

    /**
     * Obtiene disponibilidad agregada de una sucursal para un servicio.
     * Los slots están agrupados por fecha/hora, mostrando cuántas opciones (profesional+sala) hay disponibles.
     * 
     * @param branchId ID de la sucursal
     * @param serviceId ID del servicio
     * @param professionalId (opcional) ID del profesional para filtrar
     * @param startDate Fecha de inicio
     * @param endDate Fecha de fin
     * @return DTO con lista de slots agregados
     */
    BranchServiceAvailabilityDTO getAggregatedAvailability(
            Long branchId,
            Long serviceId,
            Long professionalId,
            LocalDate startDate,
            LocalDate endDate
    );

    /**
     * Obtiene lista de profesionales que ofrecen un servicio en una sucursal.
     * 
     * @param branchId ID de la sucursal
     * @param serviceId ID del servicio
     * @return Lista de profesionales básicos
     */
    List<ProfessionalBasicDTO> getProfessionalsForService(Long branchId, Long serviceId);

    /**
     * Obtiene horarios agregados de los profesionales que ofrecen un servicio en una sucursal.
     * Combina los horarios de todos los profesionales y muestra el rango agregado por día de la semana.
     * 
     * @param branchId ID de la sucursal
     * @param serviceId ID del servicio
     * @param professionalId (opcional) ID del profesional para filtrar
     * @return DTO con horarios agregados por día de la semana
     */
    com.vinda.vinda.model.dto.availability.AggregatedScheduleDTO getAggregatedSchedules(
            Long branchId,
            Long serviceId,
            Long professionalId
    );
}

