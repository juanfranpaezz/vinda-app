package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalInvitation;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.InvitationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Repositorio para la entidad ProfessionalInvitation.
 * 
 * Incluye queries optimizadas para:
 * - Validar invitaciones duplicadas
 * - Listar invitaciones por usuario y empresa
 * - Buscar invitaciones expiradas
 * - Verificar permisos de owner
 * 
 * Usa índices definidos en la entidad para optimizar performance.
 */
@Repository
public interface ProfessionalInvitationRepository extends JpaRepository<ProfessionalInvitation, Long> {

    /**
     * Buscar invitaciones pendientes por email del invitado.
     * Usa índice idx_invitation_invitee_pending.
     */
    List<ProfessionalInvitation> findByInviteeEmailAndStatus(String inviteeEmail, InvitationStatus status);

    /**
     * Verificar si existe una invitación pendiente para un email en una empresa específica.
     * Usa constraint unique uk_email_company_status.
     */
    boolean existsByInviteeEmailAndCompanyAndStatus(String inviteeEmail, Company company, InvitationStatus status);

    /**
     * Listar todas las invitaciones de una empresa (para el owner).
     * Usa índice idx_invitation_company.
     */
    List<ProfessionalInvitation> findByCompanyOrderByCreatedAtDesc(Company company);

    /**
     * Listar invitaciones de una empresa por estado.
     */
    List<ProfessionalInvitation> findByCompanyAndStatusOrderByCreatedAtDesc(Company company, InvitationStatus status);

    /**
     * Listar invitaciones enviadas por un usuario (owner).
     * Usa índice idx_invitation_inviter.
     */
    List<ProfessionalInvitation> findByInviterOrderByCreatedAtDesc(UserAccount inviter);

    /**
     * Buscar invitación pendiente específica por email y empresa.
     * Para validar antes de crear nueva invitación.
     */
    Optional<ProfessionalInvitation> findByInviteeEmailAndCompanyAndStatus(
            String inviteeEmail, 
            Company company, 
            InvitationStatus status
    );

    /**
     * Buscar invitaciones expiradas que aún están en estado PENDING.
     * Para job programado que marca como expiradas.
     * Usa índice idx_invitation_expires_at.
     */
    @Query("SELECT i FROM ProfessionalInvitation i WHERE i.status = 'PENDING' AND i.expiresAt < :now")
    List<ProfessionalInvitation> findExpiredPendingInvitations(@Param("now") LocalDateTime now);

    /**
     * Verificar si el inviter es owner de la empresa de la invitación.
     * Query de validación de permisos.
     */
    @Query("SELECT COUNT(i) > 0 FROM ProfessionalInvitation i WHERE i.id = :invitationId AND i.inviter = :inviter")
    boolean isInviterOwner(@Param("invitationId") Long invitationId, @Param("inviter") UserAccount inviter);

    /**
     * Verificar si una invitación pertenece a un email específico (para validar que el usuario puede aceptarla).
     */
    @Query("SELECT COUNT(i) > 0 FROM ProfessionalInvitation i WHERE i.id = :invitationId AND i.inviteeEmail = :email")
    boolean belongsToEmail(@Param("invitationId") Long invitationId, @Param("email") String email);

    /**
     * Contar invitaciones pendientes de un usuario por email.
     */
    @Query("SELECT COUNT(i) FROM ProfessionalInvitation i WHERE i.inviteeEmail = :email AND i.status = 'PENDING'")
    long countPendingInvitationsByEmail(@Param("email") String email);

    /**
     * Contar invitaciones enviadas por un owner en las últimas N horas.
     * Para rate limiting.
     */
    @Query("SELECT COUNT(i) FROM ProfessionalInvitation i WHERE i.inviter = :inviter AND i.createdAt > :since")
    long countRecentInvitationsByInviter(@Param("inviter") UserAccount inviter, @Param("since") LocalDateTime since);

    /**
     * Eliminar invitaciones antiguas ya procesadas (limpieza periódica).
     */
    @Query("SELECT i FROM ProfessionalInvitation i WHERE i.status != 'PENDING' AND i.createdAt < :cutoffDate")
    List<ProfessionalInvitation> findOldProcessedInvitations(@Param("cutoffDate") LocalDateTime cutoffDate);

    /**
     * Lookup por token único (Caso B "register-with-invitation").
     *
     * Hot path: cada vez que un invitado abre el link del email VINDA fetchea este endpoint.
     * Devuelve Optional para que el endpoint genere 410 Gone sin distinguir entre
     * "no existe" / "usado" / "expirado" (frente 5: enumeration mitigation).
     *
     * Index único en la columna unique_token (definido en @Column unique=true) garantiza
     * O(log n) lookup incluso con millones de filas.
     */
    Optional<ProfessionalInvitation> findByUniqueToken(String uniqueToken);
}
