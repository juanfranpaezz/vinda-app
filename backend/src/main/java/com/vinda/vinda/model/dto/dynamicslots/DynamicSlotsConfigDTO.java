package com.vinda.vinda.model.dto.dynamicslots;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DynamicSlotsConfigDTO {
    private Long assignmentId;
    private Long professionalId;
    private String professionalName;
    private Long branchId;
    private String branchName;

    /**
     * @JsonProperty OBLIGATORIO — boolean isXxx con Lombok serializa como "dynamicSlots" sin esto.
     * Patrón ya ocurrió 3 veces en el repo (TierPreview, OnboardingChat, TeamMember).
     */
    @JsonProperty("isDynamicSlots")
    private Boolean isDynamicSlots;

    private Integer bufferMinutesBetweenAppointments;
    private LocalDateTime dynamicSlotsActivatedAt;

    /**
     * Reglas de horario por servicio — incluidas en la respuesta del GET para
     * que el modal de perfil pueda mostrar la configuración completa sin un
     * request extra. Puede ser null (cuando se construye el DTO sin rules,
     * ej: enable/disable/updateBuffer).
     */
    @Builder.Default
    private List<ProfessionalScheduleRulesDTO.ServiceRulesResponseItem> serviceRules = new ArrayList<>();
}
