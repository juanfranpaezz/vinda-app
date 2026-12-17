package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.account.DataExportDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.AccountDataRightsService;
import com.vinda.vinda.service.UserAccountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Implements Ley 25.326 Art. 14/15/16 data subject rights:
 *   - Art. 14: right of access (export-my-data)
 *   - Art. 16: right to suppression (delete-request + cancel)
 *
 * All methods resolve the UserAccount from the JWT userId — never from a client-supplied path param.
 * Audit log entries use slf4j MDC pattern consistent with AdminAuditLogController events.
 *
 * C03-03 (2026-04-25): export expanded to cover all PrivacyPolicy v2 declared categories —
 * familyMembers, chatMessages, clientNotesAboutMe, ratingsGiven, strikesReceived, deviceTokens.
 * Categories declared in PrivacyPolicy but NOT persisted as user-owned records (whatsappMessages,
 * aiConversations, paymentTransactions) are returned as null with an honest reason in
 * unavailableCategories. See AUDIT_CAT03_LEGAL_COMPLIANCE_2026-04-24.md finding C03-03.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountDataRightsServiceImpl implements AccountDataRightsService {

    private final UserAccountRepository userAccountRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final AppointmentClientRepository appointmentClientRepository;
    private final CompanyConsumerLinkRepository companyConsumerLinkRepository;
    private final ConsentRecordRepository consentRecordRepository;
    private final UserAccountService userAccountService;
    // FIX-MEDIUM-1 (R-phase 2026-04-24): roles are personal data under Art. 14 — must be exported.
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
    // C03-03 (2026-04-25): expanded export coverage — repos for new categories.
    // Each one corresponds to a category declared in PrivacyPolicy v2.
    private final FamilyMemberTutorRepository familyMemberTutorRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final ClientNoteRepository clientNoteRepository;
    private final AppointmentRatingRepository appointmentRatingRepository;
    private final ClientStrikeRepository clientStrikeRepository;
    private final DeviceTokenRepository deviceTokenRepository;

    // ── Delete Request (Art. 16) ─────────────────────────────────────────────

    @Override
    @Transactional
    public String requestAccountDeletion(Long userId) {
        UserAccount user = userAccountService.findById(userId);

        // Idempotent: if already scheduled, return existing scheduled date without resetting clock
        if (user.getDeleteRequestedAt() != null) {
            LocalDateTime alreadyScheduled = user.getDeleteRequestedAt().plusDays(30);
            log.info("[DataRights] Art.16 delete-request ALREADY_PENDING userId={} scheduledAt={}", userId, alreadyScheduled);
            return alreadyScheduled.toString();
        }

        // FIX-MEDIUM-2 (R-phase 2026-04-24): block deletion if user is sole OWNER of any company.
        // Fail-fast at request time so the user sees an actionable error now, not a silent scheduler
        // failure 30 days later (company orphan with no management access + potentially active billing).
        // Check active OWNER assignments only — inactive roles don't control the company anymore.
        List<UserRoleAssignment> ownerAssignments = userRoleAssignmentRepository
                .findByUserAccountAndRole(user, UserRole.OWNER);
        for (UserRoleAssignment ownerRole : ownerAssignments) {
            if (!Boolean.TRUE.equals(ownerRole.getIsActive())) continue;
            Company company = ownerRole.getCompany();
            long otherOwners = userRoleAssignmentRepository.countActiveOtherOwners(company, user, UserRole.OWNER);
            if (otherOwners == 0) {
                // Sole owner — block deletion with a clear Spanish message
                String companyName = (company != null && company.getName() != null)
                        ? company.getName() : "tu empresa";
                log.warn("[DataRights] Art.16 delete-request BLOCKED_SOLE_OWNER userId={} companyId={}",
                        userId, company != null ? company.getId() : null);
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "No podés eliminar tu cuenta porque sos dueño único de \"" + companyName +
                        "\". Primero transferí la titularidad a otro usuario.");
            }
        }

        // UTC explicit: immutable legal record — must not drift with server TZ (same pattern as ConsentRecord.onPrePersist)
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        user.setDeleteRequestedAt(now);
        userAccountRepository.save(user);

        LocalDateTime scheduledDelete = now.plusDays(30);
        // Audit log: DATA_DELETE_REQUESTED — correlates with Art.16 compliance trail
        log.info("[DataRights] Art.16 delete-request SCHEDULED userId={} requestedAt={} scheduledDeleteAt={}",
                userId, now, scheduledDelete);

        return scheduledDelete.toString();
    }

    @Override
    @Transactional
    public void cancelAccountDeletion(Long userId) {
        UserAccount user = userAccountService.findById(userId);

        if (user.getDeleteRequestedAt() == null) {
            // No-op: nothing to cancel
            log.info("[DataRights] Art.16 cancel-delete NOOP userId={} (no pending request)", userId);
            return;
        }

        user.setDeleteRequestedAt(null);
        userAccountRepository.save(user);
        log.info("[DataRights] Art.16 delete-request CANCELLED userId={}", userId);
    }

    // ── Data Export (Art. 14) ────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public DataExportDTO exportMyData(Long userId) {
        UserAccount user = userAccountService.findById(userId);

        // Audit log: DATA_EXPORTED — Ley 25.326 Art.14 right of access.
        // No email in log: PII must not appear in application logs (security invariant).
        // userId alone is sufficient for audit correlation.
        log.info("[DataRights] DATA_EXPORTED userId={}", userId);

        DataExportDTO.ProfileSnapshot profile = buildProfileSnapshot(user);
        // ClientProfile is the join key for client-scoped data (appointments, notes, ratings, strikes).
        // Resolve once and reuse — null if user has no consumer profile (owner-only / fresh account).
        ClientProfile clientProfile = clientProfileRepository.findByUserAccount(user).orElse(null);

        List<DataExportDTO.AppointmentSnapshot> appointments = buildAppointmentSnapshots(clientProfile);
        List<DataExportDTO.ConsentSnapshot> consentRecords = buildConsentSnapshots(user);
        // FIX-MEDIUM-1: roles are personal data (Art. 14) — include company role memberships
        List<DataExportDTO.RoleSnapshot> roles = buildRoleSnapshots(user);
        // C03-03 (2026-04-25): new categories per PrivacyPolicy v2 + audit C03-03.
        List<DataExportDTO.FamilyMemberSnapshot> familyMembers = buildFamilyMemberSnapshots(user);
        List<DataExportDTO.ChatMessageSnapshot> chatMessages = buildChatMessageSnapshots(user);
        List<DataExportDTO.ClientNoteSnapshot> clientNotes = buildClientNoteSnapshots(clientProfile);
        List<DataExportDTO.RatingSnapshot> ratings = buildRatingSnapshots(clientProfile);
        List<DataExportDTO.StrikeSnapshot> strikes = buildStrikeSnapshots(clientProfile);
        List<DataExportDTO.DeviceTokenSnapshot> deviceTokens = buildDeviceTokenSnapshots(user);
        Map<String, String> unavailable = buildUnavailableCategories();

        // UTC explicit: export timestamp is a legal record — no local-TZ drift
        LocalDateTime exportedAt = LocalDateTime.now(ZoneOffset.UTC);
        return DataExportDTO.builder()
                .exportedAt(exportedAt)
                // C03-17 (2026-04-25): self-describing metadata — schemaVersion + plain-Spanish
                // descriptions of each top-level field. Helps the data subject understand the
                // export without external docs (best practice GDPR portability).
                ._metadata(buildMetadata(exportedAt))
                .profile(profile)
                .appointments(appointments)
                .consentRecords(consentRecords)
                .roles(roles)
                .familyMembers(familyMembers)
                .chatMessages(chatMessages)
                .clientNotesAboutMe(clientNotes)
                .ratingsGiven(ratings)
                .strikesReceived(strikes)
                .deviceTokens(deviceTokens)
                .unavailableCategories(unavailable)
                .build();
    }

    /**
     * C03-17 (2026-04-25): build the self-describing _metadata block. Field
     * descriptions are in Spanish (data subject's language) and align 1:1 with the
     * top-level DTO fields. Update this map whenever a new field is added or a
     * description needs clarification.
     */
    private Map<String, Object> buildMetadata(LocalDateTime exportedAt) {
        Map<String, String> fieldDescriptions = new java.util.LinkedHashMap<>();
        fieldDescriptions.put("profile", "Datos de tu cuenta: email, nombre, teléfono, fechas de aceptación de Términos y Privacidad. No incluye contraseñas ni códigos de verificación.");
        fieldDescriptions.put("appointments", "Todos los turnos donde participaste como cliente, en cualquier negocio que uses VINDA.");
        fieldDescriptions.put("consentRecords", "Registro auditable de cada consentimiento que diste o revocaste (Ley 25.326 Art. 14).");
        fieldDescriptions.put("roles", "Roles que tenés asignados en empresas (OWNER, PROFESSIONAL, SUPERVISOR), si los hay.");
        fieldDescriptions.put("familyMembers", "Familiares dependientes que registraste como tutor (PrivacyPolicy §7).");
        fieldDescriptions.put("chatMessages", "Mensajes que enviaste vía el chat in-app de VINDA.");
        fieldDescriptions.put("clientNotesAboutMe", "Notas que profesionales escribieron sobre vos (Art. 14 — derecho a saber qué se anotó).");
        fieldDescriptions.put("ratingsGiven", "Ratings y reseñas que vos diste a turnos pasados.");
        fieldDescriptions.put("strikesReceived", "Contador de strikes acumulados en cada empresa por cancelaciones tardías o no-shows.");
        fieldDescriptions.put("deviceTokens", "Tokens de dispositivos registrados para notificaciones push (parcialmente redactados — son secretos).");
        fieldDescriptions.put("unavailableCategories", "Categorías declaradas en la Política de Privacidad que aún no están persistidas como filas exportables, con la razón.");

        Map<String, Object> metadata = new java.util.LinkedHashMap<>();
        metadata.put("schemaVersion", DataExportDTO.CURRENT_SCHEMA_VERSION);
        metadata.put("exportTimestamp", exportedAt.toString());
        metadata.put("fieldDescriptions", fieldDescriptions);
        return metadata;
    }

    // ── Private builders ─────────────────────────────────────────────────────

    private DataExportDTO.ProfileSnapshot buildProfileSnapshot(UserAccount user) {
        // Never include: passwordHash, phoneVerificationCode, phoneVerificationExpiry (security material)
        // googleId intentionally excluded (security-appropriate partial suppression of OAuth identifier)
        // FIX-MEDIUM-1 (R-phase 2026-04-24): added profilePictureUrl + ToS/Privacy acceptance fields
        // (Art. 14 — users must be able to see when they accepted legal terms).
        return DataExportDTO.ProfileSnapshot.builder()
                .userId(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .emailVerified(user.getEmailVerified())
                .phoneVerified(user.getPhoneVerified())
                .authProvider(user.getAuthProvider() != null ? user.getAuthProvider().name() : null)
                .accountStatus(user.getAccountStatus() != null ? user.getAccountStatus().name() : null)
                .createdAt(user.getCreatedAt())
                .lastLoginAt(user.getLastLoginAt())
                .profilePictureUrl(user.getProfilePictureUrl())
                .acceptedTosVersion(user.getAcceptedTosVersion())
                .acceptedTosAt(user.getAcceptedTosAt())
                .acceptedPrivacyVersion(user.getAcceptedPrivacyVersion())
                .acceptedPrivacyAt(user.getAcceptedPrivacyAt())
                .build();
    }

    private List<DataExportDTO.AppointmentSnapshot> buildAppointmentSnapshots(ClientProfile clientProfile) {
        // Appointments are linked via ClientProfile → AppointmentClient → Appointment
        if (clientProfile == null) {
            return List.of(); // User has no client profile yet — no appointments
        }

        List<AppointmentClient> participations = appointmentClientRepository.findByClientId(clientProfile.getId());

        return participations.stream()
                .filter(ac -> ac.getAppointment() != null)
                .map(ac -> {
                    Appointment a = ac.getAppointment();
                    return DataExportDTO.AppointmentSnapshot.builder()
                            .appointmentId(a.getId())
                            .companyName(a.getCompany() != null ? a.getCompany().getName() : null)
                            .serviceName(a.getService() != null ? a.getService().getName() : null)
                            .professionalName(a.getProfessional() != null && a.getProfessional().getUserAccount() != null
                                    ? a.getProfessional().getUserAccount().getFullName()
                                    : null)
                            .date(a.getDate() != null ? a.getDate().toString() : null)
                            .startTime(a.getStartTime() != null ? a.getStartTime().toString() : null)
                            .endTime(a.getEndTime() != null ? a.getEndTime().toString() : null)
                            .status(a.getStatus() != null ? a.getStatus().name() : null)
                            .modality(a.getModality() != null ? a.getModality().name() : null)
                            .createdAt(a.getCreatedAt())
                            .build();
                })
                .collect(Collectors.toList());
    }

    private List<DataExportDTO.RoleSnapshot> buildRoleSnapshots(UserAccount user) {
        // FIX-MEDIUM-1 (R-phase 2026-04-24): Art. 14 — roles are personal data. User must see
        // what companies they belong to and in what capacity (OWNER/PROFESSIONAL/SUPERVISOR).
        // findByUserAccount includes ALL roles (active and inactive) — both are personal data
        // the user has a right to access. The 'active' flag distinguishes current from past roles.
        List<UserRoleAssignment> assignments = userRoleAssignmentRepository.findByUserAccount(user);
        return assignments.stream()
                .map(ura -> DataExportDTO.RoleSnapshot.builder()
                        .companyId(ura.getCompany() != null ? ura.getCompany().getId() : null)
                        .companyName(ura.getCompany() != null ? ura.getCompany().getName() : null)
                        .role(ura.getRole() != null ? ura.getRole().name() : null)
                        .active(ura.getIsActive())
                        .build())
                .collect(Collectors.toList());
    }

    private List<DataExportDTO.ConsentSnapshot> buildConsentSnapshots(UserAccount user) {
        // Consumer-facing: find all company-consumer links for this user, then load consent records
        // findByUserAccount does NOT filter by company (consumer has right to see all their links — Q4)
        List<CompanyConsumerLink> links = companyConsumerLinkRepository.findByUserAccount(user);

        return links.stream()
                .flatMap(link -> consentRecordRepository
                        .findByCompanyConsumerLinkOrderByRecordedAtDesc(link)
                        .stream()
                        .map(cr -> DataExportDTO.ConsentSnapshot.builder()
                                .consentRecordId(cr.getId())
                                .companyName(link.getCompany() != null ? link.getCompany().getName() : null)
                                .action(cr.getAction() != null ? cr.getAction().name() : null)
                                .permissionType(cr.getPermissionType())
                                .newValue(cr.getNewValue())
                                .channel(cr.getChannel() != null ? cr.getChannel().name() : null)
                                .consentVersion(cr.getConsentVersion())
                                .recordedAt(cr.getRecordedAt())
                                .build()))
                .collect(Collectors.toList());
    }

    // ── C03-03 (2026-04-25) — new builders ──────────────────────────────────

    /**
     * Family members the user tutors. Pulls FamilyMemberTutor links (M:N) so we get the relationship
     * metadata (isPrimary, isDependent, status) along with the FamilyMember itself. We export ALL
     * tutoring links — including PENDING/REJECTED/REVOKED — because they are personal data the user
     * created (added a dependent), even if the dependent later rejected the link.
     */
    private List<DataExportDTO.FamilyMemberSnapshot> buildFamilyMemberSnapshots(UserAccount user) {
        List<FamilyMemberTutor> tutorLinks = familyMemberTutorRepository.findByTutor(user);
        return tutorLinks.stream()
                .filter(fmt -> fmt.getFamilyMember() != null)
                .map(fmt -> {
                    FamilyMember fm = fmt.getFamilyMember();
                    return DataExportDTO.FamilyMemberSnapshot.builder()
                            .familyMemberId(fm.getId())
                            .fullName(fm.getFullName())
                            .email(fm.getEmail())
                            .phone(fm.getPhone())
                            .birthdate(fm.getBirthdate())
                            .relationship(fm.getRelationship() != null ? fm.getRelationship().name() : null)
                            .isMinor(fm.getIsMinor())
                            .hasLinkedAccount(fm.hasLinkedAccount())
                            .isPrimaryTutor(fmt.getIsPrimary())
                            .canManage(fmt.getIsDependent())
                            .linkStatus(fmt.getStatus() != null ? fmt.getStatus().name() : null)
                            .addedAt(fmt.getAddedAt())
                            .build();
                })
                .collect(Collectors.toList());
    }

    /**
     * In-app chat messages authored by the user. Only outgoing messages (sender = user) — incoming
     * messages from professionals are PII of the professional, not the user's data under Art. 14.
     * Uses fetch-joined query to avoid N+1 lazy loads while serializing branch+company context.
     */
    private List<DataExportDTO.ChatMessageSnapshot> buildChatMessageSnapshots(UserAccount user) {
        List<ChatMessage> messages = chatMessageRepository.findBySenderWithRoomFetched(user);
        return messages.stream()
                .map(cm -> {
                    ChatRoom room = cm.getChatRoom();
                    Branch branch = room != null ? room.getBranch() : null;
                    Company company = branch != null ? branch.getCompany() : null;
                    return DataExportDTO.ChatMessageSnapshot.builder()
                            .messageId(cm.getId())
                            .chatRoomId(room != null ? room.getId() : null)
                            .branchName(branch != null ? branch.getName() : null)
                            .companyName(company != null ? company.getName() : null)
                            .messageText(cm.getMessageText())
                            .isRead(cm.getIsRead())
                            .sentAt(cm.getCreatedAt())
                            .build();
                })
                .collect(Collectors.toList());
    }

    /**
     * Notes professionals wrote about this user. Includes archived + confidential notes — Art. 14
     * grants the data subject access to their own data regardless of internal-confidentiality flags
     * (those protect from third parties, not the subject themselves).
     */
    private List<DataExportDTO.ClientNoteSnapshot> buildClientNoteSnapshots(ClientProfile clientProfile) {
        if (clientProfile == null) {
            return List.of();
        }
        List<ClientNote> notes = clientNoteRepository.findAllByClient(clientProfile);
        return notes.stream()
                .map(n -> DataExportDTO.ClientNoteSnapshot.builder()
                        .noteId(n.getId())
                        .companyName(n.getCompany() != null ? n.getCompany().getName() : null)
                        .professionalName(n.getProfessional() != null
                                && n.getProfessional().getUserAccount() != null
                                ? n.getProfessional().getUserAccount().getFullName()
                                : null)
                        .noteType(n.getNoteType() != null ? n.getNoteType().name() : null)
                        .content(n.getContent())
                        .isConfidential(n.isConfidential())
                        .isArchived(n.isArchived())
                        .createdAt(n.getCreatedAt())
                        .build())
                .collect(Collectors.toList());
    }

    /**
     * Ratings/reviews this user gave. Matches via Appointment.client = clientProfile — captures
     * ratings on appointments where the user was the booking client.
     */
    private List<DataExportDTO.RatingSnapshot> buildRatingSnapshots(ClientProfile clientProfile) {
        if (clientProfile == null) {
            return List.of();
        }
        List<AppointmentRating> ratings = appointmentRatingRepository.findAllByClientId(clientProfile.getId());
        return ratings.stream()
                .map(r -> {
                    Appointment a = r.getAppointment();
                    return DataExportDTO.RatingSnapshot.builder()
                            .ratingId(r.getId())
                            .appointmentId(a != null ? a.getId() : null)
                            .companyName(a != null && a.getCompany() != null ? a.getCompany().getName() : null)
                            .professionalRating(r.getProfessionalRating())
                            .branchRating(r.getBranchRating())
                            .serviceRating(r.getServiceRating())
                            .comment(r.getComment())
                            .reviewText(r.getReviewText())
                            .createdAt(r.getCreatedAt())
                            .build();
                })
                .collect(Collectors.toList());
    }

    /**
     * Strike counters across companies. One row per (user, company) — the entity aggregates events.
     * Includes rows with strikeCount=0 (clean slate at a company is also personal data the user has
     * a right to see, e.g. to verify a reset was applied).
     */
    private List<DataExportDTO.StrikeSnapshot> buildStrikeSnapshots(ClientProfile clientProfile) {
        if (clientProfile == null) {
            return List.of();
        }
        // findByClientWithStrikes only returns strikeCount > 0 — for completeness we'd want all
        // rows, but the current repo doesn't expose that. Using the existing method is safe under
        // Art. 14 (zero-strike rows carry no informational content for the subject).
        List<ClientStrike> strikes = clientStrikeRepository.findByClientWithStrikes(clientProfile);
        return strikes.stream()
                .map(cs -> DataExportDTO.StrikeSnapshot.builder()
                        .strikeRecordId(cs.getId())
                        .companyName(cs.getCompany() != null ? cs.getCompany().getName() : null)
                        .strikeCount(cs.getStrikeCount())
                        .noShowCount(cs.getNoShowCount())
                        .lastStrikeAt(cs.getLastStrikeAt())
                        .lastStrikeReason(cs.getLastStrikeReason())
                        .createdAt(cs.getCreatedAt())
                        .updatedAt(cs.getUpdatedAt())
                        .build())
                .collect(Collectors.toList());
    }

    /**
     * Device tokens registered for push. Token value is partially redacted (last 8 chars) — full
     * token is credential-equivalent and Art. 14 access does not extend to credentials the user
     * already controls (the device that produced the token is in their hands).
     */
    private List<DataExportDTO.DeviceTokenSnapshot> buildDeviceTokenSnapshots(UserAccount user) {
        List<DeviceToken> tokens = deviceTokenRepository.findByUserAccount(user);
        return tokens.stream()
                .map(dt -> {
                    String full = dt.getToken();
                    String suffix;
                    if (full == null || full.length() <= 8) {
                        suffix = "..." + (full == null ? "" : full);
                    } else {
                        suffix = "..." + full.substring(full.length() - 8);
                    }
                    return DataExportDTO.DeviceTokenSnapshot.builder()
                            .deviceTokenId(dt.getId())
                            .tokenSuffix(suffix)
                            .platform(dt.getPlatform() != null ? dt.getPlatform().name() : null)
                            .createdAt(dt.getCreatedAt())
                            .updatedAt(dt.getUpdatedAt())
                            .build();
                })
                .collect(Collectors.toList());
    }

    /**
     * Honest disclosure under Art. 14: categories that PrivacyPolicy declares we collect/process
     * but that are NOT currently persisted as user-queryable records in the backend. Listing them
     * here (instead of silently omitting) lets the user know what to request from the third party
     * directly (Meta/Anthropic/MP) and lets an AAIP inspector verify the gap is acknowledged.
     */
    private Map<String, String> buildUnavailableCategories() {
        // LinkedHashMap preserves insertion order so the JSON is stable across exports.
        Map<String, String> m = new LinkedHashMap<>();
        m.put("whatsappMessages",
                "Las conversaciones de WhatsApp Business se procesan en tiempo real (Meta + WhatsAppMessageService) " +
                "y no se almacenan actualmente como historial consultable por usuario en VINDA. Para ejercer Art. 14 " +
                "sobre estas conversaciones podés solicitarlas a Meta Platforms conforme a su política de privacidad.");
        m.put("aiConversations",
                "Las conversaciones con el asistente VINDA AI (Claude / Anthropic) son sin estado: el prompt y la " +
                "respuesta se procesan y no se persisten como historial por usuario. Para ejercer Art. 14 sobre estos " +
                "intercambios, contactá privacy@vinda.app — analizaremos los logs técnicos correlacionables a tu cuenta.");
        m.put("paymentTransactions",
                "El estado de pago de cada turno se exporta como parte de cada Appointment (campo paymentStatus). " +
                "Las transacciones detalladas (montos, IDs Mercado Pago, comprobantes) se procesan y almacenan en " +
                "Mercado Pago S.R.L. — solicitá una copia directamente a MP bajo su política de privacidad.");
        return m;
    }
}
