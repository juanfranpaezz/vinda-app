package com.vinda.vinda.model.dto.owner;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para registro de dueño de empresa.
 * 
 * Aplica Builder Pattern para construcción flexible.
 * Aplica Bean Validation para validación de datos.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OwnerRegisterDTO {

    @NotBlank(message = "El email es obligatorio")
    @Email(message = "El email debe tener un formato válido")
    private String email;

    @NotBlank(message = "La contraseña es obligatoria")
    @Size(min = 8, message = "La contraseña debe tener al menos 8 caracteres")
    private String password;

    @NotBlank(message = "El nombre completo es obligatorio")
    @Size(min = 2, max = 100, message = "El nombre debe tener entre 2 y 100 caracteres")
    private String fullName;

    @NotBlank(message = "El teléfono es obligatorio")
    @Pattern(
        regexp = "^\\+54[\\s\\-().0-9]{9,20}$",
        message = "El teléfono debe tener formato argentino: +54 seguido de 10 u 11 dígitos (ej: +54 11 1234-5678)"
    )
    private String phone;

    // Ley 25.326 Art 5.2 — explicit informed consent required at registration (OR-07)
    @NotNull(message = "Debés aceptar los Términos y Condiciones para registrarte")
    @Min(value = 1, message = "Versión de Términos inválida")
    private Integer acceptedTosVersion;

    @NotNull(message = "Debés aceptar la Política de Privacidad para registrarte")
    @Min(value = 1, message = "Versión de Política de Privacidad inválida")
    private Integer acceptedPrivacyVersion;
}

