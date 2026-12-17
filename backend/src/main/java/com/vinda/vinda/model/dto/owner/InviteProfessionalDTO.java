package com.vinda.vinda.model.dto.owner;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO para solicitud de invitar profesional a empresa.
 * 
 * Usado en: POST /api/owner/companies/{companyId}/invite-professional
 * 
 * Validaciones:
 * - Email debe ser válido
 * - Email no puede estar vacío
 * - Mensaje es opcional
 * 
 * Validaciones adicionales en el servicio:
 * - Email debe existir en el sistema
 * - Usuario no debe estar ya en la empresa
 * - Usuario no debe tener invitación PENDING para esta empresa
 * - Usuario autenticado debe ser OWNER de la empresa
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class InviteProfessionalDTO {

    /**
     * Email del usuario a invitar.
     * Debe existir en la tabla user_accounts.
     */
    @NotBlank(message = "El email es obligatorio")
    @Email(message = "El email debe ser válido")
    private String email;

    /**
     * Mensaje personalizado (opcional).
     * Máximo 500 caracteres.
     */
    private String message;

    /**
     * Rol objetivo de la invitación (legacy single-role, pre-multi-role).
     *
     * DEPRECATED — usar targetRoles. Mantenido para retrocompatibilidad con clientes que
     * ya llaman este endpoint sin enviar targetRoles. Si targetRoles está presente y no
     * vacío, targetRole se ignora en el servicio.
     *
     * Q2=B (selector de rol en modal de invitación). Default "PROFESSIONAL" para
     * retrocompatibilidad: clientes que ya llaman este endpoint sin enviar el campo
     * siguen obteniendo el comportamiento anterior.
     */
    @Pattern(regexp = "^(PROFESSIONAL|SUPERVISOR)$", message = "targetRole debe ser PROFESSIONAL o SUPERVISOR")
    private String targetRole = "PROFESSIONAL";

    /**
     * Roles objetivo de la invitación (multi-role: Profesional + Supervisor simultáneamente).
     *
     * Reemplaza a targetRole cuando está presente y no vacío.
     * Cada valor debe ser "PROFESSIONAL" o "SUPERVISOR" (validado en servicio).
     * OWNER no es un valor válido — no se puede invitar a alguien como dueño de empresa ajena.
     *
     * Ejemplo: ["PROFESSIONAL", "SUPERVISOR"] para invitar a alguien con ambos roles.
     */
    private List<String> targetRoles;

    /**
     * ✅ V17: IDs de los servicios que el owner quiere asignar al profesional.
     * Si está vacío y professionalWillSelectServices es false, no se asignan servicios.
     */
    private java.util.List<Long> serviceIds;

    /**
     * ✅ V17: Si true, indica que el profesional deberá seleccionar sus propios servicios al aceptar la invitación.
     * Si false y serviceIds está vacío, no se asignan servicios.
     */
    private Boolean professionalWillSelectServices;
}
