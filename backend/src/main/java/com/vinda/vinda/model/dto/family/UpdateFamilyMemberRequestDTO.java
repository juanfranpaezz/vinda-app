package com.vinda.vinda.model.dto.family;

import com.vinda.vinda.model.enums.FamilyRelationship;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * DTO para actualizar datos de un familiar dependiente.
 * Todos los campos son opcionales (patch parcial).
 *
 * @author VINDA Team
 * @since 2026-02-19 (V1.0 - #8 Hijos/Familiares)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UpdateFamilyMemberRequestDTO {

    @Size(max = 100, message = "El nombre no puede superar 100 caracteres")
    private String name;

    @Size(max = 100, message = "El apellido no puede superar 100 caracteres")
    private String surname;

    @Size(max = 255, message = "El email no puede superar 255 caracteres")
    private String email;

    @Size(max = 20, message = "El teléfono no puede superar 20 caracteres")
    @Pattern(regexp = "^$|^[0-9+\\-() ]{3,20}$", message = "El teléfono solo puede contener números, +, -, (, ) y espacios")
    private String phone;

    private LocalDate birthdate;

    private FamilyRelationship relationship;

    private Boolean isMinor;

    /**
     * Actualiza el nivel de acceso del tutor sobre este familiar.
     * TRUE  → gestión completa (reservar, cancelar, ver calendario).
     * FALSE → solo ver el calendario.
     * NULL  → no modificar.
     */
    private Boolean isDependent;
}

