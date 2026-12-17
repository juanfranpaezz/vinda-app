package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.model.dto.availability.RoomAvailabilityResponseDTO;
import com.vinda.vinda.service.RoomAvailabilityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/**
 * Controlador público para disponibilidad de salas.
 * No requiere autenticación - usado para búsqueda y reserva de turnos.
 *
 * @author VINDA Team
 * @since 2026-02-09
 */
@Slf4j
@RestController
@RequestMapping("/api/public/companies/{companyId}/branches/{branchId}/rooms")
@RequiredArgsConstructor
@Tag(name = "Public Room Availability", description = "Consulta pública de disponibilidad de salas")
public class PublicRoomAvailabilityController {

    private final RoomAvailabilityService roomAvailabilityService;

    /**
     * Obtiene los slots disponibles de una sala en una fecha específica.
     * Cada slot incluye los profesionales disponibles en ese horario.
     *
     * @param companyId ID de la empresa
     * @param branchId ID de la sucursal
     * @param roomId ID de la sala
     * @param date Fecha a consultar
     * @param slotMinutes Duración de cada slot (default 45)
     * @return Lista de slots con profesionales disponibles
     */
    @GetMapping("/{roomId}/availability")
    @Operation(summary = "Obtener disponibilidad de una sala",
               description = "Devuelve los slots disponibles de una sala en una fecha, " +
                           "incluyendo qué profesionales están disponibles en cada slot")
    public ResponseEntity<RoomAvailabilityResponseDTO> getRoomAvailability(
            @PathVariable Long companyId,
            @PathVariable Long branchId,
            @PathVariable Long roomId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false, defaultValue = "45") Integer slotMinutes) {

        log.info("Getting room availability: company={}, branch={}, room={}, date={}, slotMinutes={}",
                companyId, branchId, roomId, date, slotMinutes);

        RoomAvailabilityResponseDTO response = roomAvailabilityService
                .getRoomAvailability(companyId, branchId, roomId, date, slotMinutes);

        log.info("Found {} available slots for room {}", response.getSlots().size(), roomId);
        return ResponseEntity.ok(response);
    }
}
