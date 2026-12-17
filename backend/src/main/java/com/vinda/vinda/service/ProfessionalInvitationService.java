package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.notification.ProfessionalInvitationDTO;
import com.vinda.vinda.model.dto.owner.InviteProfessionalDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalInvitation;
import com.vinda.vinda.model.entity.UserAccount;

import java.util.List;

/**
 * Servicio para gestión de invitaciones de profesionales.
 * 
 * Responsabilidades (Single Responsibility Principle):
 * - Crear invitaciones (con validaciones)
 * - Aceptar invitaciones (crear profile + roles)
 * - Rechazar invitaciones
 * - Cancelar invitaciones (por owner)
 * - Listar invitaciones
 * - Conversión a DTO
 * 
 * Colabora con:
 * - NotificationService: crear notificación cuando se envía invitación
 * - ProfessionalProfileService: crear profile al aceptar
 * - UserRoleService: asignar rol PROFESSIONAL al aceptar
 */
public interface ProfessionalInvitationService {

    /**
     * Crea y envía una invitación para ser profesional en una empresa.
     * 
     * Validaciones:
     * - Usuario autenticado es OWNER de la empresa
     * - Email invitado existe en el sistema
     * - Usuario invitado no está ya en la empresa
     * - Usuario invitado no tiene invitación PENDING
     * - Rate limiting (max X invitaciones por hora)
     * 
     * Acciones:
     * - Crea ProfessionalInvitation
     * - Crea Notification para el usuario invitado
     * - Envía notificación vía WebSocket
     * 
     * @param company Empresa
     * @param inviter Owner que invita
     * @param dto Datos de la invitación (email, mensaje)
     * @return Invitación creada
     * @throws com.vinda.vinda.exception.InvitationException si no se cumplen validaciones
     */
    ProfessionalInvitationDTO inviteProfessional(Company company, UserAccount inviter, InviteProfessionalDTO dto);

    /**
     * Acepta una invitación.
     * 
     * Validaciones:
     * - Usuario autenticado coincide con inviteeEmail
     * - Invitación está en estado PENDING
     * - Invitación no ha expirado
     * - Empresa sigue activa
     * 
     * Acciones:
     * - Marca invitación como ACCEPTED
     * - Crea ProfessionalProfile si no existe
     * - Crea UserRoleAssignment con rol PROFESSIONAL
     * - Crea ProfessionalCompanyAssignment
     * - Crea ProfessionalSchedulePermission basado en preferencia del profesional
     * - Marca notificación como leída
     * 
     * @param invitationId ID de la invitación
     * @param userAccount Usuario que acepta
     * @param allowsScheduleManagement Si permite gestión completa de horarios (true) o requiere aprobación (false)
     * @return Invitación actualizada
     * @throws com.vinda.vinda.exception.InvitationException si no se cumplen validaciones
     */
    ProfessionalInvitationDTO acceptInvitation(Long invitationId, UserAccount userAccount, Boolean allowsScheduleManagement);

    /**
     * Rechaza una invitación.
     * 
     * Validaciones:
     * - Usuario autenticado coincide con inviteeEmail
     * - Invitación está en estado PENDING
     * 
     * Acciones:
     * - Marca invitación como REJECTED
     * - Marca notificación como leída
     * 
     * @param invitationId ID de la invitación
     * @param userAccount Usuario que rechaza
     * @return Invitación actualizada
     * @throws com.vinda.vinda.exception.InvitationException si no se cumplen validaciones
     */
    ProfessionalInvitationDTO rejectInvitation(Long invitationId, UserAccount userAccount);

    /**
     * Cancela una invitación (por el owner).
     * 
     * Validaciones:
     * - Usuario autenticado es el inviter
     * - Invitación está en estado PENDING
     * 
     * @param invitationId ID de la invitación
     * @param owner Owner que cancela
     * @throws com.vinda.vinda.exception.InvitationException si no se cumplen validaciones
     */
    void cancelInvitation(Long invitationId, UserAccount owner);

    /**
     * Lista invitaciones pendientes de un usuario por email.
     * 
     * @param email Email del usuario
     * @return Lista de invitaciones pendientes
     */
    List<ProfessionalInvitationDTO> getPendingInvitationsByEmail(String email);

    /**
     * Lista todas las invitaciones de una empresa.
     * 
     * @param company Empresa
     * @return Lista de invitaciones
     */
    List<ProfessionalInvitationDTO> getCompanyInvitations(Company company);

    /**
     * Lista invitaciones pendientes de una empresa.
     * 
     * @param company Empresa
     * @return Lista de invitaciones pendientes
     */
    List<ProfessionalInvitationDTO> getCompanyPendingInvitations(Company company);

    /**
     * Convierte una entidad ProfessionalInvitation a DTO.
     * 
     * @param invitation Entidad
     * @return DTO
     */
    ProfessionalInvitationDTO toDTO(ProfessionalInvitation invitation);

    /**
     * Busca una invitación por ID.
     * 
     * @param invitationId ID
     * @return Invitación
     * @throws com.vinda.vinda.exception.InvitationException si no existe
     */
    ProfessionalInvitation findById(Long invitationId);
}
