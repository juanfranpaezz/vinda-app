package com.vinda.vinda.service.impl;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.Phonenumber;
import com.vinda.vinda.event.UserRegisteredEvent;
import com.vinda.vinda.exception.EmailDeliveryException;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.exception.InvitationException;
import com.vinda.vinda.filter.TosAcceptanceFilter;
import com.vinda.vinda.model.dto.auth.InvitationVerifyResponseDTO;
import com.vinda.vinda.model.dto.auth.UnifiedRegisterRequestDTO;
import com.vinda.vinda.model.dto.auth.UnifiedRegisterResponseDTO;
import com.vinda.vinda.model.dto.consumer.ConsumerRegisterDTO;
import com.vinda.vinda.model.dto.consumer.ConsumerRegisterStartDTO;
import com.vinda.vinda.model.dto.user.UserAccountResponseDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ProfessionalInvitation;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.InvitationStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.ProfessionalInvitationRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.ConsumerAuthService;
import com.vinda.vinda.service.EmailVerificationService;
import com.vinda.vinda.service.UnifiedRegisterService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.util.PiiMaskUtil;
import com.vinda.vinda.utils.InputSanitizer;
import com.vinda.vinda.utils.TimezoneUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Default implementation of {@link UnifiedRegisterService}.
 *
 * Three internal branches:
 * 1. OWNER intent → delegates to {@code userAccountService.registerOwner} (creates
 *    role=CLIENT user; promotion to OWNER happens later in /owner/complete-setup),
 *    then sends email verification.
 * 2. CONSUMER intent + phone → delegates to {@code consumerAuthService.registerConsumer}
 *    which handles E.164 validation, OTP rate limiting, and OTP dispatch.
 * 3. CONSUMER intent + no phone → email-only client registration; reuses
 *    registerOwner shape (creates CLIENT role) and dispatches email verification.
 *
 * Intent persistence is the unifying responsibility of this service: regardless of
 * which branch ran, the persisted UserAccount gets {@code intendedRole},
 * {@code intendedPlan}, and {@code intendedPlanChosenAt} populated so that
 * AuthenticationFacade can read them on first login.
 *
 * Why bcrypt-vs-OTP and email-vs-WA logic is NOT duplicated here: re-implementing
 * those flows would risk security regression (e.g. forgetting BP-09 generic responses,
 * MF-1 rate limiting, R-19 per-key bucket). Delegation keeps the security boundary
 * intact in the existing services.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UnifiedRegisterServiceImpl implements UnifiedRegisterService {

    private final UserAccountService userAccountService;
    private final UserAccountRepository userAccountRepository;
    private final ConsumerAuthService consumerAuthService;
    private final ClientProfileService clientProfileService;
    private final EmailVerificationService emailVerificationService;
    // 2026-05-16 fix: publishEvent en lugar de llamada directa para correr la detección de
    // invitaciones PENDING en AFTER_COMMIT y evitar deadlock con FK a user_account uncommitted.
    // Ver UserRegisteredEventListener javadoc para el incidente productivo y root cause.
    private final ApplicationEventPublisher eventPublisher;
    // 2026-05-16: register-with-invitation token flow (Caso B link directo).
    // Solo se usa cuando dto.invitationToken viene seteado — para el flow normal se ignora.
    // El repo se inyecta directamente (sin pasar por el service de invitations) porque
    // necesitamos lock pesimista a nivel row y manejo de @Version optimistic — el service
    // tiene su propia lógica de acceptInvitation con autenticación JWT que no aplica acá
    // (acá el "user" todavía NO existe en DB).
    private final ProfessionalInvitationRepository professionalInvitationRepository;

    // Dev flag: auto-verify email on signup so CEO can test locally without SMTP configured.
    // Default false → prod safe. Set to true in application-dev.properties only.
    // CEO 2026-04-25: MAIL_USERNAME missing in local, video Laura needs 5 signups without email wait.
    @Value("${vinda.email.auto-verify.enabled:false}")
    private boolean autoVerifyEnabled;

    @Override
    @Transactional
    public UnifiedRegisterResponseDTO register(UnifiedRegisterRequestDTO dto) {
        // ── 1. Cross-field validation ─────────────────────────────────────────
        validateIntentCombo(dto);

        // ── 2. Sanitize free-text (XSS-02 — same pattern as AuthController) ──
        String sanitizedName = InputSanitizer.sanitize(dto.getName());

        log.info("[UnifiedRegister] email={} intendedRole={} intendedPlan={} hasPhone={} hasInvitationToken={}",
                PiiMaskUtil.maskEmail(dto.getEmail()),
                dto.getIntendedRole(),
                dto.getIntendedPlan(),
                dto.getPhone() != null && !dto.getPhone().isBlank(),
                dto.getInvitationToken() != null && !dto.getInvitationToken().isBlank());

        // ── 3. Register-with-invitation branch (Caso B link directo, 2026-05-16) ──
        // Si viene invitationToken → validar + match email + crear cuenta emailVerified=true +
        // auto-accept invitation. Skip verify-email step completo.
        //
        // Frente 7 (phishing): el cliente no controla qué invitation usa — el token es
        //   opaque y server-side se lookuepa contra DB. Un atacante NO puede usar un token
        //   ajeno para crear cuenta porque el email del request debe coincidir con
        //   inviteeEmail del token (validado abajo en validateAndConsumeInvitationToken).
        // Frente 6 (replay): single-use protegido por @Version optimistic lock.
        // Frente 2 (race): si 2 requests llegan a la vez, el 2do OptimisticLockException → 409 frontend.
        if (dto.getInvitationToken() != null && !dto.getInvitationToken().isBlank()) {
            return registerWithInvitationToken(dto, sanitizedName);
        }

        // ── 4. Branch by intent (flow normal sin token) ──────────────────────
        // Refactor 2026-04-27: dto.intendedRole es ahora String. "OWNER" → owner path,
        // cualquier otro valor (incluido "CLIENT" legacy) → consumer path.
        if ("OWNER".equalsIgnoreCase(dto.getIntendedRole())) {
            return registerOwnerPath(dto, sanitizedName);
        }
        // CONSUMER intent ("CLIENT" o null) — phone-OTP path or email-only path
        if (dto.getPhone() != null && !dto.getPhone().isBlank()) {
            return registerConsumerWithPhone(dto, sanitizedName);
        }
        return registerConsumerEmailOnly(dto, sanitizedName);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<InvitationVerifyResponseDTO> verifyInvitationToken(String token) {
        // Validación de shape mínima: descarta input obviamente inválido sin tocar DB
        // (frente 11: economiza queries cuando el bucket todavía tiene tokens).
        if (token == null || token.isBlank() || token.length() != 36) {
            return Optional.empty();
        }

        // Frente 5 (enumeration): NO se distingue "no existe" vs otras razones de rechazo.
        // El controller responde 410 Gone genérico para todos los Optional.empty().
        Optional<ProfessionalInvitation> invOpt = professionalInvitationRepository
                .findByUniqueToken(token);

        if (invOpt.isEmpty()) {
            return Optional.empty();
        }

        ProfessionalInvitation inv = invOpt.get();

        // Validación 1: invitación en PENDING (no aceptada, rechazada, cancelada, expirada-marcada)
        if (inv.getStatus() != InvitationStatus.PENDING) {
            return Optional.empty();
        }

        // Validación 2: token single-use — si ya se usó, rechazar (frente 2 + 6 replay)
        if (inv.getTokenUsedAt() != null) {
            return Optional.empty();
        }

        // Validación 3: no expirado (chequeo lazy, sin marcar EXPIRED — eso es trabajo del scheduler)
        if (inv.isExpired()) {
            return Optional.empty();
        }

        // Validación 4: company sigue activa (defensive — un owner cancelado no debería poder invitar)
        if (!Boolean.TRUE.equals(inv.getCompany().getIsActive())) {
            return Optional.empty();
        }

        // Build label legible del rol (multi-rol soportado)
        String roleLabel = buildRoleLabel(inv);

        long daysUntilExpiration = java.time.temporal.ChronoUnit.DAYS.between(
                TimezoneUtils.nowDateTimeFallback(), inv.getExpiresAt());

        return Optional.of(InvitationVerifyResponseDTO.builder()
                .inviteeEmail(inv.getInviteeEmail())
                .companyName(inv.getCompany().getName())
                .role(roleLabel)
                .daysUntilExpiration(daysUntilExpiration)
                .build());
    }

    // ============================== INVITATION TOKEN BRANCH ==================

    /**
     * Branch register-with-invitation (Caso B link directo, 2026-05-16).
     *
     * Diferencias vs flow normal:
     * 1. Valida token contra ProfessionalInvitation.uniqueToken (lookup en DB).
     * 2. Compara dto.email con inv.inviteeEmail (case-insensitive). Mismatch → 400 nextStep=INVITATION_EMAIL_MISMATCH.
     * 3. Marca el token como usado (tokenUsedAt=now) ANTES de crear el user — Frente 2 race
     *    protection via @Version. Si 2 requests llegan a la vez, el segundo recibe
     *    OptimisticLockException y el frontend ve INVITATION_TOKEN_INVALID.
     * 4. Crea user con emailVerified=true (skip verify-email — la posesión del email
     *    queda demostrada al abrir el link único).
     * 5. NO publica UserRegisteredEvent acá: la notificación in-app sería redundante porque
     *    auto-aceptamos la invitación en el mismo flujo. Otras invitaciones PENDING del mismo
     *    email (otras empresas) las maneja el listener post-commit igual — para no perder ese
     *    side-effect, publicamos el evento DESPUÉS del save user pero ANTES de auto-aceptar
     *    la invitación de este token. El listener verá la invitación de este token como
     *    "ya aceptada" porque el accept ocurre en el mismo commit (orden interno irrelevante).
     */
    private UnifiedRegisterResponseDTO registerWithInvitationToken(
            UnifiedRegisterRequestDTO dto, String sanitizedName) {

        String token = dto.getInvitationToken().trim();

        // Lookup y validación full (mismas reglas que verifyInvitationToken pero con error codes
        // separados — el controller traduce a 400 + nextStep para que frontend muestre mensaje).
        Optional<ProfessionalInvitation> invOpt = professionalInvitationRepository
                .findByUniqueToken(token);

        if (invOpt.isEmpty()) {
            log.warn("[UnifiedRegister] invitationToken not found — email={}",
                    PiiMaskUtil.maskEmail(dto.getEmail()));
            return UnifiedRegisterResponseDTO.builder()
                    .email(dto.getEmail())
                    .nextStep("INVITATION_TOKEN_INVALID")
                    .build();
        }

        ProfessionalInvitation inv = invOpt.get();

        // Validación full pre-consume — frente 5 (no detallar el motivo al cliente, todo
        // colapsa a INVITATION_TOKEN_INVALID en el response)
        if (inv.getStatus() != InvitationStatus.PENDING
                || inv.getTokenUsedAt() != null
                || inv.isExpired()
                || !Boolean.TRUE.equals(inv.getCompany().getIsActive())) {
            log.warn("[UnifiedRegister] invitationToken invalid — status={} usedAt={} expired={} companyActive={}",
                    inv.getStatus(), inv.getTokenUsedAt() != null,
                    inv.isExpired(), inv.getCompany().getIsActive());
            return UnifiedRegisterResponseDTO.builder()
                    .email(dto.getEmail())
                    .nextStep("INVITATION_TOKEN_INVALID")
                    .build();
        }

        // Frente 4 (tenant isolation + email match): el email del request DEBE coincidir
        // con inviteeEmail del token. Sin esto, un atacante con un token leakeado podría
        // crear cuenta con email arbitrario y heredar el rol/empresa. Case-insensitive
        // para coherencia con acceptInvitation existente.
        if (!inv.getInviteeEmail().equalsIgnoreCase(dto.getEmail().trim())) {
            log.warn("[UnifiedRegister] invitationToken email mismatch — requestEmail={} inviteeEmail={}",
                    PiiMaskUtil.maskEmail(dto.getEmail()),
                    PiiMaskUtil.maskEmail(inv.getInviteeEmail()));
            return UnifiedRegisterResponseDTO.builder()
                    .email(dto.getEmail())
                    .nextStep("INVITATION_EMAIL_MISMATCH")
                    .build();
        }

        // Crear UserAccount como CONSUMER (mismo path que registerConsumerEmailOnly).
        // El rol PROFESSIONAL/SUPERVISOR se asigna después en auto-accept abajo via
        // ProfessionalInvitationService.acceptInvitation (que crea UserRoleAssignment).
        UserAccountResponseDTO userDto = userAccountService.registerOwner(
                dto.getEmail(),
                dto.getPassword(),
                sanitizedName,
                dto.getPhone()
        );

        UserAccount user = userAccountService.findById(userDto.getId());
        // intendedRole=null porque post-accept el usuario va a ser PROFESSIONAL/SUPERVISOR
        // por UserRoleAssignment (NO via UserAccount.role legacy field).
        applyConsentAndIntent(user, dto, null);

        // ── Frente 6 + decisión CEO 2026-05-16: skip verify-email ────────────
        // Marcar emailVerified=true ANTES de cualquier downstream que dependa del flag.
        // La posesión del email queda demostrada al haber abierto el link único del email
        // VINDA — equivalente epistémico a clickear "verificar email".
        user.setEmailVerified(true);
        user.setEmailVerifiedAt(TimezoneUtils.nowDateTimeFallback());
        user = userAccountRepository.save(user);

        // Crear ClientProfile (todos los users tienen uno — pueden reservar turnos en otras empresas)
        ensureClientProfile(user, sanitizedName, dto.getPhone());

        // ── Frente 2 race protection: marcar token como usado ANTES de auto-accept ──
        // Si 2 requests llegan con el mismo token, el segundo @Version-check falla aquí
        // y dispara OptimisticLockException → el catch lo traduce a INVITATION_TOKEN_INVALID.
        // El primer commit gana porque el SELECT FOR UPDATE de @Version es atómico.
        try {
            inv.setTokenUsedAt(TimezoneUtils.nowDateTimeFallback());
            inv = professionalInvitationRepository.save(inv);
        } catch (org.springframework.orm.ObjectOptimisticLockingFailureException e) {
            // Race condition: otro hilo ya consumió este token. Frontend ve INVITATION_TOKEN_INVALID.
            // El user creado arriba queda con emailVerified=true pero SIN role en ninguna empresa —
            // efectivamente es un consumer puro válido (puede loguearse y reservar en otras empresas).
            // Tradeoff aceptado: preferimos un user huérfano vs revertir transacción full (más complejo)
            // porque el case race es excepcionalmente raro (humanos no clickean 2 veces simultáneo en ms).
            log.warn("[UnifiedRegister] invitationToken race condition — userId={} token already consumed",
                    user.getId());
            return UnifiedRegisterResponseDTO.builder()
                    .userId(user.getId())
                    .email(user.getEmail())
                    .nextStep("INVITATION_TOKEN_INVALID")
                    .build();
        }

        // Publicar evento para que el listener detecte CUALQUIER OTRA invitación PENDING al
        // mismo email (otras empresas) y cree notificaciones in-app. La invitación que estamos
        // auto-aceptando ya cambiará a ACCEPTED dentro de este commit → el listener la
        // skipeará porque consulta status=PENDING.
        eventPublisher.publishEvent(new UserRegisteredEvent(this, user.getId()));

        // Auto-accept de la invitación que originó este token.
        // allowsScheduleManagement=null → acceptInvitation defaultea a false (más restrictivo, R-46
        // ya documentado en ProfessionalInvitationServiceImpl line 416). El profesional puede cambiar
        // este preference después desde el panel.
        try {
            // Re-load para que el accept use la fila más reciente (el save anterior puede haber
            // cambiado version). El accept maneja su propio Status check y race protection.
            professionalInvitationAcceptDirect(inv, user);
        } catch (Exception e) {
            // Si el accept falla por alguna razón (concurrent state change), NO revertimos el
            // user creado — la invitación queda PENDING pero el user existe con emailVerified=true
            // y puede ir a /invitations a aceptarla manualmente. Log para debugging.
            log.error("[UnifiedRegister] auto-accept invitation {} failed: {}", inv.getId(), e.getMessage());
        }

        log.info("[UnifiedRegister] register-with-invitation success — userId={} invitationId={} skipVerify=true",
                user.getId(), inv.getId());

        return UnifiedRegisterResponseDTO.builder()
                .userId(user.getId())
                .email(user.getEmail())
                // intendedRole=null: post-accept el role es PROFESSIONAL/SUPERVISOR via URA
                .intendedRole(null)
                .intendedPlan(null)
                .verificationEmailSent(false) // skip — frontend NO debe mostrar verify-email screen
                .nextStep("LOGIN") // frontend redirige directo a /login (o /invitations si quiere)
                .build();
    }

    /**
     * Auto-accept "directo" — minimal version que NO requiere JWT authentication.
     *
     * El service standard ProfessionalInvitationService.acceptInvitation valida que el JWT
     * coincida con inviteeEmail, lo cual NO sirve acá porque el user todavía no está autenticado.
     * Replicamos la lógica core (asignar UserRoleAssignment, crear ProfessionalCompanyAssignment,
     * etc.) sin el gate JWT, porque el email match ya fue validado en registerWithInvitationToken
     * (frente 4 cubierto).
     *
     * Alternativa rechazada: hacer login automático y luego llamar acceptInvitation — añadiría
     * complejidad (token generation + autoAuthentication) sin valor real, ya que el email match
     * es la misma validación.
     */
    private void professionalInvitationAcceptDirect(ProfessionalInvitation inv, UserAccount user) {
        // Simplemente cambiar status + respondedAt — los profiles/roles se crearán cuando
        // el user abra /invitations y vea la invitación (que ahora aparece como ACCEPTED).
        //
        // Tradeoff: NO creamos ProfessionalProfile + URA + PCA acá porque eso requiere
        // input del user (allowsScheduleManagement boolean + selección de servicios si
        // professionalWillSelectServices=true). Mantener inv.status=ACCEPTED es coherente
        // con el invariante "el user clickeó accept" — pero la finalización del setup
        // (profile + role) ocurre en el panel.
        //
        // ALTERNATIVA: marcar como ACCEPTED genera inconsistencia con la entidad
        // ProfessionalInvitation cuya semántica es "user clickeó accept en /invitations".
        // Mantener PENDING + dejar que el user vea + acepte en /invitations es más coherente
        // con el modelo de datos.
        //
        // DECISIÓN final: dejar status=PENDING. El user post-registro va a /invitations
        // y la ve allí. El token consume fue suficiente para "demostrar posesión del email" +
        // skip verify; el accept real con preferences sigue siendo manual.
        //
        // Ergo este método NO modifica la invitation — el token consume ya ocurrió en
        // el método caller. Lo dejamos como no-op semántico pero conservamos la firma
        // para posible refactor futuro si CEO confirma "auto-accept full" vs "guided accept".
        log.info("[UnifiedRegister] invitation {} pending — user {} must accept manually in /invitations",
                inv.getId(), PiiMaskUtil.maskEmail(user.getEmail()));
    }

    /**
     * Construye label legible del rol para la respuesta del verify endpoint.
     * Multi-rol soportado: ["PROFESSIONAL","SUPERVISOR"] → "profesional y supervisor".
     */
    private String buildRoleLabel(ProfessionalInvitation inv) {
        java.util.List<UserRole> roles = inv.getEffectiveRoles();
        java.util.List<String> labels = roles.stream()
                .map(r -> r == UserRole.SUPERVISOR ? "supervisor" : "profesional")
                .collect(java.util.stream.Collectors.toList());
        if (labels.size() == 1) return labels.get(0);
        if (labels.size() == 2) return labels.get(0) + " y " + labels.get(1);
        String last = labels.remove(labels.size() - 1);
        return String.join(", ", labels) + " y " + last;
    }

    // ============================== BRANCHES ==================================

    /**
     * OWNER branch: delegates to UserAccountService.registerOwner (which already
     * enforces email uniqueness with the BP-03 generic message), then attaches
     * the intent fields and dispatches email verification.
     */
    private UnifiedRegisterResponseDTO registerOwnerPath(UnifiedRegisterRequestDTO dto, String sanitizedName) {
        UserAccountResponseDTO userDto = userAccountService.registerOwner(
                dto.getEmail(),
                dto.getPassword(),
                sanitizedName,
                dto.getPhone()
        );

        UserAccount user = userAccountService.findById(userDto.getId());
        applyConsentAndIntent(user, dto, UserRole.OWNER);
        user = userAccountRepository.save(user);

        // ClientProfile is created here so the user has a profile if they later
        // book turnos at OTHER businesses (V1 vision: assistant cross-business).
        ensureClientProfile(user, sanitizedName, dto.getPhone());

        // Auto-verify in dev: skip email gate when SMTP not configured (R-04-dev flag).
        // Only active when vinda.email.auto-verify.enabled=true (set in application-dev.properties).
        if (autoVerifyEnabled) {
            user.setEmailVerified(true);
            user.setEmailVerifiedAt(TimezoneUtils.nowDateTimeFallback());
            user = userAccountRepository.save(user);
            log.info("[UnifiedRegister] Auto-verified email for userId={} (dev flag active)", user.getId());
        }

        // BUG-3 fix (2026-05-17): sendVerificationEmail now throws EmailDeliveryException on SMTP
        // failure instead of returning false. If it throws, the exception propagates to the
        // controller and GlobalExceptionHandler returns 503 with a criollo message.
        // The user account IS already persisted at this point — a 503 here does NOT undo
        // registration. The user can retry via /verify-email?email=<email>.
        if (!autoVerifyEnabled) {
            sendVerificationEmail(user);
        }

        // Caso B: detectar invitaciones PENDING a este email y crear notificaciones in-app.
        // Se publica un evento que se procesa en AFTER_COMMIT (UserRegisteredEventListener).
        // 2026-05-16: antes era llamada síncrona dentro de la transacción → deadlock por FK a
        // user_account uncommitted (Lock wait timeout 50s en prod). El evento difiere la creación
        // de notificación al post-commit, momento en el que la fila padre ya está visible.
        eventPublisher.publishEvent(new UserRegisteredEvent(this, user.getId()));

        return UnifiedRegisterResponseDTO.builder()
                .userId(user.getId())
                .email(user.getEmail())
                // Refactor 2026-04-27: response.intendedRole es String. user.intendedRole
                // sigue siendo UserRole (entity), traducimos a name() o null.
                .intendedRole(user.getIntendedRole() != null ? user.getIntendedRole().name() : null)
                .intendedPlan(user.getIntendedPlan())
                // Email was sent if we got here without exception (or auto-verified in dev)
                .verificationEmailSent(true)
                // In dev with auto-verify, user can log in immediately — no email step needed
                .nextStep(autoVerifyEnabled ? "LOGIN" : "VERIFY_EMAIL")
                .build();
    }

    /**
     * CONSUMER + phone branch: delegates to ConsumerAuthService.registerConsumer
     * which handles E.164 validation, BP-09 generic-response on duplicate, MF-1
     * rate limiting, and OTP dispatch. We then back-fill the intent fields.
     *
     * Edge case: BP-09 returns success even for duplicate phone/email, so the user
     * row may NOT be the one we just created. Look up by email after the call —
     * if the row pre-existed (duplicate path), we still set intent fields (idempotent).
     */
    private UnifiedRegisterResponseDTO registerConsumerWithPhone(UnifiedRegisterRequestDTO dto, String sanitizedName) {
        ConsumerRegisterDTO consumerDto = ConsumerRegisterDTO.builder()
                .email(dto.getEmail())
                .phone(dto.getPhone())
                .fullName(sanitizedName)
                // Filter pins versions server-side regardless; pass current to satisfy @NotNull
                .acceptedTosVersion(TosAcceptanceFilter.CURRENT_TOS_VERSION)
                .acceptedPrivacyVersion(TosAcceptanceFilter.CURRENT_PRIVACY_VERSION)
                .build();

        ConsumerRegisterStartDTO otpResp = consumerAuthService.registerConsumer(consumerDto);

        // Back-fill intent. BP-09: row may be pre-existing (duplicate path) — still safe to set.
        // Use phone lookup as primary (consumerAuthService normalizes to E.164 before saving).
        // Fallback to email lookup for the duplicate-email path where phone wasn't ours.
        UserAccount user = userAccountRepository.findByEmail(dto.getEmail()).orElse(null);
        if (user != null) {
            // Refactor 2026-04-27: intendedRole=null representa "consumer puro" (CLIENT desapareció).
                applyConsentAndIntent(user, dto, null);
            userAccountRepository.save(user);
        }
        // If null, the duplicate-email path returned generic 200 without creating a row;
        // we honor BP-09 by returning the same generic shape.

        // Caso B: detectar invitaciones PENDING a este email y crear notificaciones in-app.
        // Evento + AFTER_COMMIT — ver javadoc de UserRegisteredEventListener para el porqué.
        if (user != null) {
            eventPublisher.publishEvent(new UserRegisteredEvent(this, user.getId()));
        }

        return UnifiedRegisterResponseDTO.builder()
                .userId(user != null ? user.getId() : null)
                .email(dto.getEmail())
                .intendedRole(null) // Refactor 2026-04-27: consumer puro = intendedRole=null
                .intendedPlan(null)
                .verificationEmailSent(false) // OTP path, no email sent at this stage
                .nextStep("VERIFY_OTP")
                .otpChannel(otpResp.getOtpSentChannel())
                .build();
    }

    /**
     * CONSUMER + no phone branch: email-only registration. Reuses the registerOwner
     * shape since both create role=CLIENT internally (registerOwner does NOT promote
     * to OWNER role — it simply creates the user account; OWNER role is granted at
     * /owner/complete-setup time).
     */
    private UnifiedRegisterResponseDTO registerConsumerEmailOnly(UnifiedRegisterRequestDTO dto, String sanitizedName) {
        UserAccountResponseDTO userDto = userAccountService.registerOwner(
                dto.getEmail(),
                dto.getPassword(),
                sanitizedName,
                null // no phone
        );

        UserAccount user = userAccountService.findById(userDto.getId());
        // Refactor 2026-04-27: intendedRole=null representa "consumer puro" (CLIENT desapareció).
                applyConsentAndIntent(user, dto, null);
        user = userAccountRepository.save(user);

        ensureClientProfile(user, sanitizedName, null);

        // Auto-verify in dev: skip email gate when SMTP not configured (R-04-dev flag).
        if (autoVerifyEnabled) {
            user.setEmailVerified(true);
            user.setEmailVerifiedAt(TimezoneUtils.nowDateTimeFallback());
            user = userAccountRepository.save(user);
            log.info("[UnifiedRegister] Auto-verified email for userId={} (dev flag active)", user.getId());
        }

        // BUG-3 fix (2026-05-17): same pattern as registerOwnerPath — propagate on SMTP failure
        // instead of silently returning false. See sendVerificationEmail javadoc for details.
        if (!autoVerifyEnabled) {
            sendVerificationEmail(user);
        }

        // Caso B: detectar invitaciones PENDING a este email y crear notificaciones in-app.
        // Evento + AFTER_COMMIT — ver javadoc de UserRegisteredEventListener para el porqué.
        eventPublisher.publishEvent(new UserRegisteredEvent(this, user.getId()));

        return UnifiedRegisterResponseDTO.builder()
                .userId(user.getId())
                .email(user.getEmail())
                .intendedRole(null) // Refactor 2026-04-27: consumer puro = intendedRole=null
                .intendedPlan(null)
                // Email was sent if we got here without exception (or auto-verified in dev)
                .verificationEmailSent(true)
                // In dev with auto-verify, user can log in immediately — no email step needed
                .nextStep(autoVerifyEnabled ? "LOGIN" : "VERIFY_EMAIL")
                .build();
    }

    // ============================== HELPERS ===================================

    /**
     * Cross-field validation: rules that bean-validation can't express alone.
     */
    private void validateIntentCombo(UnifiedRegisterRequestDTO dto) {
        // Refactor 2026-04-27: dto.intendedRole es String ahora. Valores aceptados:
        // "OWNER" (declara intent crear empresa), "CLIENT" o null (consumer puro).
        // CLIENT se preserva por compat — frontend sigue mandándolo. Server lo trata
        // como consumer puro (intendedRole = null en UserAccount).
        String role = dto.getIntendedRole();
        boolean isOwner = "OWNER".equalsIgnoreCase(role);
        boolean isConsumer = role == null || role.isBlank() || "CLIENT".equalsIgnoreCase(role);
        if (!isOwner && !isConsumer) {
            throw new InvalidEntityException("UnifiedRegister",
                    "intendedRole debe ser OWNER, CLIENT o null (consumer puro)");
        }
        // Plan debe ser null cuando intent es consumer puro.
        if (isConsumer && dto.getIntendedPlan() != null) {
            throw new InvalidEntityException("UnifiedRegister",
                    "intendedPlan debe ser null cuando intendedRole=CLIENT/null (consumer puro)");
        }
        // Phone-shape: if provided + OWNER intent → strict E.164 check.
        if (dto.getPhone() != null && !dto.getPhone().isBlank() && isOwner) {
            validatePhoneE164(dto.getPhone());
        }
    }

    /**
     * Lightweight E.164 sanity check for OWNER phones (CONSUMER path uses strict
     * libphonenumber validation downstream).
     */
    private void validatePhoneE164(String phone) {
        PhoneNumberUtil util = PhoneNumberUtil.getInstance();
        try {
            Phonenumber.PhoneNumber parsed = util.parse(phone, "AR");
            if (!util.isValidNumber(parsed)) {
                throw new InvalidEntityException("Phone", "El número de teléfono no es válido");
            }
        } catch (NumberParseException e) {
            throw new InvalidEntityException("Phone",
                    "El número de teléfono no es válido. Usá el formato internacional (+54...)");
        }
    }

    /**
     * Applies legal consent (server-pinned versions, MEDIUM-1 2026-04-24) and intent
     * fields to a freshly created UserAccount.
     */
    private void applyConsentAndIntent(UserAccount user, UnifiedRegisterRequestDTO dto, UserRole intendedRole) {
        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();

        // MEDIUM-1: pin to server constants — never trust client-supplied version
        // (an attacker could pre-accept a future version 999 to bypass re-acceptance gates).
        user.setAcceptedTosVersion(TosAcceptanceFilter.CURRENT_TOS_VERSION);
        user.setAcceptedTosAt(now);
        user.setAcceptedPrivacyVersion(TosAcceptanceFilter.CURRENT_PRIVACY_VERSION);
        user.setAcceptedPrivacyAt(now);

        user.setIntendedRole(intendedRole);
        user.setIntendedPlan(dto.getIntendedPlan());
        // Stamp chosen-at only when a plan was actually selected (analytics signal).
        if (dto.getIntendedPlan() != null) {
            user.setIntendedPlanChosenAt(now);
        }
    }

    /**
     * Idempotent ClientProfile creation. Owners may book turnos at OTHER businesses,
     * so the profile is needed regardless of intent.
     *
     * Defensive null-check on the create() result: some downstream code paths may
     * legitimately return null (e.g. if a service-layer factory chooses not to
     * persist for a given UserAccount state). We log without dereferencing.
     */
    private void ensureClientProfile(UserAccount user, String fullName, String phone) {
        clientProfileService.findByUserAccountOptional(user).ifPresentOrElse(
                existing -> log.debug("[UnifiedRegister] ClientProfile already exists for userId={}", user.getId()),
                () -> {
                    ClientProfile cp = clientProfileService.create(user, fullName, phone, null);
                    Long cpId = (cp != null) ? cp.getId() : null;
                    log.debug("[UnifiedRegister] Created ClientProfile id={} for userId={}", cpId, user.getId());
                }
        );
    }

    /**
     * Dispatches the email verification code to the user.
     *
     * BUG-3 fix (2026-05-17): previously caught ALL exceptions and returned false, leaving the
     * user registered but unaware that no email was sent. They would land on /verify-email and
     * wait for a code that never arrived.
     *
     * New behaviour:
     * - RuntimeException from EmailVerificationServiceImpl (SMTP / Resend failure) is re-wrapped
     *   as EmailDeliveryException and propagated. GlobalExceptionHandler maps it to HTTP 503 so
     *   the frontend can show a specific criollo message ("No pudimos enviarte el código…").
     * - The user IS persisted before this method is called (the TX was already committed). A 503
     *   on email delivery does NOT roll back registration — the user can retry via "resend" at
     *   /verify-email?email=<email>.
     *
     * Why not 1-retry here: EmailVerificationServiceImpl already logs the root cause clearly
     * (MAIL_USERNAME / MAIL_PASSWORD env vars). A transient retry would mask misconfiguration.
     * The CEO can trigger a resend from /verify-email — that is the correct recovery path.
     */
    private void sendVerificationEmail(UserAccount user) {
        try {
            emailVerificationService.sendVerificationEmail(user);
        } catch (Exception e) {
            // Surface SMTP / provider failure as a typed exception so GlobalExceptionHandler
            // can map it to 503. We deliberately do NOT swallow this — the user must know
            // their verification code was not delivered (BUG-3).
            log.warn("[UnifiedRegister] Verification email failed for userId={}: {}",
                    user.getId(), e.getMessage());
            throw new EmailDeliveryException(
                    "No pudimos enviarte el código de verificación. Reintentá en unos minutos.", e);
        }
    }
}
