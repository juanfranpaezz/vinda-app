package com.vinda.vinda.model.dto.consumer;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Consumer registration request (C.6 — D-SEC-5).
 *
 * Phone validated server-side via libphonenumber E.164.
 * Email + phone uniqueness enforced in service layer.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsumerRegisterDTO {

    @NotBlank(message = "Email es obligatorio")
    @Email(message = "Email inválido")
    private String email;

    /**
     * Phone in E.164 format (+5491112345678).
     * Server validates format via libphonenumber before accepting.
     */
    @NotBlank(message = "Teléfono es obligatorio")
    @Pattern(regexp = "^\\+[1-9]\\d{1,14}$", message = "Teléfono debe estar en formato E.164 (+país + número)")
    private String phone;

    @NotBlank(message = "Nombre completo es obligatorio")
    private String fullName;

    // Ley 25.326 Art 5.2 — explicit informed consent required at registration (OR-07)
    @NotNull(message = "Debés aceptar los Términos y Condiciones para registrarte")
    @Min(value = 1, message = "Versión de Términos inválida")
    private Integer acceptedTosVersion;

    @NotNull(message = "Debés aceptar la Política de Privacidad para registrarte")
    @Min(value = 1, message = "Versión de Política de Privacidad inválida")
    private Integer acceptedPrivacyVersion;
}
