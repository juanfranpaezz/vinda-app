package com.vinda.vinda.model.dto.notification;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.vinda.vinda.model.enums.InvitationStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * DTO para transferencia de datos de invitaciones profesionales.
 * 
 * Usado para:
 * - Listar invitaciones del usuario (GET /api/invitations/pending)
 * - Listar invitaciones enviadas por owner (GET /api/owner/companies/{id}/invitations)
 * - Respuesta al crear invitación
 * 
 * Contiene información necesaria para mostrar al usuario sin exponer detalles internos.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalInvitationDTO {

    /**
     * ID de la invitación.
     */
    private Long id;

    /**
     * Nombre del usuario que envió la invitación.
     */
    private String inviterName;

    /**
     * Email del usuario que envió la invitación.
     */
    private String inviterEmail;

    /**
     * Email del usuario invitado.
     */
    private String inviteeEmail;

    /**
     * ID de la empresa.
     */
    private Long companyId;

    /**
     * Nombre de la empresa.
     */
    private String companyName;

    /**
     * Estado de la invitación.
     */
    private InvitationStatus status;

    /**
     * Mensaje personalizado (opcional).
     */
    private String message;

    /**
     * Fecha y hora de creación.
     */
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime createdAt;

    /**
     * Fecha y hora de expiración.
     */
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime expiresAt;

    /**
     * Fecha y hora de respuesta (null si aún está PENDING).
     */
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime respondedAt;

    /**
     * Días restantes hasta expiración (calculado).
     * Negativo si ya expiró.
     */
    private Long daysUntilExpiration;

    /**
     * Indica si ha expirado (calculado).
     */
    private Boolean expired;

    /**
     * Indica si puede ser aceptada (PENDING y no expirada).
     */
    private Boolean canBeAccepted;

    /**
     * Rol para el que fue invitado (legacy single-role): "PROFESSIONAL" o "SUPERVISOR".
     * Default "PROFESSIONAL" para retrocompatibilidad con invitaciones previas al commit b86abbf4
     * que no tenían este campo en la entidad.
     * Cierra gap R-phase final del commit b86abbf4 (F2-FE-3 detectó que el DTO no exponía el campo).
     *
     * Para invitaciones multi-rol, este campo contendrá el primer rol de la lista.
     * Usar targetRoles para el conjunto completo.
     */
    private String targetRole;

    /**
     * Roles para los que fue invitado (multi-role).
     * Null para invitaciones legacy (solo tienen targetRole).
     * Para invitaciones nuevas, siempre tiene al menos 1 elemento.
     */
    private List<String> targetRoles;
}
