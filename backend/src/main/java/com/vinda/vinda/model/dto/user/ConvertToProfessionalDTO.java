package com.vinda.vinda.model.dto.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para convertir un paciente en profesional.
 * Aplica Builder Pattern para construcción flexible.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ConvertToProfessionalDTO {

    @NotBlank(message = "El nombre completo es obligatorio")
    @Size(min = 2, max = 100, message = "El nombre debe tener entre 2 y 100 caracteres")
    private String fullName;

    private String phone;

    private String bio;

    @Builder.Default
    private Integer defaultSlotMinutes = 45;

    @Builder.Default
    private String timezone = "America/Argentina/Buenos_Aires";
}

