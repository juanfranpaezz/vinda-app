package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Audit log for all administrative actions performed through the admin panel.
 *
 * Records every action an ADMINISTRATOR takes that modifies system state,
 * enabling full traceability and accountability.
 */
@Entity
@Table(name = "admin_audit_log", indexes = {
    @Index(name = "idx_admin_audit_admin_user", columnList = "admin_user_id"),
    @Index(name = "idx_admin_audit_target", columnList = "target_type,target_id"),
    @Index(name = "idx_admin_audit_created_at", columnList = "created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminAuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * The admin user who performed the action.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "admin_user_id")
    private UserAccount adminUser;

    /**
     * Type of action performed.
     * Examples: SUSPEND_COMPANY, REACTIVATE_COMPANY, CHANGE_PLAN,
     *           TOGGLE_USER_ACTIVE, VERIFY_EMAIL, SEND_PASSWORD_RESET
     */
    @Column(nullable = false, length = 60)
    private String action;

    /**
     * Type of entity targeted.
     * Examples: COMPANY, USER, APPOINTMENT
     */
    @Column(name = "target_type", nullable = false, length = 30)
    private String targetType;

    /**
     * ID of the targeted entity.
     */
    @Column(name = "target_id")
    private Long targetId;

    /**
     * JSON payload with before/after values or additional context.
     */
    @Column(columnDefinition = "TEXT")
    private String details;

    /**
     * IP address of the request that triggered the action.
     */
    @Column(name = "ip_address", length = 50)
    private String ipAddress;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
