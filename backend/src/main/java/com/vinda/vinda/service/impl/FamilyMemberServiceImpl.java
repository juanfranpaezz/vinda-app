package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.family.AcceptTutorRequestDTO;
import com.vinda.vinda.model.dto.family.CreateFamilyMemberRequestDTO;
import com.vinda.vinda.model.dto.family.FamilyMemberResponseDTO;
import com.vinda.vinda.model.dto.family.IncomingFamilyRequestDTO;
import com.vinda.vinda.model.dto.family.ModifyTutorAccessDTO;
import com.vinda.vinda.model.dto.family.UpdateFamilyMemberRequestDTO;
import com.vinda.vinda.model.entity.FamilyMember;
import com.vinda.vinda.model.entity.FamilyMemberTutor;
import com.vinda.vinda.model.entity.FamilyMemberTutorConsent;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.FamilyRelationshipStatus;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.repository.FamilyMemberRepository;
import com.vinda.vinda.repository.FamilyMemberTutorConsentRepository;
import com.vinda.vinda.repository.FamilyMemberTutorRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.FamilyMemberService;
import com.vinda.vinda.service.RealTimeNotificationService;
import com.vinda.vinda.utils.InputSanitizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import com.vinda.vinda.utils.TimezoneUtils;
import com.vinda.vinda.util.PiiMaskUtil;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Implementación de FamilyMemberService.
 *
 * Reglas de negocio:
 * - Un tutor puede tener máximo 10 familiares activos.
 * - isDependent=true  → el tutor puede reservar y gestionar turnos del familiar.
 * - isDependent=false → el tutor solo puede ver el calendario del familiar.
 * - Familiares sin cuenta VINDA → status=DIRECT, activo inmediatamente.
 * - Familiares con cuenta VINDA → status=PENDING hasta que acepten (Fase 3).
 *
 * Fase 3 — Flujo de vinculación:
 * 1. Al crear un familiar con email registrado en VINDA → status=PENDING, se notifica al familiar.
 * 2. El familiar puede aceptar (→ACCEPTED), rechazar (→REJECTED) o revocar (→REVOKED).
 * 3. El tutor recibe notificación en cada respuesta del familiar.
 *
 * @author VINDA Team
 * @since 2026-02-19 (V1.0 - #8 Hijos/Familiares)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FamilyMemberServiceImpl implements FamilyMemberService {

    /** Máximo de familiares activos que puede tener un tutor. */
    private static final int MAX_FAMILY_MEMBERS_PER_TUTOR = 10;

    private final FamilyMemberRepository              familyMemberRepository;
    private final FamilyMemberTutorRepository         familyMemberTutorRepository;
    // C03-14 (2026-04-25): parental consent audit trail for menor additions (Art 7).
    private final FamilyMemberTutorConsentRepository  familyMemberTutorConsentRepository;
    private final UserAccountRepository               userAccountRepository;
    private final RealTimeNotificationService         notificationService;

    // ─────────────────────────────────────────────────────────────────────────
    // CREATE
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public FamilyMemberResponseDTO createFamilyMember(CreateFamilyMemberRequestDTO request,
                                                       UserAccount tutor) {
        log.debug("Creating family member for tutor {}", tutor.getId());

        // Validar límite de 10 familiares activos por tutor
        long currentCount = familyMemberTutorRepository.countActiveByTutor(tutor);
        if (currentCount >= MAX_FAMILY_MEMBERS_PER_TUTOR) {
            throw new ResponseStatusException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "No podés registrar más de " + MAX_FAMILY_MEMBERS_PER_TUTOR + " familiares."
            );
        }

        // ── Fase 3: detectar si el email corresponde a una cuenta VINDA ──────
        String email = request.getEmail() != null
                ? request.getEmail().trim().toLowerCase()
                : null;

        // ── Validar que el tutor no se registre a sí mismo ───────────────────
        if (email != null && !email.isBlank()
                && email.equals(tutor.getEmail().trim().toLowerCase())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "No podés registrarte como tu propio familiar.");
        }

        // ── Validar que no exista ya un familiar con el mismo email para este tutor ──
        if (email != null && !email.isBlank()) {
            boolean alreadyExists = familyMemberTutorRepository.findActiveByTutor(tutor)
                    .stream()
                    .anyMatch(fmt -> {
                        FamilyMember fm = fmt.getFamilyMember();
                        String fmEmail = fm.getEmail();
                        return fmEmail != null && fmEmail.trim().equalsIgnoreCase(email);
                    });
            if (alreadyExists) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Ya tenés un familiar registrado con ese email.");
            }
        }

        UserAccount linkedUser = null;
        FamilyRelationshipStatus linkStatus = FamilyRelationshipStatus.DIRECT;

        if (email != null && !email.isBlank()) {
            Optional<UserAccount> existingUser = userAccountRepository.findByEmail(email);
            if (existingUser.isPresent()) {
                linkedUser = existingUser.get();
                linkStatus = FamilyRelationshipStatus.PENDING;
                log.info("Email {} matches VINDA account {} — creating PENDING link",
                         email, linkedUser.getId());
            }
        }

        // Si el familiar NO tiene cuenta VINDA, nombre y apellido son obligatorios.
        // Si tiene cuenta (PENDING), son opcionales: el nombre real vendrá de su cuenta al aceptar.
        if (linkStatus == FamilyRelationshipStatus.DIRECT) {
            if (request.getName() == null || request.getName().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "El nombre es obligatorio cuando el familiar no tiene cuenta VINDA.");
            }
            if (request.getSurname() == null || request.getSurname().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "El apellido es obligatorio cuando el familiar no tiene cuenta VINDA.");
            }
        }

        // Calcular isMinor automáticamente si se provee birthdate
        boolean isMinor = Boolean.TRUE.equals(request.getIsMinor());
        if (!isMinor && request.getBirthdate() != null) {
            isMinor = request.getBirthdate().plusYears(18).isAfter(LocalDate.now());
        }

        // C03-14 (2026-04-25): if the dependent is a minor, the tutor MUST acknowledge under
        // sworn declaration to be the legal parent/tutor (Ley 25.326 Art 7). This must run
        // BEFORE persisting the FamilyMember so we never have a minor row in DB without an
        // accompanying consent audit record. The acknowledgement is captured in
        // FamilyMemberTutorConsent below, after the member is created and we have its id.
        if (isMinor && !Boolean.TRUE.equals(request.getParentalConsentAcknowledged())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Para registrar a un menor de edad debés confirmar bajo declaración jurada " +
                "ser su padre/madre o tutor legal y autorizar el tratamiento de sus datos.");
        }

        // isDependent:
        //   - DIRECT  → siempre true (el tutor gestiona al familiar directamente)
        //   - PENDING → false (el familiar con cuenta decidirá al aceptar)
        boolean isDependent = (linkStatus == FamilyRelationshipStatus.DIRECT);

        String storedName    = InputSanitizer.sanitizeOrNull(request.getName());
        String storedSurname = InputSanitizer.sanitizeOrNull(request.getSurname());
        String storedPhone   = InputSanitizer.sanitizePhone(request.getPhone());

        FamilyMember familyMember = FamilyMember.builder()
                .name(storedName)
                .surname(storedSurname)
                .email(email)
                .phone(storedPhone)
                // Birthdate solo relevante para familiares sin cuenta propia
                .birthdate(linkedUser == null ? request.getBirthdate() : null)
                .relationship(request.getRelationship() != null
                        ? request.getRelationship()
                        : com.vinda.vinda.model.enums.FamilyRelationship.OTHER)
                .isMinor(isMinor)
                .linkedUser(linkedUser)
                .build();

        familyMember = familyMemberRepository.save(familyMember);

        FamilyMemberTutor relation = FamilyMemberTutor.builder()
                .familyMember(familyMember)
                .tutor(tutor)
                .isPrimary(true)
                .isDependent(isDependent)
                .status(linkStatus)
                .build();
        relation = familyMemberTutorRepository.save(relation);

        // C03-14 (2026-04-25): persist parental consent audit row (only when minor).
        // Server-side timestamp — never trust client. Wrapped so an audit-trail failure
        // does not roll back the FamilyMember creation, but loud warn for ops.
        if (isMinor) {
            try {
                familyMemberTutorConsentRepository.save(FamilyMemberTutorConsent.builder()
                        .familyMemberId(familyMember.getId())
                        .tutorUserId(tutor.getId())
                        .consentGivenAt(TimezoneUtils.nowDateTimeFallback())
                        .consentTextVersion(FamilyMemberTutorConsent.CURRENT_CONSENT_TEXT_VERSION)
                        .build());
            } catch (RuntimeException e) {
                log.warn("[C03-14] Failed to persist FamilyMemberTutorConsent for familyMemberId={}, tutorId={}: {}",
                        familyMember.getId(), tutor.getId(), e.getMessage());
            }
        }

        // ── Fase 3: notificar al familiar si el vínculo es PENDING ───────────
        if (linkStatus == FamilyRelationshipStatus.PENDING && linkedUser != null) {
            sendTutorRequestNotification(linkedUser, tutor, familyMember, relation, isDependent);
        }
        // ─────────────────────────────────────────────────────────────────────

        log.info("Family member {} created by tutor {} (isDependent={}, status={})",
                 familyMember.getId(), tutor.getId(), isDependent, linkStatus);
        return toDTO(familyMember, relation);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // UPDATE
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public FamilyMemberResponseDTO updateFamilyMember(Long familyMemberId,
                                                       UpdateFamilyMemberRequestDTO request,
                                                       UserAccount tutor) {
        FamilyMember member = findById(familyMemberId);
        FamilyMemberTutor relation = findActiveTutorRelation(member, tutor);

        boolean hasLinkedAccount = member.getLinkedUser() != null;

        // ── Reglas para familiares con cuenta VINDA vinculada ─────────────────
        if (hasLinkedAccount) {
            // El nombre visible viene del UserAccount → el tutor no puede sobreescribirlo.
            if (request.getName() != null || request.getSurname() != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "No podés modificar el nombre de un familiar con cuenta VINDA vinculada. " +
                        "El nombre proviene de su propia cuenta.");
            }
            // La fecha de nacimiento tampoco se edita para cuentas vinculadas.
            if (request.getBirthdate() != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "No podés modificar la fecha de nacimiento de un familiar con cuenta VINDA vinculada.");
            }
            // El email tampoco puede cambiarse: está atado al linkedUser.
            if (request.getEmail() != null
                    && !request.getEmail().trim().equalsIgnoreCase(member.getEmail())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "No podés cambiar el email de un familiar con cuenta VINDA vinculada. " +
                        "Si querés desvincular la cuenta, eliminá y volvé a crear el familiar.");
            }
        } else {
            // Familiar DIRECTO (sin cuenta vinculada): se pueden editar todos los campos.

            // ── Seguridad: si el nuevo email apunta a una cuenta VINDA, se convierte
            //    automáticamente en solicitud PENDING — no puede quedar como DIRECT. ──
            if (request.getEmail() != null) {
                String newEmail = request.getEmail().trim().toLowerCase();

                // Validar que no sea el propio email del tutor
                if (newEmail.equals(tutor.getEmail().trim().toLowerCase())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "No podés registrarte como tu propio familiar.");
                }

                // Detectar si el nuevo email pertenece a una cuenta VINDA
                Optional<UserAccount> matchedUser = userAccountRepository.findByEmail(newEmail);
                if (matchedUser.isPresent()) {
                    // Cambio a PENDING: requiere aceptación del familiar
                    member.setEmail(newEmail);
                    member.setLinkedUser(matchedUser.get());
                    relation.setStatus(FamilyRelationshipStatus.PENDING);
                    relation.setIsDependent(false);
                    relation.setIsPrivate(false);
                    familyMemberTutorRepository.save(relation);
                    // Notificar al familiar
                    sendTutorRequestNotification(matchedUser.get(), tutor, member, relation, false);
                    log.info("Family member {} email changed to VINDA account {} — now PENDING",
                             familyMemberId, matchedUser.get().getId());
                } else {
                    member.setEmail(newEmail);
                }
            }

            if (request.getName()    != null) member.setName(InputSanitizer.sanitize(request.getName()));
            if (request.getSurname() != null) member.setSurname(InputSanitizer.sanitize(request.getSurname()));
            if (request.getBirthdate() != null) {
                member.setBirthdate(request.getBirthdate());
                member.setIsMinor(request.getBirthdate().plusYears(18).isAfter(LocalDate.now()));
            }
        }

        if (request.getPhone() != null) member.setPhone(InputSanitizer.sanitizePhone(request.getPhone()));

        member = familyMemberRepository.save(member);
        log.info("Family member {} updated by tutor {}", familyMemberId, tutor.getId());
        return toDTO(member, relation);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // DELETE
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public void deleteFamilyMember(Long familyMemberId, UserAccount tutor) {
        FamilyMember member = findById(familyMemberId);
        findActiveTutorRelation(member, tutor); // Valida que sea tutor activo

        // Eliminar todas las relaciones de tutores (cascade manual)
        List<FamilyMemberTutor> relations = familyMemberTutorRepository.findByFamilyMember(member);
        familyMemberTutorRepository.deleteAll(relations);

        familyMemberRepository.delete(member);
        log.info("Family member {} deleted by tutor {}", familyMemberId, tutor.getId());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // TUTORS
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public void addTutor(Long familyMemberId, Long tutorUserId, UserAccount currentUser) {
        FamilyMember member = findById(familyMemberId);
        findActiveTutorRelation(member, currentUser); // Solo tutores activos pueden agregar

        UserAccount newTutor = userAccountRepository.findById(tutorUserId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Usuario con ID " + tutorUserId + " no encontrado"));

        if (familyMemberTutorRepository.existsByFamilyMemberAndTutor(member, newTutor)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El usuario ya tiene un vínculo con este familiar.");
        }

        FamilyMemberTutor relation = FamilyMemberTutor.builder()
                .familyMember(member)
                .tutor(newTutor)
                .isPrimary(false)
                .isDependent(false)
                .status(FamilyRelationshipStatus.DIRECT)
                .build();
        familyMemberTutorRepository.save(relation);

        log.info("Tutor {} added to family member {} by {}",
                 tutorUserId, familyMemberId, currentUser.getId());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // QUERIES
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<FamilyMemberResponseDTO> getFamilyMembers(UserAccount tutor) {
        // Devolver DIRECT, ACCEPTED y también PENDING (para que el tutor vea
        // qué familiares están esperando confirmar el vínculo).
        List<FamilyRelationshipStatus> visibleStatuses = List.of(
            FamilyRelationshipStatus.DIRECT,
            FamilyRelationshipStatus.ACCEPTED,
            FamilyRelationshipStatus.PENDING
        );
        return familyMemberTutorRepository.findActiveByTutor(tutor, visibleStatuses)
                .stream()
                .map(rel -> toDTO(rel.getFamilyMember(), rel))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isTutor(UserAccount user, FamilyMember familyMember) {
        return familyMemberTutorRepository.existsActiveByFamilyMemberAndTutor(familyMember, user);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isDependent(UserAccount tutor, FamilyMember familyMember) {
        return familyMemberTutorRepository
                .findActiveByFamilyMemberAndTutor(familyMember, tutor)
                .map(FamilyMemberTutor::getIsDependent)
                .orElse(false);
    }

    @Override
    @Transactional(readOnly = true)
    public FamilyMember findById(Long familyMemberId) {
        return familyMemberRepository.findById(familyMemberId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException(
                        "FamilyMember", familyMemberId));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // LINK ACCOUNT
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public void linkToUserAccount(Long familyMemberId, UserAccount user, UserAccount tutor) {
        FamilyMember member = findById(familyMemberId);
        findActiveTutorRelation(member, tutor);

        member.setLinkedUser(user);
        familyMemberRepository.save(member);
        log.info("Family member {} linked to user {}", familyMemberId, user.getId());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // FASE 3 — INCOMING REQUESTS (vista del FAMILIAR / linked user)
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<IncomingFamilyRequestDTO> getIncomingRequests(UserAccount linkedUser) {
        return familyMemberTutorRepository
                .findAllNonDirectByLinkedUser(linkedUser)
                .stream()
                .map(this::toIncomingRequestDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public long getPendingRequestsCount(UserAccount linkedUser) {
        return familyMemberTutorRepository.countPendingByLinkedUser(linkedUser);
    }

    @Override
    @Transactional
    public void acceptTutorRequest(Long tutorRelationId, UserAccount linkedUser,
                                   AcceptTutorRequestDTO options) {
        FamilyMemberTutor relation = findRelationForLinkedUser(tutorRelationId, linkedUser);

        if (relation.getStatus() != FamilyRelationshipStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La solicitud no está pendiente de respuesta (estado actual: " +
                    relation.getStatus() + ").");
        }

        // El familiar decide el nivel de acceso, independientemente de lo que pidió el tutor.
        boolean privateMode     = options != null && options.isPrivateMode();
        boolean allowManagement = !privateMode && options != null && options.isAllowManagement();

        relation.setStatus(FamilyRelationshipStatus.ACCEPTED);
        relation.setIsDependent(allowManagement);
        relation.setIsPrivate(privateMode);
        relation.setConfirmedAt(TimezoneUtils.nowDateTimeFallback());
        familyMemberTutorRepository.save(relation);

        log.info("Tutor request {} accepted by linked user {} (management={}, private={})",
                 tutorRelationId, linkedUser.getId(), allowManagement, privateMode);

        // Notificar al tutor
        sendFamilyResponseNotification(
            relation.getTutor(),
            linkedUser,
            relation.getFamilyMember(),
            NotificationType.FAMILY_REQUEST_ACCEPTED
        );
    }

    @Override
    @Transactional
    public void modifyTutorAccess(Long tutorRelationId, UserAccount linkedUser,
                                   ModifyTutorAccessDTO dto) {
        FamilyMemberTutor relation = findRelationForLinkedUser(tutorRelationId, linkedUser);

        if (relation.getStatus() != FamilyRelationshipStatus.ACCEPTED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Solo podés modificar el acceso de vínculos en estado ACCEPTED " +
                    "(estado actual: " + relation.getStatus() + ").");
        }

        boolean changed = false;

        if (dto.getPrivateMode() != null) {
            relation.setIsPrivate(dto.getPrivateMode());
            if (Boolean.TRUE.equals(dto.getPrivateMode())) {
                relation.setIsDependent(false); // privado implica sin gestión
            }
            changed = true;
        }

        if (dto.getAllowManagement() != null) {
            // No permitir gestión completa si el modo privado está activo
            boolean effectiveManagement = dto.getAllowManagement()
                    && !Boolean.TRUE.equals(relation.getIsPrivate());
            relation.setIsDependent(effectiveManagement);
            changed = true;
        }

        if (changed) {
            familyMemberTutorRepository.save(relation);
            log.info("Tutor access {} modified by linked user {} (management={}, private={})",
                     tutorRelationId, linkedUser.getId(),
                     relation.getIsDependent(), relation.getIsPrivate());
        }
    }

    @Override
    @Transactional
    public void rejectTutorRequest(Long tutorRelationId, UserAccount linkedUser) {
        FamilyMemberTutor relation = findRelationForLinkedUser(tutorRelationId, linkedUser);

        if (relation.getStatus() != FamilyRelationshipStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Solo podés rechazar solicitudes en estado PENDING (estado actual: " +
                    relation.getStatus() + ").");
        }

        relation.setStatus(FamilyRelationshipStatus.REJECTED);
        relation.setConfirmedAt(TimezoneUtils.nowDateTimeFallback());
        familyMemberTutorRepository.save(relation);

        log.info("Tutor request {} rejected by linked user {}", tutorRelationId, linkedUser.getId());

        // Notificar al tutor
        sendFamilyResponseNotification(
            relation.getTutor(),
            linkedUser,
            relation.getFamilyMember(),
            NotificationType.FAMILY_REQUEST_REJECTED
        );
    }

    @Override
    @Transactional
    public void revokeAccess(Long tutorRelationId, UserAccount linkedUser) {
        FamilyMemberTutor relation = findRelationForLinkedUser(tutorRelationId, linkedUser);

        if (relation.getStatus() != FamilyRelationshipStatus.ACCEPTED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Solo podés revocar vínculos en estado ACCEPTED (estado actual: " +
                    relation.getStatus() + ").");
        }

        relation.setStatus(FamilyRelationshipStatus.REVOKED);
        relation.setConfirmedAt(TimezoneUtils.nowDateTimeFallback());
        familyMemberTutorRepository.save(relation);

        log.info("Tutor access {} revoked by linked user {}", tutorRelationId, linkedUser.getId());

        // Notificar al tutor
        sendFamilyResponseNotification(
            relation.getTutor(),
            linkedUser,
            relation.getFamilyMember(),
            NotificationType.FAMILY_ACCESS_REVOKED
        );
    }

    // ─────────────────────────────────────────────────────────────────────────
    // MAPPERS
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    public FamilyMemberResponseDTO toDTO(FamilyMember member) {
        return toDTO(member, null);
    }

    @Override
    public FamilyMemberResponseDTO toDTO(FamilyMember member, FamilyMemberTutor tutorRelation) {
        if (member == null) return null;

        String linkedUserEmail = null;
        boolean hasLinkedAccount = false;
        UserAccount linkedUser = null;
        try {
            if (member.hasLinkedAccount()) {
                hasLinkedAccount = true;
                linkedUser = member.getLinkedUser();
                linkedUserEmail = linkedUser.getEmail();
            }
        } catch (Exception ignored) {
            // LazyInitializationException — dejamos como false
        }

        // Determinar si el vínculo está ACEPTADO (o DIRECT, que también es activo)
        boolean isAccepted = tutorRelation == null
                || tutorRelation.getStatus() == FamilyRelationshipStatus.DIRECT
                || tutorRelation.getStatus() == FamilyRelationshipStatus.ACCEPTED;

        // ── Nombre visible:
        //    · Con cuenta vinculada  → siempre se toma de UserAccount (PENDING o ACCEPTED).
        //      La fecha de nacimiento nunca se expone.
        //    · Sin cuenta (DIRECT)   → el nombre ingresado por el tutor; birthdate visible. ──
        String displayName    = member.getName();
        String displaySurname = member.getSurname();
        String displayFullName = member.getFullName();
        java.time.LocalDate displayBirthdate = null;

        if (hasLinkedAccount && linkedUser != null) {
            String accountFullName = linkedUser.getFullName();
            if (accountFullName != null && !accountFullName.isBlank()) {
                displayFullName = accountFullName;
                String[] parts = accountFullName.split(" ", 2);
                displayName    = parts[0];
                displaySurname = parts.length > 1 ? parts[1] : "";
            }
            // birthdate nunca se expone cuando hay cuenta vinculada
        } else if (!hasLinkedAccount) {
            displayBirthdate = member.getBirthdate();
        }

        FamilyMemberResponseDTO.FamilyMemberResponseDTOBuilder builder =
                FamilyMemberResponseDTO.builder()
                        .id(member.getId())
                        .name(displayName)
                        .surname(displaySurname)
                        .fullName(displayFullName)
                        .email(member.getEmail())
                        .phone(member.getPhone())
                        .birthdate(displayBirthdate)
                        .relationship(member.getRelationship())
                        .isMinor(member.getIsMinor())
                        .hasLinkedAccount(hasLinkedAccount)
                        .linkedUserEmail(linkedUserEmail)
                        .createdAt(member.getCreatedAt())
                        .updatedAt(member.getUpdatedAt());

        if (tutorRelation != null) {
            builder.isDependent(tutorRelation.getIsDependent())
                   .isPrivate(tutorRelation.getIsPrivate())
                   .status(tutorRelation.getStatus());
        }

        return builder.build();
    }

    /** Convierte una FamilyMemberTutor en IncomingFamilyRequestDTO (para el familiar). */
    private IncomingFamilyRequestDTO toIncomingRequestDTO(FamilyMemberTutor relation) {
        FamilyMember member = relation.getFamilyMember();
        UserAccount tutor   = relation.getTutor();

        String tutorName  = null;
        String tutorEmail = null;
        Long   tutorId    = null;
        try {
            tutorName  = tutor.getFullName() != null ? tutor.getFullName() : tutor.getEmail();
            tutorEmail = tutor.getEmail();
            tutorId    = tutor.getId();
        } catch (Exception ignored) { /* lazy */ }

        return IncomingFamilyRequestDTO.builder()
                .tutorRelationId(relation.getId())
                .familyMemberId(member.getId())
                .registeredName(member.getFullName())
                .relationship(member.getRelationship())
                .isMinor(member.getIsMinor())
                .tutorId(tutorId)
                .tutorName(tutorName)
                .tutorEmail(tutorEmail)
                .isDependent(relation.getIsDependent())        // lo que el tutor pidió / lo vigente
                .grantedManagement(relation.getIsDependent())  // lo que el familiar otorgó
                .isPrivate(relation.getIsPrivate())
                .status(relation.getStatus())
                .requestedAt(relation.getAddedAt())
                .respondedAt(relation.getConfirmedAt())
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // HELPERS PRIVADOS
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Obtiene la relación tutor-familiar del tutor dado.
     * Incluye DIRECT, ACCEPTED y PENDING (un tutor puede editar o eliminar
     * un familiar aunque el vínculo esté pendiente de confirmación).
     * Lanza 403 si el usuario no tiene ningún vínculo con el familiar.
     */
    private FamilyMemberTutor findActiveTutorRelation(FamilyMember member, UserAccount tutor) {
        return familyMemberTutorRepository
                .findActiveByFamilyMemberAndTutor(member, tutor,
                    List.of(FamilyRelationshipStatus.DIRECT,
                            FamilyRelationshipStatus.ACCEPTED,
                            FamilyRelationshipStatus.PENDING))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "No tenés permiso para gestionar este familiar."));
    }

    /**
     * Obtiene una relación donde el familiar es el linked user dado.
     * Lanza 404 si no existe o no pertenece al usuario.
     */
    private FamilyMemberTutor findRelationForLinkedUser(Long tutorRelationId, UserAccount linkedUser) {
        return familyMemberTutorRepository
                .findByIdAndLinkedUser(tutorRelationId, linkedUser)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Solicitud no encontrada o no tenés permiso para gestionarla."));
    }

    /**
     * Envía una notificación FAMILY_TUTOR_REQUEST al familiar con cuenta VINDA.
     * El familiar recibe: quién es el tutor, cómo lo registró, y qué permisos pide.
     */
    private void sendTutorRequestNotification(UserAccount recipient,
                                               UserAccount tutor,
                                               FamilyMember familyMember,
                                               FamilyMemberTutor relation,
                                               boolean isDependent) {
        try {
            String tutorFullName = tutor.getFullName() != null ? tutor.getFullName() : tutor.getEmail();
            notificationService.createAndSendNotification(
                recipient,
                NotificationType.FAMILY_TUTOR_REQUEST,
                Map.of(
                    "tutorRelationId",   relation.getId(),
                    "tutorId",           tutor.getId(),
                    "tutorName",         tutorFullName,
                    "tutorEmail",        tutor.getEmail(),
                    "registeredName",    familyMember.getFullName(),
                    "relationship",      familyMember.getRelationship().name(),
                    "isDependent",       isDependent,
                    "isMinor",           Boolean.TRUE.equals(familyMember.getIsMinor())
                )
            );
        } catch (Exception e) {
            log.warn("Could not send FAMILY_TUTOR_REQUEST notification to {}: {}",
                     PiiMaskUtil.maskEmail(recipient.getEmail()), e.getMessage());
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AUTO-VINCULACIÓN al crear una cuenta VINDA
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Al registrarse un nuevo usuario, busca si algún tutor lo había registrado como
     * familiar DIRECT con ese email. Si existen, actualiza a PENDING y notifica.
     *
     * Lógica:
     * 1. Buscar FamilyMember con email = newUser.email y linkedUser = null
     * 2. Para cada familiar encontrado, linkear a la cuenta nueva
     * 3. Cambiar sus relaciones DIRECT → PENDING (el nuevo usuario debe decidir)
     * 4. Enviar FAMILY_TUTOR_REQUEST al nuevo usuario
     */
    @Override
    @Transactional
    public void checkAndLinkNewAccount(UserAccount newUser) {
        String email = newUser.getEmail().trim().toLowerCase();
        List<FamilyMember> unlinked = familyMemberRepository.findByEmailAndLinkedUserIsNull(email);

        if (unlinked.isEmpty()) return;

        log.info("New account {} has {} unlinked family member(s) — converting DIRECT → PENDING",
                 email, unlinked.size());

        for (FamilyMember member : unlinked) {
            // Linkear la cuenta nueva
            member.setLinkedUser(newUser);
            familyMemberRepository.save(member);

            // Convertir todas las relaciones DIRECT de este familiar a PENDING
            List<FamilyMemberTutor> directRelations =
                    familyMemberTutorRepository.findByFamilyMemberAndStatus(
                            member, FamilyRelationshipStatus.DIRECT);

            for (FamilyMemberTutor relation : directRelations) {
                relation.setStatus(FamilyRelationshipStatus.PENDING);
                relation.setIsDependent(false); // el nuevo usuario decidirá
                familyMemberTutorRepository.save(relation);

                // Notificar al nuevo usuario sobre cada solicitud pendiente
                sendTutorRequestNotification(newUser, relation.getTutor(), member, relation, false);

                log.info("Family member {} (tutor={}) converted DIRECT→PENDING for new user {}",
                         member.getId(), relation.getTutor().getId(), newUser.getId());
            }
        }
    }

    /**
     * Envía una notificación de respuesta al tutor.
     * Usado para FAMILY_REQUEST_ACCEPTED, FAMILY_REQUEST_REJECTED y FAMILY_ACCESS_REVOKED.
     */
    private void sendFamilyResponseNotification(UserAccount tutor,
                                                  UserAccount linkedUser,
                                                  FamilyMember familyMember,
                                                  NotificationType type) {
        try {
            String linkedUserFullName = linkedUser.getFullName() != null ? linkedUser.getFullName() : linkedUser.getEmail();
            notificationService.createAndSendNotification(
                tutor,
                type,
                Map.of(
                    "linkedUserId",    linkedUser.getId(),
                    "linkedUserName",  linkedUserFullName,
                    "linkedUserEmail", linkedUser.getEmail(),
                    "familyMemberId",  familyMember.getId(),
                    "memberName",      familyMember.getFullName()
                )
            );
        } catch (Exception e) {
            log.warn("Could not send {} notification to tutor {}: {}",
                     type, PiiMaskUtil.maskEmail(tutor.getEmail()), e.getMessage());
        }
    }
}
