package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.dto.team.TeamMemberDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import com.vinda.vinda.service.OwnerProfessionalManagementService;
import com.vinda.vinda.service.UserRoleAssignmentService;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Implementación del servicio de gestión de profesionales por parte del owner.
 *
 * Patrón de implementación: mismo estilo que ProfessionalInvitationServiceImpl
 * (repositorios directos para profile + PCA; servicio para URA para invalidar caché JWT).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OwnerProfessionalManagementServiceImpl implements OwnerProfessionalManagementService {

    private final ProfessionalProfileRepository professionalProfileRepository;
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
    private final UserRoleAssignmentService userRoleAssignmentService;
    private final ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;

    @Override
    @Transactional
    // R-04: la autorización de tenant ya ocurrió en el controller via @PreAuthorize(IS_OWNER_FOR_COMPANY).
    // La transacción cubre los 3 pasos (perfil + URA + PCA) para garantizar atomicidad:
    // si cualquier paso falla, ninguno queda persistido y el estado de la empresa es consistente.
    public TeamMemberDTO selfEnrollAsProfessional(UserAccount owner, Company company) {
        log.info("Owner {} self-enrolling as professional in company {}",
                PiiMaskUtil.maskEmail(owner.getEmail()), company.getId());

        // ── Paso 0: Idempotencia — verificar que no tenga ya rol PROFESSIONAL activo ────────
        // Buscamos UserRoleAssignment con role=PROFESSIONAL independientemente de isActive.
        // Si existe y está activo → lanzar 400. Si existe pero inactivo → el dueño puede
        // auto-inscribirse nuevamente (raro, pero válido; el URA inactivo no cuenta).
        Optional<UserRoleAssignment> existingProfessionalRole =
                userRoleAssignmentRepository.findByUserAccountAndCompanyAndRole(
                        owner, company, UserRole.PROFESSIONAL);

        if (existingProfessionalRole.isPresent()
                && Boolean.TRUE.equals(existingProfessionalRole.get().getIsActive())) {
            log.warn("Owner {} already has active PROFESSIONAL role in company {}",
                    PiiMaskUtil.maskEmail(owner.getEmail()), company.getId());
            // Mensaje en español criollo por R-11 (mensajes usuario en español)
            throw new BadRequestException("Ya sos profesional en esta empresa. No hace falta volver a registrarte.");
        }

        // ── Paso 1: Crear o reusar ProfessionalProfile ───────────────────────────────────────
        // El dueño puede haber aceptado una invitación como profesional en el pasado
        // (con un perfil ya existente) o nunca haber tenido uno.
        // ProfessionalProfile tiene @OneToOne único por UserAccount → findByUserAccount es suficiente.
        ProfessionalProfile professionalProfile = professionalProfileRepository
                .findByUserAccount(owner)
                .orElseGet(() -> {
                    // Nombre tomado de fullName del UserAccount; fallback al email si el usuario
                    // no completó su nombre (cuentas creadas con Google OAuth sin sync de name).
                    String fullName = owner.getFullName() != null && !owner.getFullName().isBlank()
                            ? owner.getFullName()
                            : owner.getEmail();

                    // avatarUrl: usar profilePictureUrl del UserAccount si existe (puede haber
                    // sido seteado por Google OAuth). Queda null si no hay foto.
                    String avatarUrl = owner.getProfilePictureUrl();

                    // defaultSlotMinutes = 30 por decisión CEO Q4=B (duración por defecto, sin formulario).
                    // El dueño puede ajustarlo después desde su panel de profesional.
                    ProfessionalProfile newProfile = ProfessionalProfile.builder()
                            .userAccount(owner)
                            .fullName(fullName)
                            .avatarUrl(avatarUrl)
                            // isIndependent=false: pertenece a una empresa específica (esta empresa).
                            // No es consultor independiente — trabaja dentro de su propio negocio.
                            .isIndependent(false)
                            // 30 min por Q4=B. El dueño puede cambiarlo desde configuración de perfil.
                            .defaultSlotMinutes(30)
                            .build();

                    log.info("Creating new ProfessionalProfile for owner {} in company {}",
                            PiiMaskUtil.maskEmail(owner.getEmail()), company.getId());
                    return professionalProfileRepository.save(newProfile);
                });

        // ── Paso 2: Crear UserRoleAssignment(PROFESSIONAL) para esta empresa ────────────────
        // Usamos el SERVICIO (no el repositorio directo) para invalidar el caché JWT.
        // Sin esto, el token JWT del owner no reflejaría el nuevo rol PROFESSIONAL hasta
        // la próxima expiración del token — el dueño vería su panel sin cambios.
        // Verificamos primero por si ya existe inactivo (no redundar con el save del servicio).
        if (existingProfessionalRole.isEmpty()) {
            // No existe ningún URA PROFESSIONAL para esta empresa → crear uno nuevo.
            userRoleAssignmentService.create(owner, company, UserRole.PROFESSIONAL);
            log.info("Created UserRoleAssignment(PROFESSIONAL) for owner {} in company {}",
                    PiiMaskUtil.maskEmail(owner.getEmail()), company.getId());
        } else {
            // Existe URA inactivo → reactivarlo.
            // Usamos el servicio para mantener invalidación de caché consistente.
            userRoleAssignmentService.activate(existingProfessionalRole.get().getId());
            log.info("Reactivated existing UserRoleAssignment(PROFESSIONAL) for owner {} in company {}",
                    PiiMaskUtil.maskEmail(owner.getEmail()), company.getId());
        }

        // ── Paso 3: Crear o reactivar ProfessionalCompanyAssignment ─────────────────────────
        // El PCA vincula el perfil profesional a la empresa. La entidad tiene
        // @SQLRestriction("is_active = true"), por lo que las filas inactivas son invisibles
        // para las queries normales. Usamos findByProfessionalAndCompanyIncludingInactive
        // (query nativa) para detectar PCAs previos desactivados y reactivarlos en lugar de
        // crear un duplicado que violaría la unique constraint (professional_id, company_id, branch_id).
        Optional<ProfessionalCompanyAssignment> existingPCA =
                professionalCompanyAssignmentRepository
                        .findByProfessionalAndCompanyIncludingInactive(
                                professionalProfile.getId(), company.getId());

        ProfessionalCompanyAssignment companyAssignment;
        if (existingPCA.isPresent()) {
            // Reactivar PCA existente (puede haber sido desactivado si el dueño fue removido previamente).
            companyAssignment = existingPCA.get();
            companyAssignment.setIsActive(true);
            companyAssignment.setRole(UserRole.PROFESSIONAL);
            companyAssignment.setLeftAt(null);
            log.info("Reactivated existing PCA for owner {} in company {}",
                    PiiMaskUtil.maskEmail(owner.getEmail()), company.getId());
        } else {
            // PCA no existe para nada → crear uno nuevo.
            companyAssignment = ProfessionalCompanyAssignment.builder()
                    .professional(professionalProfile)
                    .company(company)
                    .role(UserRole.PROFESSIONAL)
                    .isActive(true)
                    // branch=null: el dueño trabaja en toda la empresa, no en una sucursal específica.
                    // Si en el futuro quiere asignarse a una sucursal, lo hace desde el panel de perfil.
                    // scheduleOnly=false (builder default): puede tener turnos reservados, no solo horarios.
                    .build();
            log.info("Created new PCA for owner {} in company {}",
                    PiiMaskUtil.maskEmail(owner.getEmail()), company.getId());
        }
        professionalCompanyAssignmentRepository.save(companyAssignment);

        // ── Paso 4: Construir respuesta ──────────────────────────────────────────────────────
        // Devolvemos TeamMemberDTO para que el frontend pueda actualizar la lista del equipo
        // sin recargar toda la página. Incluimos los roles OWNER + PROFESSIONAL porque el dueño
        // tiene ambos simultáneamente (Q-SUP-C=A: una persona puede tener múltiples roles).
        TeamMemberDTO result = TeamMemberDTO.builder()
                .userAccountId(owner.getId())
                .fullName(professionalProfile.getFullName())
                .email(owner.getEmail())
                .avatarUrl(professionalProfile.getAvatarUrl() != null
                        ? professionalProfile.getAvatarUrl()
                        : owner.getProfilePictureUrl())
                // Listamos ambos roles: OWNER (que ya tenía) + PROFESSIONAL (el nuevo).
                // El frontend usa este campo para renderizar los badges de roles.
                .roles(List.of("OWNER", "PROFESSIONAL"))
                // isCurrentUser=true porque el endpoint solo puede ser llamado por el dueño mismo.
                .isCurrentUser(true)
                .professionalProfileId(professionalProfile.getId())
                .professionalCompanyAssignmentId(companyAssignment.getId())
                // scheduleCount y upcomingAppointmentsCount = 0 en el momento de la inscripción.
                // El dueño cargará su horario en el siguiente paso del onboarding.
                .scheduleCount(0)
                .upcomingAppointmentsCount(0)
                .build();

        log.info("Owner {} successfully self-enrolled as professional in company {}. " +
                "ProfessionalProfile.id={}, PCA.id={}",
                PiiMaskUtil.maskEmail(owner.getEmail()), company.getId(),
                professionalProfile.getId(), companyAssignment.getId());

        return result;
    }
}
