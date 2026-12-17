package com.vinda.vinda.model.dto.user;

import com.vinda.vinda.model.enums.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * DTO unificado para registro de usuarios.
 *
 * Refactor 2026-04-27 (REFACTOR_ROLES_PLAN_2026-04-27 + PENTEST-G11): el campo {@code role}
 * pasó de obligatorio a OPCIONAL y solo acepta {@link UserRole#PROFESSIONAL} o null.
 * Cualquier otro valor (OWNER/SUPERVISOR) es rechazado server-side por
 * {@code AuthController.register()} con HTTP 400 (CWE-639). El registro siempre crea una
 * cuenta {@code AccountRole.USER}; el flag PROFESSIONAL solo dirige qué perfil crear
 * (ProfessionalProfile en vez de ClientProfile). Los roles intra-empresa (OWNER,
 * SUPERVISOR, PROFESSIONAL) se asignan via UserRoleAssignment después.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RegisterDTO {

    @NotBlank(message = "El nombre completo es obligatorio")
    @Size(min = 2, max = 100, message = "El nombre debe tener entre 2 y 100 caracteres")
    private String fullName;

    @NotBlank(message = "El email es obligatorio")
    @Email(message = "El email debe tener un formato válido")
    private String email;

    @NotBlank(message = "La contraseña es obligatoria")
    @Size(min = 8, message = "La contraseña debe tener al menos 8 caracteres")
    private String password;

    @NotBlank(message = "El teléfono es obligatorio para poder contactarte")
    // Argentine phone: accepts +54 9 11 1234-5678, +54 11 1234-5678, 011 1234-5678, 15 1234-5678, etc.
    @Pattern(
        regexp = "^(\\+54[\\s-]?)?(9[\\s-]?)?(\\(?0?[1-9]{1,4}\\)?)[\\s-]?(15[\\s-]?)?[0-9]{3,4}[\\s-]?[0-9]{4}$",
        message = "Ingresá un teléfono argentino válido (ej: +54 11 1234-5678 o 011 15 1234-5678)"
    )
    private String phone;

    /**
     * Tipo de perfil a crear (opcional). Refactor 2026-04-27: solo se acepta
     * {@link UserRole#PROFESSIONAL} o null. PROFESSIONAL crea un ProfessionalProfile;
     * null o cualquier otro valor permitido (rechazado por allowlist) crea un
     * ClientProfile. Cualquier OWNER/SUPERVISOR enviado por el cliente es rechazado.
     */
    private UserRole role;

    // Campos específicos para profesionales
    private String bio;
    private Integer defaultSlotMinutes;
    private String timezone;

    // Campos específicos para pacientes
    private LocalDate birthDate;
}
