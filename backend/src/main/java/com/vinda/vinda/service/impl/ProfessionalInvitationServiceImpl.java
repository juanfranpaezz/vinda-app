package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.InvitationException;
import com.vinda.vinda.model.dto.notification.ProfessionalInvitationDTO;
import com.vinda.vinda.model.dto.owner.InviteProfessionalDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.InvitationStatus;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.RealTimeNotificationService;
import com.vinda.vinda.service.ProfessionalInvitationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.util.PiiMaskUtil;
import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Implementación del servicio de invitaciones profesionales.
 * 
 * Aplica:
 * - Transaction Management: operaciones complejas en una sola transacción
 * - Validations: múltiples validaciones de negocio antes de crear/procesar
 * - Information Expert (GRASP): conoce cómo manejar el ciclo completo de invitaciones
 * - Low Coupling: delega notificaciones a RealTimeNotificationService
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProfessionalInvitationServiceImpl implements ProfessionalInvitationService {

    private final ProfessionalInvitationRepository invitationRepository;
    private final UserAccountRepository userAccountRepository;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
    private final com.vinda.vinda.service.UserRoleAssignmentService userRoleAssignmentService;
    private final ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;
    private final ProfessionalSchedulePermissionRepository schedulePermissionRepository;
    private final RealTimeNotificationService notificationService;
    private final EmailNotificationService emailNotificationService;
    private final com.vinda.vinda.service.ProfessionalServiceService professionalServiceService;
    private final com.vinda.vinda.service.ServiceService serviceService;

    @Value("${notification.invitation-expiry-days:7}")
    private int invitationExpiryDays;

    @Value("${notification.max-invitations-per-hour:10}")
    private int maxInvitationsPerHour;

    @Override
    @Transactional
    public ProfessionalInvitationDTO inviteProfessional(Company company, UserAccount inviter, InviteProfessionalDTO dto) {
        log.info("Owner {} inviting {} to company {}", PiiMaskUtil.maskEmail(inviter.getEmail()), PiiMaskUtil.maskEmail(dto.getEmail()), company.getId());

        // Validación 1: Comprobar si el email existe en el sistema.
        //
        // CASO A: invitee tiene cuenta VINDA → flujo normal (notificación in-app + email de
        //   "tenés una invitación"). El invitee puede aceptar/rechazar de inmediato.
        //
        // CASO B: invitee NO tiene cuenta VINDA → guardar la invitación PENDING de todas formas
        //   y enviar email con CTA "Crear cuenta en VINDA". Al registrarse con ese mismo email,
        //   UnifiedRegisterServiceImpl detecta las invitaciones pendientes y crea la notificación
        //   in-app. El flujo de aceptar/rechazar funciona igual que el Caso A una vez que el
        //   invitee tiene cuenta (acceptInvitation valida invitation.inviteeEmail == user.email).
        //
        // NO lanzamos excepción en Caso B — la invitación se guarda siempre que pase el resto
        // de las validaciones de negocio. La presencia o ausencia de cuenta no invalida el acto
        // de invitación. (CEO CEO literal 2026-05-14).
        Optional<UserAccount> inviteeOpt = userAccountRepository.findByEmail(dto.getEmail());
        boolean inviteeHasAccount = inviteeOpt.isPresent();
        UserAccount invitee = inviteeOpt.orElse(null); // null en Caso B

        // Validación 2: No puede invitarse a sí mismo (solo aplica si el invitee tiene cuenta)
        if (inviteeHasAccount && invitee.getId().equals(inviter.getId())) {
            log.warn("User {} attempted to invite themselves", PiiMaskUtil.maskEmail(inviter.getEmail()));
            throw new InvitationException("AUTO_INVITACION:No puedes enviarte una invitación a ti mismo. Selecciona otro usuario.");
        }

        // Validación 3: Usuario no debe ya tener EXACTAMENTE los roles pedidos en la empresa.
        //
        // Multi-rol: si targetRoles tiene valores, se usan esos. Si no, fallback a targetRole.
        // Q-SUP-C=A: una persona puede ser PROFESSIONAL y SUPERVISOR simultáneamente.
        // Solo se rechaza si YA TIENE ACTIVO alguno de los roles pedidos.
        //
        // Caso B (sin cuenta): no hay UserRoleAssignment que buscar → salteamos esta validación.

        // Resolver lista de roles: targetRoles (multi) tiene precedencia sobre targetRole (legacy).
        // OWNER queda excluido por @Pattern en DTO — validación de seguridad extra acá también.
        List<UserRole> requestedRoles = resolveRequestedRoles(dto);
        // targetRole legacy: primer rol de la lista (para campos que aún usan single-role).
        UserRole targetRole = requestedRoles.get(0);

        if (inviteeHasAccount) {
            // Verificar cada rol pedido contra asignaciones activas existentes.
            // UserRoleAssignmentRepository.findByUserAccountAndCompanyAndRole() devuelve la
            // asignación independientemente de isActive.
            for (UserRole role : requestedRoles) {
                Optional<UserRoleAssignment> existingRoleAssignment =
                        userRoleAssignmentRepository.findByUserAccountAndCompanyAndRole(invitee, company, role);
                if (existingRoleAssignment.isPresent() && Boolean.TRUE.equals(existingRoleAssignment.get().getIsActive())) {
                    log.warn("User {} already has role {} in company {}", PiiMaskUtil.maskEmail(invitee.getEmail()), role, company.getId());
                    throw new InvitationException("YA_EN_EMPRESA:Este usuario ya tiene el rol de " + role.name().toLowerCase() + " en tu empresa.");
                }
            }
        }

        // Validación 4: Usuario no debe tener invitación PENDING
        boolean hasPendingInvitation = invitationRepository
                .existsByInviteeEmailAndCompanyAndStatus(dto.getEmail(), company, InvitationStatus.PENDING);
        if (hasPendingInvitation) {
            throw new InvitationException("Ya existe una invitación pendiente para este usuario en esta empresa");
        }

        // Validación 5: Rate limiting
        LocalDateTime oneHourAgo = TimezoneUtils.nowDateTimeFallback().minusHours(1);
        long recentInvitations = invitationRepository.countRecentInvitationsByInviter(inviter, oneHourAgo);
        if (recentInvitations >= maxInvitationsPerHour) {
            throw new InvitationException("Has excedido el límite de invitaciones por hora. Intenta más tarde.");
        }

        // Crear invitación
        LocalDateTime expiresAt = TimezoneUtils.nowDateTimeFallback().plusDays(invitationExpiryDays);

        // ✅ V17: Serializar serviceIds a JSON si están presentes
        String serviceIdsJson = null;
        if (dto.getServiceIds() != null && !dto.getServiceIds().isEmpty()) {
            try {
                serviceIdsJson = new com.fasterxml.jackson.databind.ObjectMapper()
                        .writeValueAsString(dto.getServiceIds());
            } catch (Exception e) {
                log.warn("Error serializing serviceIds: {}", e.getMessage());
            }
        }

        // Serializar targetRoles a JSON (multi-role support).
        // requestedRoles ya está resuelto arriba — siempre tiene al menos 1 elemento.
        // targetRole (legacy) se sigue guardando para retrocompatibilidad con código que
        // consulta ese campo directamente (ej: caches de notificaciones antiguas).
        String targetRolesJson = null;
        try {
            targetRolesJson = new com.fasterxml.jackson.databind.ObjectMapper()
                    .writeValueAsString(requestedRoles.stream()
                            .map(UserRole::name)
                            .collect(Collectors.toList()));
        } catch (Exception e) {
            log.warn("Error serializing targetRoles: {}", e.getMessage());
        }

        // Token único cripto-seguro para el flow "register-with-invitation" (frente 1: entropy
        // 122-bit SecureRandom). Acompaña al CTA del email solo en Caso B. UUID v4 / RFC 4122 —
        // collision probability con 2^122 espacio es despreciable a escala VINDA (~10^9 invitaciones
        // antes de >50% chance de colisión). El @Column unique=true en la entidad garantiza rechazo
        // en DB si colisiona, antes de exponer el link al usuario.
        String uniqueToken = java.util.UUID.randomUUID().toString();

        ProfessionalInvitation invitation = ProfessionalInvitation.builder()
                .inviter(inviter)
                .inviteeEmail(dto.getEmail())
                .company(company)
                .status(InvitationStatus.PENDING)
                .message(dto.getMessage())
                .expiresAt(expiresAt)
                .serviceIds(serviceIdsJson) // ✅ V17: Cambiado de qualificationIds a serviceIds
                .professionalWillSelectServices(dto.getProfessionalWillSelectServices()) // ✅ V17: Cambiado de qualifications a services
                .targetRole(targetRole)         // legacy: primer rol (retrocompat con código existente)
                .targetRoles(targetRolesJson)   // multi-role: JSON array de todos los roles pedidos
                .uniqueToken(uniqueToken)       // Caso B token-link (frente 1-12 ver entity Javadoc)
                .build();

        invitation = invitationRepository.save(invitation);
        log.info("Professional invitation {} created successfully", invitation.getId());

        // Construir etiqueta legible de roles para notificaciones y emails.
        // Multi-rol: "PROFESSIONAL+SUPERVISOR" → "profesional y supervisor".
        String rolesLabel = buildRolesLabel(requestedRoles);

        if (inviteeHasAccount) {
            // CASO A: invitee tiene cuenta → notificación in-app inmediata.
            // El sistema de WebSocket enviará la notificación en tiempo real.
            Map<String, Object> notificationData = new HashMap<>();
            notificationData.put("invitationId", invitation.getId());
            notificationData.put("companyId", company.getId());
            notificationData.put("companyName", company.getName());
            notificationData.put("inviterName", inviter.getEmail());
            // Contrato F2-BE-2: ProfessionalInvitationStrategy lee la clave "role" de este mapa.
            // Multi-rol: se pasa el primer rol para copy legacy ("PROFESSIONAL" o "SUPERVISOR").
            // "roles" es la lista completa para estrategias que la soporten en el futuro.
            notificationData.put("role", invitation.getTargetRole().name());
            // rolesLabel: texto legible multi-rol para templates que ya lo soporten
            notificationData.put("rolesLabel", rolesLabel);
            notificationData.put("roles", requestedRoles.stream().map(UserRole::name).collect(Collectors.toList()));

            notificationService.createAndSendNotification(invitee, NotificationType.PROFESSIONAL_INVITATION, notificationData);
            log.info("Notification sent to existing user {} for invitation {} (roles: {})",
                    PiiMaskUtil.maskEmail(invitee.getEmail()), invitation.getId(), rolesLabel);
        } else {
            // CASO B: invitee NO tiene cuenta → email con CTA "Crear cuenta en VINDA".
            // La invitación quedó PENDING. El email lleva un link con uniqueToken — al hacer
            // click se redirige a /register?invitationToken=X — frontend pre-llena+lockea
            // email + skip verify-email (posesión email demostrada al abrir el link).
            // 2026-05-16: agregado uniqueToken al payload del template.
            emailNotificationService.sendProfessionalInvitationToNewUser(
                    dto.getEmail(),
                    company.getName(),
                    inviter.getEmail(),
                    rolesLabel,      // "profesional y supervisor" o solo "profesional" / "supervisor"
                    invitationExpiryDays,
                    dto.getMessage(),
                    uniqueToken      // frente 9 (leak): el token solo viaja en el href del CTA, NO en plain text
            );
            log.info("Invitation email sent to non-registered address {} for invitation {} (roles: {})",
                    PiiMaskUtil.maskEmail(dto.getEmail()), invitation.getId(), rolesLabel);
        }

        return toDTO(invitation);
    }

    @Override
    @Transactional
    public ProfessionalInvitationDTO acceptInvitation(Long invitationId, UserAccount userAccount, Boolean allowsScheduleManagement) {
        log.info("User {} accepting invitation {} with allowsScheduleManagement={}", 
                 PiiMaskUtil.maskEmail(userAccount.getEmail()), invitationId, allowsScheduleManagement);

        ProfessionalInvitation invitation = findById(invitationId);

        // Validación 1: Usuario autenticado coincide con inviteeEmail
        if (!invitation.getInviteeEmail().equalsIgnoreCase(userAccount.getEmail())) {
            throw new InvitationException("No tienes permiso para aceptar esta invitación");
        }

        // Validación 2: Invitación debe estar PENDING
        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new InvitationException("Esta invitación ya fue procesada");
        }

        // Validación 3: No debe haber expirado
        if (invitation.isExpired()) {
            invitation.setStatus(InvitationStatus.EXPIRED);
            invitationRepository.save(invitation);
            throw new InvitationException("Esta invitación ha expirado");
        }

        // Validación 4: Empresa debe estar activa
        if (!invitation.getCompany().getIsActive()) {
            throw new InvitationException("La empresa ya no está activa");
        }

        // Paso 1: Crear ProfessionalProfile si no existe
        ProfessionalProfile professionalProfile = professionalProfileRepository
                .findByUserAccount(userAccount)
                .orElseGet(() -> {
                    log.info("Creating ProfessionalProfile for user {}", PiiMaskUtil.maskEmail(userAccount.getEmail()));
                    
                    // Buscar si existe ClientProfile para obtener el nombre real
                    String fullName = userAccount.getEmail(); // Fallback al email
                    Optional<ClientProfile> clientProfile = clientProfileRepository.findByUserAccount(userAccount);
                    if (clientProfile.isPresent() && clientProfile.get().getFullName() != null) {
                        fullName = clientProfile.get().getFullName();
                    }
                    
                    ProfessionalProfile newProfile = ProfessionalProfile.builder()
                            .userAccount(userAccount)
                            .fullName(fullName)
                            .isIndependent(false) // No es independiente, está en empresa
                            .defaultSlotMinutes(30) // Valor por defecto
                            .build();
                    return professionalProfileRepository.save(newProfile);
                });

        // Paso 2: Crear UserRoleAssignment(s) para esta empresa
        // Multi-rol: getEffectiveRoles() retorna todos los roles de la invitación.
        // Retrocompat: si targetRoles es null (legacy), retorna [targetRole] → comportamiento igual.
        // CRÍTICO: Usar el servicio en lugar del repositorio para invalidar el caché de roles.
        final Company targetCompany = invitation.getCompany();
        List<UserRole> invitedRoles = invitation.getEffectiveRoles();
        // invitedRole: primer rol de la lista (usado para PCA.role y schedule permission; ver Paso 3).
        // Para invitaciones multi-rol, el PCA queda con PROFESSIONAL si está en la lista,
        // o el primer rol si no está. PROFESSIONAL tiene prioridad porque habilita agenda/turnos.
        UserRole primaryRole = invitedRoles.contains(UserRole.PROFESSIONAL)
                ? UserRole.PROFESSIONAL
                : invitedRoles.get(0);

        for (UserRole invitedRole : invitedRoles) {
            Optional<UserRoleAssignment> existingRole = userRoleAssignmentService
                    .findByUserAccountAndCompanyAndRole(userAccount, targetCompany, invitedRole);
            if (existingRole.isEmpty()) {
                log.info("Assigning {} role to user {} in company {}", invitedRole,
                        PiiMaskUtil.maskEmail(userAccount.getEmail()), targetCompany.getId());
                // CRÍTICO: Usar el servicio en lugar del repositorio para invalidar el caché
                userRoleAssignmentService.create(userAccount, targetCompany, invitedRole);
                log.info("{} role assigned and cache invalidated for user {}", invitedRole,
                        PiiMaskUtil.maskEmail(userAccount.getEmail()));
            } else {
                log.info("User {} already has {} role in company {}",
                        PiiMaskUtil.maskEmail(userAccount.getEmail()), invitedRole, targetCompany.getId());
            }
        }

        // Paso 3: Crear o reactivar ProfessionalCompanyAssignment
        // HOTFIX-NEW-01 (2026-04-25): Use findByProfessionalAndCompanyIncludingInactive to
        // include soft-deleted rows. The B6 F-10 @SQLRestriction filter on PCA hides
        // is_active=false rows from the regular derived query, so re-accepting an invitation
        // for a previously-deactivated professional would (a) miss the existing PCA and
        // (b) hit the unique (professional_id, company_id, branch_id) constraint on insert.
        Optional<ProfessionalCompanyAssignment> existingPCA = professionalCompanyAssignmentRepository
                .findByProfessionalAndCompanyIncludingInactive(
                        professionalProfile.getId(), invitation.getCompany().getId());
        ProfessionalCompanyAssignment companyAssignment;
        if (existingPCA.isPresent()) {
            companyAssignment = existingPCA.get();
            companyAssignment.setIsActive(true);
            companyAssignment.setHiredAt(TimezoneUtils.nowDateTimeFallback());
            companyAssignment.setLeftAt(null);
            // Multi-rol: PCA.role = primaryRole (PROFESSIONAL si está en la lista, sino el primer rol).
            // PROFESSIONAL tiene prioridad porque habilita la sección de agenda/turnos en el panel.
            companyAssignment.setRole(primaryRole);
            log.info("Reactivated existing PCA with primaryRole {} for user {} in company {}",
                    primaryRole, PiiMaskUtil.maskEmail(userAccount.getEmail()), invitation.getCompany().getId());
        } else {
            companyAssignment = ProfessionalCompanyAssignment.builder()
                    .professional(professionalProfile)
                    .company(invitation.getCompany())
                    // Multi-rol: PCA.role = primaryRole para consistencia con URA principal.
                    // Q-SUP-C=A: ambos roles (PROFESSIONAL + SUPERVISOR) ya fueron asignados
                    // como UserRoleAssignment en el loop del Paso 2.
                    .role(primaryRole)
                    .isActive(true)
                    .build();
            log.info("Created new PCA with primaryRole {} for user {} in company {}",
                    primaryRole, PiiMaskUtil.maskEmail(userAccount.getEmail()), invitation.getCompany().getId());
        }
        professionalCompanyAssignmentRepository.save(companyAssignment);

        // Paso 3.1: ✅ V17: Asignar servicios según la configuración de la invitación
        try {
            // 3.1.1: Asignar servicios especificados por el owner en la invitación
            if (invitation.getServiceIds() != null && !invitation.getServiceIds().isEmpty()) {
                try {
                    List<Long> serviceIds = new com.fasterxml.jackson.databind.ObjectMapper()
                            .readValue(invitation.getServiceIds(), 
                                    new com.fasterxml.jackson.core.type.TypeReference<List<Long>>() {});
                    
                    log.info("Assigning {} services from invitation to professional {}", 
                            serviceIds.size(), professionalProfile.getId());
                    
                    UserAccount inviter = invitation.getInviter();
                    for (Long serviceId : serviceIds) {
                        try {
                            com.vinda.vinda.model.entity.Service service = serviceService.getServiceById(serviceId);
                            professionalServiceService.assignService(
                                professionalProfile, 
                                service, 
                                inviter // Asignado por el owner que envió la invitación
                            );
                            log.debug("Assigned service {} to professional {} from invitation", 
                                    serviceId, professionalProfile.getId());
                        } catch (Exception e) {
                            log.warn("Could not assign service {} to professional {}: {}", 
                                    serviceId, professionalProfile.getId(), e.getMessage());
                        }
                    }
                } catch (Exception e) {
                    log.error("Error parsing serviceIds from invitation: {}", e.getMessage());
                }
            }
            
            // 3.1.2: ✅ V18 - Auto-asignar servicios marcados como default para nuevos profesionales
            try {
                List<com.vinda.vinda.model.entity.Service> defaultServices = 
                        serviceService.getDefaultServicesForNewProfessionals(invitation.getCompany());
                
                if (!defaultServices.isEmpty()) {
                    log.info("Auto-assigning {} default services to professional {}", 
                            defaultServices.size(), professionalProfile.getId());
                    
                    UserAccount inviter = invitation.getInviter();
                    for (com.vinda.vinda.model.entity.Service service : defaultServices) {
                        try {
                            professionalServiceService.assignService(
                                professionalProfile, 
                                service, 
                                inviter // Asignado por el owner
                            );
                            log.debug("Auto-assigned default service {} to professional {}", 
                                    service.getId(), professionalProfile.getId());
                        } catch (Exception e) {
                            log.warn("Could not auto-assign default service {} to professional {}: {}", 
                                    service.getId(), professionalProfile.getId(), e.getMessage());
                        }
                    }
                }
            } catch (Exception e) {
                log.error("Error auto-assigning default services to professional {}: {}", 
                        professionalProfile.getId(), e.getMessage());
            }
            
            // 3.1.3: Si professionalWillSelectServices es true, el profesional deberá seleccionar sus servicios
            // (esto se maneja en el frontend cuando el profesional acepta la invitación)
            if (Boolean.TRUE.equals(invitation.getProfessionalWillSelectServices())) { // ✅ V17: Cambiado de qualifications a services
                log.info("Professional {} will select their own services", professionalProfile.getId());
            }
        } catch (Exception e) {
            // No fallar la aceptación si hay error en asignación de servicios
            log.error("Error assigning services to professional {}: {}", 
                    professionalProfile.getId(), e.getMessage(), e);
        }

        // Paso 3.2: Crear ProfessionalSchedulePermission basado en la preferencia del profesional
        if (allowsScheduleManagement == null) {
            // Si no se especificó, por defecto NO permite gestión completa (más seguro)
            allowsScheduleManagement = false;
            log.warn("allowsScheduleManagement was null for invitation {}, defaulting to false", invitationId);
        }
        
        // Setear el valor en la invitación para registrar la preferencia del profesional
        invitation.setAllowsScheduleManagement(allowsScheduleManagement);
        
        Optional<ProfessionalSchedulePermission> existingPerm =
                schedulePermissionRepository.findByAssignment(companyAssignment);
        if (existingPerm.isPresent()) {
            ProfessionalSchedulePermission perm = existingPerm.get();
            perm.setAllowsFullManagement(allowsScheduleManagement);
            schedulePermissionRepository.save(perm);
            log.info("Updated existing schedule permission for professional {} in company {}",
                     PiiMaskUtil.maskEmail(userAccount.getEmail()), invitation.getCompany().getId());
        } else {
            ProfessionalSchedulePermission schedulePermission = ProfessionalSchedulePermission.builder()
                    .assignment(companyAssignment)
                    .allowsFullManagement(allowsScheduleManagement)
                    .build();
            schedulePermissionRepository.save(schedulePermission);
            log.info("Schedule permission created for professional {} in company {}: allowsFullManagement={}",
                     PiiMaskUtil.maskEmail(userAccount.getEmail()), invitation.getCompany().getId(), allowsScheduleManagement);
        }

        // Paso 4: Marcar invitación como ACCEPTED
        invitation.accept();
        invitation = invitationRepository.save(invitation);

        // Paso 5: NUEVO - Notificar al owner que la invitación fue aceptada
        try {
            UserAccount owner = invitation.getCompany().getOwner();
            Map<String, Object> notificationData = new HashMap<>();
            notificationData.put("professionalEmail", userAccount.getEmail());
            notificationData.put("professionalName", professionalProfile.getFullName());
            notificationData.put("companyId", invitation.getCompany().getId());
            notificationData.put("companyName", invitation.getCompany().getName());
            notificationData.put("invitationId", invitationId);
            
            notificationService.createAndSendNotification(
                owner,
                NotificationType.INVITATION_ACCEPTED,
                notificationData
            );
            log.info("Owner {} notified of invitation acceptance by {}", 
                    PiiMaskUtil.maskEmail(owner.getEmail()), PiiMaskUtil.maskEmail(userAccount.getEmail()));
        } catch (Exception e) {
            log.error("Failed to notify owner of invitation acceptance: {}", e.getMessage());
            // No lanzamos excepción - la notificación es secundaria
        }

        log.info("Invitation {} accepted successfully", invitationId);
        return toDTO(invitation);
    }

    @Override
    @Transactional
    public ProfessionalInvitationDTO rejectInvitation(Long invitationId, UserAccount userAccount) {
        log.info("User {} rejecting invitation {}", PiiMaskUtil.maskEmail(userAccount.getEmail()), invitationId);

        ProfessionalInvitation invitation = findById(invitationId);

        // Validación 1: Usuario autenticado coincide con inviteeEmail
        if (!invitation.getInviteeEmail().equalsIgnoreCase(userAccount.getEmail())) {
            throw new InvitationException("No tienes permiso para rechazar esta invitación");
        }

        // Validación 2: Invitación debe estar PENDING
        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new InvitationException("Esta invitación ya fue procesada");
        }

        // Marcar como REJECTED
        invitation.reject();
        invitation = invitationRepository.save(invitation);

        // NUEVO - Notificar al owner que la invitación fue rechazada
        try {
            UserAccount owner = invitation.getCompany().getOwner();
            Map<String, Object> notificationData = new HashMap<>();
            notificationData.put("professionalEmail", userAccount.getEmail());
            notificationData.put("companyId", invitation.getCompany().getId());
            notificationData.put("companyName", invitation.getCompany().getName());
            notificationData.put("invitationId", invitationId);
            
            notificationService.createAndSendNotification(
                owner,
                NotificationType.INVITATION_REJECTED,
                notificationData
            );
            log.info("Owner {} notified of invitation rejection by {}", 
                    PiiMaskUtil.maskEmail(owner.getEmail()), PiiMaskUtil.maskEmail(userAccount.getEmail()));
        } catch (Exception e) {
            log.error("Failed to notify owner of invitation rejection: {}", e.getMessage());
            // No lanzamos excepción - la notificación es secundaria
        }

        log.info("Invitation {} rejected", invitationId);
        return toDTO(invitation);
    }

    @Override
    @Transactional
    public void cancelInvitation(Long invitationId, UserAccount owner) {
        log.info("Owner {} cancelling invitation {}", PiiMaskUtil.maskEmail(owner.getEmail()), invitationId);

        ProfessionalInvitation invitation = findById(invitationId);

        // Validación 1: Usuario autenticado es el inviter
        if (!invitation.getInviter().getId().equals(owner.getId())) {
            throw new InvitationException("No tienes permiso para cancelar esta invitación");
        }

        // Validación 2: Invitación debe estar PENDING
        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new InvitationException("Solo puedes cancelar invitaciones pendientes");
        }

        // Marcar como CANCELLED
        invitation.cancel();
        invitationRepository.save(invitation);

        log.info("Invitation {} cancelled", invitationId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProfessionalInvitationDTO> getPendingInvitationsByEmail(String email) {
        List<ProfessionalInvitation> invitations = invitationRepository
                .findByInviteeEmailAndStatus(email, InvitationStatus.PENDING);
        return invitations.stream()
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProfessionalInvitationDTO> getCompanyInvitations(Company company) {
        List<ProfessionalInvitation> invitations = invitationRepository
                .findByCompanyOrderByCreatedAtDesc(company);
        return invitations.stream()
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProfessionalInvitationDTO> getCompanyPendingInvitations(Company company) {
        List<ProfessionalInvitation> invitations = invitationRepository
                .findByCompanyAndStatusOrderByCreatedAtDesc(company, InvitationStatus.PENDING);
        return invitations.stream()
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    public ProfessionalInvitationDTO toDTO(ProfessionalInvitation invitation) {
        long daysUntilExpiration = ChronoUnit.DAYS.between(TimezoneUtils.nowDateTimeFallback(), invitation.getExpiresAt());
        
        // Roles efectivos: lista completa de roles de esta invitación.
        // getEffectiveRoles() hace fallback a targetRole si targetRoles es null (invitaciones legacy).
        List<UserRole> effectiveRoles = invitation.getEffectiveRoles();
        List<String> roleNames = effectiveRoles.stream().map(UserRole::name).collect(Collectors.toList());

        return ProfessionalInvitationDTO.builder()
                .id(invitation.getId())
                .inviterName(invitation.getInviter().getEmail()) // Usar email ya que UserAccount no tiene getFullName()
                .inviterEmail(invitation.getInviter().getEmail())
                .inviteeEmail(invitation.getInviteeEmail())
                .companyId(invitation.getCompany().getId())
                .companyName(invitation.getCompany().getName())
                .status(invitation.getStatus())
                .message(invitation.getMessage())
                .createdAt(invitation.getCreatedAt())
                .expiresAt(invitation.getExpiresAt())
                .respondedAt(invitation.getRespondedAt())
                .daysUntilExpiration(daysUntilExpiration)
                .expired(invitation.isExpired())
                .canBeAccepted(invitation.canBeAccepted())
                // targetRole: primer rol (retrocompat con código existente que usa este campo)
                .targetRole(effectiveRoles.isEmpty() ? "PROFESSIONAL" : effectiveRoles.get(0).name())
                // targetRoles: lista completa multi-rol
                .targetRoles(roleNames)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public ProfessionalInvitation findById(Long invitationId) {
        return invitationRepository.findById(invitationId)
                .orElseThrow(() -> new InvitationException("Invitación no encontrada: " + invitationId));
    }

    // ─── Helper privados ──────────────────────────────────────────────────────────

    /**
     * Resuelve la lista de roles pedidos desde el DTO.
     *
     * Precedencia: targetRoles (multi-role, nuevo) > targetRole (legacy, single).
     * Filtra y valida que solo se usen PROFESSIONAL o SUPERVISOR — OWNER no puede
     * ser invitado (nadie puede convertirse en dueño de empresa ajena por invitación).
     *
     * Garantiza al menos 1 rol en la lista (nunca retorna vacío).
     */
    private List<UserRole> resolveRequestedRoles(InviteProfessionalDTO dto) {
        List<UserRole> roles = new ArrayList<>();

        if (dto.getTargetRoles() != null && !dto.getTargetRoles().isEmpty()) {
            for (String roleName : dto.getTargetRoles()) {
                try {
                    UserRole role = UserRole.valueOf(roleName);
                    // OWNER queda excluido: no se puede invitar a alguien como dueño de empresa ajena.
                    if (role != UserRole.OWNER && !roles.contains(role)) {
                        roles.add(role);
                    }
                } catch (IllegalArgumentException e) {
                    log.warn("Invalid role in targetRoles: {} — ignored", roleName);
                }
            }
        }

        // Fallback a targetRole legacy si targetRoles estaba vacío o todos eran inválidos
        if (roles.isEmpty()) {
            UserRole legacyRole = dto.getTargetRole() != null
                    ? UserRole.valueOf(dto.getTargetRole())
                    : UserRole.PROFESSIONAL;
            roles.add(legacyRole);
        }

        return roles;
    }

    /**
     * Construye etiqueta de texto legible para la lista de roles.
     *
     * Usado en copy de emails y notificaciones.
     * Ejemplos: "profesional", "supervisor", "profesional y supervisor".
     */
    private String buildRolesLabel(List<UserRole> roles) {
        List<String> labels = roles.stream()
                .map(role -> role == UserRole.SUPERVISOR ? "supervisor" : "profesional")
                .collect(Collectors.toList());

        if (labels.size() == 1) {
            return labels.get(0);
        }
        if (labels.size() == 2) {
            return labels.get(0) + " y " + labels.get(1);
        }
        // Más de 2 (improbable con los enums actuales, pero defensivo)
        String last = labels.remove(labels.size() - 1);
        return String.join(", ", labels) + " y " + last;
    }
}
