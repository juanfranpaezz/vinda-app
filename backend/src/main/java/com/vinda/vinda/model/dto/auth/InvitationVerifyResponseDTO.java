package com.vinda.vinda.model.dto.auth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Response for GET /api/auth/invitation-verify?token=X (2026-05-16, Caso B token-link flow).
 *
 * Solo se devuelve cuando el token validó correctamente (200 OK). Si el token no existe,
 * expiró, fue usado, fue revocado, o la invitación no está PENDING — el controller devuelve
 * 410 Gone con un body GENÉRICO sin distinguir el motivo concreto.
 *
 * Frente seguridad 5 (email enumeration / token enumeration): NO se exponen razones
 * específicas del rechazo. Un atacante que prueba UUIDs aleatorios NO puede distinguir
 * "no existe" vs "usado" vs "expirado" — todos devuelven el mismo shape de error.
 *
 * Campos devueltos en éxito:
 * - inviteeEmail: email al que se mandó la invitación (frontend lo pre-llena y bloquea
 *   en el form de register). El frontend NO debe permitir que el user lo modifique.
 * - companyName: nombre de la empresa (banner verde "Te invitaron a {companyName}").
 * - role: label legible (ej. "profesional", "supervisor", "profesional y supervisor").
 *
 * NO se devuelve inviterEmail acá (frente 5: minimizar info expuesta al endpoint público).
 * El owner de la empresa NO debe ser deducible solo con el token.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InvitationVerifyResponseDTO {

    /**
     * Email al que se envió la invitación. El frontend lo pre-llena + lock en el form
     * de register. CRÍTICO: el backend valida que el `email` del POST register coincida
     * con este valor (frente 4: previene que un atacante con el token registre otro email).
     */
    private String inviteeEmail;

    /** Nombre de la empresa — usado para el banner verde "Te invitaron a {companyName}". */
    private String companyName;

    /** Label legible del rol (ej. "profesional", "supervisor", "profesional y supervisor"). */
    private String role;

    /**
     * Días restantes hasta expiración. Informativo para el frontend, no es load-bearing
     * (el backend re-valida expiresAt en el endpoint de register).
     */
    private Long daysUntilExpiration;
}
