package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Audit trail for changes to UserAccount fields — Ley 25.326 Art 16
 * (rectificación / actualización).
 *
 * <p>C03-10 (2026-04-25): the audit found that VINDA promised in PrivacyPolicy §12
 * a 5-day rectification right, but no audit trail existed for what was changed
 * when. AAIP can ask the controller to PROVE that a rectification was applied —
 * without this log we cannot. Each row captures one field-level change with the
 * old value, new value, who applied it and when.</p>
 *
 * <p><b>Sensitive fields:</b> for credential-equivalent fields (passwordHash,
 * phoneVerificationCode), the values are stored as <code>"[redacted]"</code>
 * placeholders — the FACT of the change is auditable, the values themselves are
 * never exposed in this log. Service callers are responsible for passing the
 * correct redacted markers via {@link #REDACTED}.</p>
 *
 * <p><b>Retention:</b> follows the same 10-year rule as billing data (Ley 27.430
 * fiscal record-keeping) — change logs may be relevant in any future AAIP
 * intimation about consent or data integrity. Soft deletion of the user does NOT
 * cascade-delete these rows; they survive HardDeleteScheduler so the audit trail
 * is preserved even after the account is gone.</p>
 *
 * <p><b>Author of change (changedByUserId):</b> equal to userId for self-service
 * edits, different when a staff/admin/support agent changes data on behalf of the
 * user. Null is allowed only for system-driven changes (e.g. PHONE_VERIFIED flip
 * after OTP) where there is no human actor.</p>
 *
 * @since 2026-04-25 (WAVE C1, C03-10)
 */
@Entity
@Table(
    name = "user_account_change_logs",
    indexes = {
        @Index(name = "idx_uacl_user_id",     columnList = "user_id"),
        @Index(name = "idx_uacl_changed_at",  columnList = "changed_at"),
        @Index(name = "idx_uacl_field",       columnList = "field_changed")
    }
)
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserAccountChangeLog {

    /** Marker stored in oldValue/newValue when the actual content is sensitive. */
    public static final String REDACTED = "[redacted]";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * UserAccount whose field was changed. Stored as raw FK (no @ManyToOne) so the
     * row survives a hard-delete of the user — the audit trail must remain
     * inspectable even after the account is purged (AAIP audit requirement).
     */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    /**
     * Name of the field that changed (e.g. "email", "phone", "fullName",
     * "passwordHash", "isActive"). Use the entity field name in lowerCamelCase.
     */
    @Column(name = "field_changed", nullable = false, length = 64)
    private String fieldChanged;

    /**
     * Previous value, or {@link #REDACTED} for sensitive fields. Limited to
     * 500 chars — long values are truncated with "[truncated]" suffix by the
     * service layer.
     */
    @Column(name = "old_value", length = 500)
    private String oldValue;

    /** New value, or {@link #REDACTED} for sensitive fields. Same 500-char cap. */
    @Column(name = "new_value", length = 500)
    private String newValue;

    /**
     * UserAccount that applied the change. Null for system-driven changes (e.g.
     * automated phone verification flip). Stored as raw FK — no JPA association,
     * for the same survive-hard-delete reason as userId.
     */
    @Column(name = "changed_by_user_id")
    private Long changedByUserId;

    /**
     * Optional human-readable reason for the change ("self-service from
     * /client/account", "support reset on ticket #123"). Free text, max 255.
     * Future inspector-facing field — keeps audit trail richer than just the diff.
     */
    @Column(name = "reason", length = 255)
    private String reason;

    @CreationTimestamp
    @Column(name = "changed_at", nullable = false, updatable = false)
    private LocalDateTime changedAt;
}
