package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Parental / tutor consent record for adding a minor as a {@link FamilyMember}.
 *
 * <p>C03-14 (2026-04-25): Ley 25.326 Art 7 prohibits processing data of menores
 * without parental consent. The previous flow allowed any adult tutor to add a
 * "menor" FamilyMember without any sworn declaration of being the legal parent
 * or tutor. This entity records the explicit, sworn, dated consent the tutor
 * acknowledges through a blocking modal before the FamilyMember is persisted.</p>
 *
 * <p>One row per (familyMember, tutor) creation event — re-versioning happens
 * by writing a new row with a higher consentTextVersion if the legal text
 * changes. The row references familyMemberId as a raw FK (no @ManyToOne) so the
 * audit trail survives a hard-delete of the FamilyMember; the FACT of the
 * consent must outlive the deleted dependent record (AAIP audit).</p>
 *
 * <p><b>Tutor IP and user agent</b> are NOT captured here in V1 — they live in
 * server access logs already and adding them duplicates retention requirements.
 * If AAIP demands stronger proof in the future, extend this entity instead of
 * relying on log scraping.</p>
 *
 * @since 2026-04-25 (WAVE C1, C03-14)
 */
@Entity
@Table(
    name = "family_member_tutor_consents",
    indexes = {
        @Index(name = "idx_fmtc_family_member", columnList = "family_member_id"),
        @Index(name = "idx_fmtc_tutor_user",    columnList = "tutor_user_id"),
        @Index(name = "idx_fmtc_given_at",      columnList = "consent_given_at")
    }
)
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FamilyMemberTutorConsent {

    /**
     * Current legal text version. Bump whenever the consent paragraph shown in the
     * UI changes — the new version forces fresh acknowledgement on subsequent
     * minor additions. The frontend modal must read this same constant.
     */
    public static final int CURRENT_CONSENT_TEXT_VERSION = 1;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * The FamilyMember this consent authorizes. Stored as raw FK so the row
     * survives hard-deletion of the FamilyMember — the audit trail must not be
     * lost when the dependent is removed.
     */
    @Column(name = "family_member_id", nullable = false)
    private Long familyMemberId;

    /**
     * Tutor that gave the consent — also raw FK to survive UserAccount deletions.
     */
    @Column(name = "tutor_user_id", nullable = false)
    private Long tutorUserId;

    /**
     * Server-side timestamp of the moment the tutor clicked "Acepto" on the
     * blocking modal. NEVER trust client-supplied dates (legal audit requirement).
     */
    @Column(name = "consent_given_at", nullable = false)
    private LocalDateTime consentGivenAt;

    /**
     * Version of the legal text the tutor saw. Allows future tracking of which
     * users consented under which wording — same pattern as
     * acceptedTosVersion / acceptedPrivacyVersion on UserAccount.
     */
    @Column(name = "consent_text_version", nullable = false)
    private Integer consentTextVersion;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
