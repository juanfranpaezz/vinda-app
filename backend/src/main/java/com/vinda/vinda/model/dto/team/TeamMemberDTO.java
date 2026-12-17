package com.vinda.vinda.model.dto.team;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO de respuesta para un miembro del equipo en la pantalla "Mi equipo".
 *
 * Un mismo UserAccount puede tener múltiples roles dentro de la empresa
 * (ej: OWNER + PROFESSIONAL simultáneamente — Q-SUP-C=A CEO directive).
 * En ese caso aparece UNA sola entrada con todos los roles en roles[].
 *
 * Orden de entrega: OWNER primero, luego SUPERVISOR, luego PROFESSIONAL.
 * Dentro de cada grupo: orden alfabético por fullName.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TeamMemberDTO {

    /** ID del UserAccount — clave de deduplicación en frontend. */
    private Long userAccountId;

    /**
     * Nombre completo del miembro.
     * Fuente de verdad: ProfessionalProfile.fullName si existe (más completo),
     * fallback a UserAccount.fullName.
     */
    private String fullName;

    /** Email del UserAccount. */
    private String email;

    /**
     * URL de avatar. Viene de ProfessionalProfile.avatarUrl si existe;
     * fallback a UserAccount.profilePictureUrl; null si ninguno está configurado.
     */
    private String avatarUrl;

    /**
     * Lista de roles activos dentro de la empresa.
     * Valores posibles: "OWNER", "SUPERVISOR", "PROFESSIONAL".
     * Puede tener múltiples valores (Q-SUP-C=A: persona puede ser PROFESSIONAL+SUPERVISOR simultáneamente).
     */
    private List<String> roles;

    /**
     * true si este miembro es el usuario autenticado que hace la request.
     * El frontend usa esto para mostrar "Vos" o el badge de usuario actual.
     *
     * @JsonProperty forzado: Lombok genera getter isCurrentUser() para boolean is* fields.
     * Sin esta anotación, Jackson elimina el prefijo "is" y serializa como "currentUser"
     * (no "isCurrentUser"), rompiendo member.isCurrentUser en el frontend → undefined → false.
     * R-46: decisión no-obvia — naming convention Java boolean + Jackson + Lombok = triple interacción.
     */
    @JsonProperty("isCurrentUser")
    private boolean isCurrentUser;

    /**
     * ID del ProfessionalProfile si el miembro tiene rol PROFESSIONAL.
     * null si solo es OWNER o SUPERVISOR sin perfil profesional creado.
     */
    private Long professionalProfileId;

    /**
     * ID del ProfessionalCompanyAssignment activo para esta empresa.
     * null si el miembro no tiene PCA activa (ej: OWNER puro sin perfil profesional).
     * Usado por el frontend para deep-link a la agenda del profesional.
     */
    private Long professionalCompanyAssignmentId;

    /**
     * Cantidad de bloques de horario (schedule blocks) del profesional en esta empresa.
     * null si el miembro no tiene rol PROFESSIONAL o no tiene PCA activa.
     * Nota: "scheduleCount" = número de bloques de disponibilidad configurados,
     * no cantidad de turnos — distinto de upcomingAppointmentsCount.
     */
    private Integer scheduleCount;

    /**
     * Cantidad de turnos próximos (fecha >= hoy, status CONFIRMED o AVAILABLE)
     * del profesional en esta empresa.
     * null si el miembro no tiene rol PROFESSIONAL o no tiene PCA activa.
     */
    private Integer upcomingAppointmentsCount;
}
