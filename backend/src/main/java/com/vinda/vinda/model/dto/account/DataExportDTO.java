package com.vinda.vinda.model.dto.account;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Full personal-data export for the requesting user — Ley 25.326 Art. 14 (right of access).
 *
 * Includes profile, all appointments where the user was a client, consent records
 * across all companies they have linked, and company role memberships.
 *
 * Generated at runtime — no sensitive fields (passwordHash, phoneVerificationCode, googleId) included.
 * Only data the user originally provided or that describes their own activity.
 *
 * FIX-MEDIUM-1 (R-phase 2026-04-24): added acceptedTosVersion, acceptedTosAt, acceptedPrivacyVersion,
 * acceptedPrivacyAt (Art. 14 — users must be able to see when they accepted ToS/Privacy), profilePictureUrl,
 * and roles list (company role memberships are personal data under Art. 14).
 *
 * C03-03 (2026-04-25): expanded to cover all data categories declared in PrivacyPolicy v2 §2/§7/§8/§13.
 * Added: familyMembers (dependents tutored), chatMessages (in-app chat), clientNotesAboutMe (professional
 * notes about the user), ratingsGiven, strikesReceived, deviceTokens, plus placeholder fields with
 * unavailable-reason map for whatsappMessages, aiConversations, paymentTransactions (entities not yet
 * persisted as user-owned records). Honest disclosure under Art. 14 — user sees what categories were
 * not available + why, instead of silently omitting them.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DataExportDTO {

    /**
     * Current schema version of this DTO. Increment when fields are added or
     * removed so downstream consumers (CEO support tooling, AAIP audit scripts,
     * future user-facing JSON viewers) can detect breaking changes.
     *
     * <p>v1.0.0 (2026-04-25 C03-17): initial schemaVersion + fieldDescriptions
     * surfaced via _metadata. Bump to 1.1.0 on additive changes, 2.0.0 on
     * breaking changes (renames, removals, type changes).</p>
     */
    public static final String CURRENT_SCHEMA_VERSION = "1.0.0";

    /** ISO-8601 timestamp of this export generation. */
    private LocalDateTime exportedAt;

    /**
     * C03-17 (2026-04-25): self-describing metadata block — best-practice GDPR
     * portability pattern (analogous to the README that platforms like Google
     * Takeout include in their export ZIPs). Helps the data subject understand
     * the structure without external documentation.
     *
     * Keys present:
     *   - schemaVersion (String): {@link #CURRENT_SCHEMA_VERSION}
     *   - fieldDescriptions (Map&lt;String,String&gt;): top-level field name →
     *     plain-Spanish description of what that field contains
     *   - exportTimestamp (String, ISO-8601): same as exportedAt, duplicated
     *     here so consumers parsing only _metadata still have it
     */
    private Map<String, Object> _metadata;

    /** User profile snapshot (no credentials). */
    private ProfileSnapshot profile;

    /** All appointments where this user participated as a client (across all companies). */
    private List<AppointmentSnapshot> appointments;

    /** Consent records grouped by company (Ley 25.326 Art. 14 — audit trail). */
    private List<ConsentSnapshot> consentRecords;

    /**
     * Company role memberships (OWNER/PROFESSIONAL/SUPERVISOR) — personal data under Art. 14.
     * Empty list if user has no company role assignments.
     */
    private List<RoleSnapshot> roles;

    // ── C03-03 (2026-04-25): added categories per audit + PrivacyPolicy v2 ───

    /**
     * Family members the user tutors (PrivacyPolicy v2 §2.1 dependents + §7 menores).
     * Includes the dependent's basic info and the relationship status.
     * Empty list if user is not registered as tutor of any FamilyMember.
     */
    private List<FamilyMemberSnapshot> familyMembers;

    /**
     * In-app chat messages sent by this user (PrivacyPolicy v2 §2.2 — generated activity).
     * Cross-company: user may have chat rooms with multiple businesses.
     * Each entry shows the message and the company/branch context.
     */
    private List<ChatMessageSnapshot> chatMessages;

    /**
     * Notes professionals wrote about this user (PrivacyPolicy v2 §2.4 — service-related personal data).
     * Cross-company: includes notes from every business the user is a client of.
     * Note: the professional's identity is included since the user has a right to know who wrote
     * notes about them (Art. 14). The note content itself is personal data about the user.
     */
    private List<ClientNoteSnapshot> clientNotesAboutMe;

    /**
     * Ratings/reviews this user gave to past appointments (PrivacyPolicy v2 §2.2 — generated activity).
     * Cross-company. Includes professional/branch/service ratings + free-text comments/reviews.
     */
    private List<RatingSnapshot> ratingsGiven;

    /**
     * Strikes accumulated by this user across companies (PrivacyPolicy v2 §2.2 — generated activity).
     * Each company tracks its own strike counter — Art. 14 requires user to see them all.
     */
    private List<StrikeSnapshot> strikesReceived;

    /**
     * Device tokens registered for push notifications (PrivacyPolicy v2 §2.2 — device, dispositivo).
     * Tokens themselves are partially redacted (last 8 chars only) for security — full token is
     * a credential-equivalent secret. Platform + registration date are exported in full.
     */
    private List<DeviceTokenSnapshot> deviceTokens;

    /**
     * Honest disclosure (Ley 25.326 Art. 14): categories declared in PrivacyPolicy that are NOT
     * persisted as user-owned records in the current backend, with the reason for unavailability.
     * Map: category-name -> human-readable reason in Spanish.
     *
     * As of 2026-04-25 the following categories fall here:
     *   - whatsappMessages: WhatsApp conversations are processed in-flight by Meta + handled by
     *     WhatsAppMessageService; not currently stored as user-queryable history rows.
     *   - aiConversations: VindaAI / OnboardingAI flows are stateless — Anthropic processes the
     *     prompt + returns response; we do not persist the chat transcript per-user.
     *   - paymentTransactions: payment status is stored on each Appointment (paymentStatus,
     *     onlinePaymentStatus, paymentMethod). MP-side transaction records live with Mercado Pago
     *     S.R.L. — request a copy directly from MP under their data policy.
     *
     * If/when these become persisted entities, fields above (whatsappMessages etc.) will be added
     * and the corresponding entry removed from this map.
     */
    private Map<String, String> unavailableCategories;

    // ──────────────────────── Nested DTOs ────────────────────────

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProfileSnapshot {
        private Long userId;
        private String email;
        private String fullName;
        private String phone;
        private Boolean emailVerified;
        private Boolean phoneVerified;
        private String authProvider;
        private String accountStatus;
        private LocalDateTime createdAt;
        private LocalDateTime lastLoginAt;
        /** Profile picture URL (may be null if not set). */
        private String profilePictureUrl;
        /**
         * Version of Terms of Service the user explicitly accepted.
         * Null = pre-ToS-gate account (legacy). Art. 14 — user has right to see their legal consents.
         */
        private Integer acceptedTosVersion;
        /** UTC timestamp of ToS acceptance. Null = never accepted. */
        private LocalDateTime acceptedTosAt;
        /** Version of Privacy Policy the user explicitly accepted. Null = pre-policy-gate account. */
        private Integer acceptedPrivacyVersion;
        /** UTC timestamp of Privacy Policy acceptance. Null = never accepted. */
        private LocalDateTime acceptedPrivacyAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AppointmentSnapshot {
        private Long appointmentId;
        private String companyName;
        private String serviceName;
        private String professionalName;
        private String date;
        private String startTime;
        private String endTime;
        private String status;
        private String modality;
        private LocalDateTime createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ConsentSnapshot {
        private Long consentRecordId;
        private String companyName;
        private String action;
        private String permissionType;
        private Boolean newValue;
        private String channel;
        private String consentVersion;
        private LocalDateTime recordedAt;
    }

    /**
     * Company role membership snapshot — Art. 14 personal data.
     * Captures what roles the user holds across companies.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RoleSnapshot {
        /** Company ID where the role is assigned. */
        private Long companyId;
        /** Company name (public info, visible to the user during their own activity). */
        private String companyName;
        /** Role held: OWNER, PROFESSIONAL, or SUPERVISOR. */
        private String role;
        /** Whether this role assignment is currently active. */
        private Boolean active;
    }

    /**
     * Family member tutored by the user (PrivacyPolicy v2 §7).
     * Excludes other tutors' identities (PII of third parties) — only the dependent + the user's
     * own role as tutor are exported.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FamilyMemberSnapshot {
        private Long familyMemberId;
        /** Dependent's full name (composed from name + surname stored in FamilyMember). */
        private String fullName;
        private String email;
        private String phone;
        private LocalDate birthdate;
        private String relationship;
        private Boolean isMinor;
        /** True if this dependent has activated their own VINDA account. */
        private Boolean hasLinkedAccount;
        /** True if this user is the primary tutor; false if co-tutor. */
        private Boolean isPrimaryTutor;
        /** True if this user has full management permissions over the dependent. */
        private Boolean canManage;
        /** Status of the tutor link: DIRECT/PENDING/ACCEPTED/REJECTED/REVOKED. */
        private String linkStatus;
        private LocalDateTime addedAt;
    }

    /**
     * In-app chat message sent by the user (PrivacyPolicy v2 §2.2).
     * Limited to messages the user authored — incoming messages from professionals are PII of the
     * professional and not the user's data under Art. 14.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChatMessageSnapshot {
        private Long messageId;
        private Long chatRoomId;
        /** Branch name where the chat lives (no professional PII inside the message context). */
        private String branchName;
        private String companyName;
        /** Message body (full text — this is the user's own content). */
        private String messageText;
        /** True if message was read by the recipient at the time of export. */
        private Boolean isRead;
        private LocalDateTime sentAt;
    }

    /**
     * Note a professional wrote about this user (PrivacyPolicy v2 §2.4).
     * Includes professional name + company so the user can identify the source — Art. 14 right to
     * know who processed personal data about them.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ClientNoteSnapshot {
        private Long noteId;
        private String companyName;
        /** Author of the note (professional's full name). */
        private String professionalName;
        /** Type: SESSION (linked to a turn) or STICKY (general note). */
        private String noteType;
        /**
         * Content of the note. Confidential notes are still exported to the subject — Art. 14
         * grants the data subject access to their own data even if marked internal-confidential
         * by the controller (confidentiality protects from third parties, not from the subject).
         */
        private String content;
        /** Whether the professional flagged this note as confidential (internal). Informational. */
        private Boolean isConfidential;
        /** Whether the note was archived (e.g. professional left the company). */
        private Boolean isArchived;
        private LocalDateTime createdAt;
    }

    /** Rating the user gave to a completed appointment (PrivacyPolicy v2 §2.2). */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RatingSnapshot {
        private Long ratingId;
        private Long appointmentId;
        private String companyName;
        private Integer professionalRating;
        private Integer branchRating;
        private Integer serviceRating;
        /** Free-text short comment. */
        private String comment;
        /** Free-text long review. */
        private String reviewText;
        private LocalDateTime createdAt;
    }

    /**
     * Strike counter for this user at a given company (PrivacyPolicy v2 §2.2).
     * One row per (user, company) — the counter aggregates all strike events.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StrikeSnapshot {
        private Long strikeRecordId;
        private String companyName;
        private Integer strikeCount;
        private Integer noShowCount;
        private LocalDateTime lastStrikeAt;
        /** Reason recorded for the most recent strike (free text). */
        private String lastStrikeReason;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    /**
     * Device token registered for push notifications (PrivacyPolicy v2 §2.2 — device).
     * Token value is partially redacted: only the last 8 characters are exported because the full
     * token is a credential-equivalent secret (whoever holds it can send pushes to the device).
     * Art. 14 right of access does NOT extend to credential material — the user already controls
     * the device that produced the token.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DeviceTokenSnapshot {
        private Long deviceTokenId;
        /** Last 8 characters of the Expo push token, prefixed with "...". */
        private String tokenSuffix;
        private String platform;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }
}
