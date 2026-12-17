package com.vinda.vinda.model.dto.professional;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalResponseDTO {
    /**
     * ID canónico = ProfessionalProfile.id (NO UserAccount.id).
     *
     * BUG FIX 2026-05-30 (G4 "Ver Horarios" empty state): el endpoint
     * GET /api/owner/rooms/{roomId}/assigned-professionals devolvía aquí
     * UserAccount.id (variant divergente vs el resto del repo, que usa
     * ProfessionalProfile.id — ej. ProfessionalProfileServiceImpl.mapToDTO).
     * Resultado: RoomScheduleModal pasaba ese id a dynamicSlotsAPI.getConfig(),
     * que internamente hace findAssignment(professionalId, companyId) contra
     * ProfessionalCompanyAssignment.professional_id (FK a ProfessionalProfile),
     * tiraba 404 y el frontend caía al viewer clásico que mostraba "No hay
     * horarios configurados" aunque las rules estuvieran guardadas.
     *
     * Invariant V1.0+: este `id` SIEMPRE es ProfessionalProfile.id. Si un
     * consumidor necesita el UserAccount.id, ver el campo dedicado
     * `userAccountId` (default null para back-compat — populated solo donde
     * el endpoint lo conoce).
     */
    private Long id;

    /**
     * UserAccount.id del profesional (login id). Populated por endpoints
     * que históricamente devolvían este valor en `id`. Permite a consumidores
     * legacy seguir accediéndolo sin romper el contrato canónico de `id`.
     * Null si el endpoint no lo informa.
     */
    private Long userAccountId;

    private String fullName;
    private String phone;
    private String bio;
    private String avatarUrl;
    private Integer defaultSlotMinutes;
    private String timezone;
    private Integer minHoursBeforeChangeOrCancel;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

