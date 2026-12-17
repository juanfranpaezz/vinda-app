package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.model.dto.availability.BranchServiceAvailabilityDTO;
import com.vinda.vinda.model.dto.professional.ProfessionalBasicDTO;
import com.vinda.vinda.service.BranchAvailabilityService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Controller público para consultar disponibilidad agregada de sucursales.
 * NO expone salas individuales, solo slots agregados por fecha/hora.
 */
@RestController
@RequestMapping("/api/availability")
@RequiredArgsConstructor
@Slf4j
public class PublicBranchAvailabilityController {

    private final BranchAvailabilityService branchAvailabilityService;

    /**
     * Obtiene disponibilidad agregada de una sucursal para un servicio específico.
     * Los slots están agrupados por fecha/hora SIN mostrar salas individuales.
     * 
     * GET /api/availability/branch/{branchId}/service/{serviceId}
     * 
     * @param branchId ID de la sucursal
     * @param serviceId ID del servicio
     * @param professionalId (opcional) Filtrar por profesional específico
     * @param startDate Fecha inicio (YYYY-MM-DD)
     * @param endDate Fecha fin (YYYY-MM-DD)
     */
    @GetMapping("/branch/{branchId}/service/{serviceId}")
    public ResponseEntity<BranchServiceAvailabilityDTO> getBranchServiceAvailability(
            @PathVariable Long branchId,
            @PathVariable Long serviceId,
            @RequestParam(required = false) Long professionalId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        log.info("[INFO][AVAILABILITY] Branch: {}, Service: {}, Professional: {}, Range: {} to {}", 
                 branchId, serviceId, professionalId, startDate, endDate);
        
        BranchServiceAvailabilityDTO availability = branchAvailabilityService
                .getAggregatedAvailability(branchId, serviceId, professionalId, startDate, endDate);
        
        log.info("[INFO][AVAILABILITY] Found {} slots", availability.getSlots().size());
        
        return ResponseEntity.ok(availability);
    }

    /**
     * Obtiene lista de profesionales que ofrecen un servicio en una sucursal.
     * 
     * GET /api/availability/branch/{branchId}/service/{serviceId}/professionals
     */
    @GetMapping("/branch/{branchId}/service/{serviceId}/professionals")
    public ResponseEntity<List<ProfessionalBasicDTO>> getBranchServiceProfessionals(
            @PathVariable Long branchId,
            @PathVariable Long serviceId
    ) {
        log.info("[INFO][AVAILABILITY] Getting professionals for branch: {}, service: {}", branchId, serviceId);
        
        List<ProfessionalBasicDTO> professionals = branchAvailabilityService
                .getProfessionalsForService(branchId, serviceId);
        
        log.info("[INFO][AVAILABILITY] Found {} professionals", professionals.size());
        
        return ResponseEntity.ok(professionals);
    }

    /**
     * Obtiene horarios agregados de los profesionales que ofrecen un servicio en una sucursal.
     * Combina los horarios de todos los profesionales y muestra el rango agregado por día de la semana.
     * 
     * GET /api/availability/branch/{branchId}/service/{serviceId}/schedules
     * 
     * @param branchId ID de la sucursal
     * @param serviceId ID del servicio
     * @param professionalId (opcional) Filtrar por profesional específico
     */
    @GetMapping("/branch/{branchId}/service/{serviceId}/schedules")
    public ResponseEntity<com.vinda.vinda.model.dto.availability.AggregatedScheduleDTO> getBranchServiceSchedules(
            @PathVariable Long branchId,
            @PathVariable Long serviceId,
            @RequestParam(required = false) Long professionalId
    ) {
        log.info("[INFO][SCHEDULE] Getting schedules: branch={}, service={}, professional={}",
                 branchId, serviceId, professionalId);
        
        com.vinda.vinda.model.dto.availability.AggregatedScheduleDTO schedules = branchAvailabilityService
                .getAggregatedSchedules(branchId, serviceId, professionalId);
        
        log.info("[INFO][SCHEDULE] Found {} schedule days", schedules.getSchedules().size());
        
        return ResponseEntity.ok(schedules);
    }
}

