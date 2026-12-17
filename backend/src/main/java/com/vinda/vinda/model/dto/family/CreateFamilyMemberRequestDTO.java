package com.vinda.vinda.model.dto.family;

import com.vinda.vinda.model.enums.FamilyRelationship;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * DTO para crear un nuevo familiar dependiente.
 *
 * @author VINDA Team
 * @since 2026-02-19 (V1.0 - #8 Hijos/Familiares)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateFamilyMemberRequestDTO {

    /**
     * Nombre del familiar. Opcional si el email pertenece a una cuenta VINDA:
     * en ese caso el nombre visible se tomará del UserAccount vinculado una vez aceptado.
     */
    @Size(max = 100, message = "El nombre no puede superar 100 caracteres")
    private String name;

    /** Apellido del familiar. Opcional bajo las mismas condiciones que name. */
    @Size(max = 100, message = "El apellido no puede superar 100 caracteres")
    private String surname;

    @Size(max = 255, message = "El email no puede superar 255 caracteres")
    private String email;

    @Size(max = 20, message = "El teléfono no puede superar 20 caracteres")
    @Pattern(regexp = "^$|^[0-9+\\-() ]{3,20}$", message = "El teléfono solo puede contener números, +, -, (, ) y espacios")
    private String phone;

    @PastOrPresent(message = "La fecha de nacimiento no puede ser futura")
    private LocalDate birthdate;

    // Opcional: si no se envía, el servicio asigna FamilyRelationship.OTHER por defecto
    private FamilyRelationship relationship;

    /** TRUE si el familiar es menor de edad. */
    private Boolean isMinor;

    /**
     * TRUE  → el tutor tendrá gestión completa (reservar, cancelar, ver calendario).
     * FALSE → el tutor solo podrá VER el calendario del familiar.
     *
     * Aplica cuando el familiar NO tiene cuenta VINDA (DIRECT).
     * Si tiene cuenta, el familiar lo confirma/rechaza desde su propio perfil.
     */
    @Builder.Default
    private Boolean isDependent = false;

    /**
     * C03-14 (2026-04-25): MANDATORY when {@code isMinor=true}. The tutor confirms
     * under sworn declaration to be the legal parent/tutor of the minor. Backend
     * MUST reject the request with 422 if this is null/false while isMinor=true.
     * The acknowledgement is persisted in {@code FamilyMemberTutorConsent}.
     */
    private Boolean parentalConsentAcknowledged;
}

