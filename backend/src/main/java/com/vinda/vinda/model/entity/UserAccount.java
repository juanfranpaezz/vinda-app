package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.AccountRole;
import com.vinda.vinda.model.enums.AccountStatus;
import com.vinda.vinda.model.enums.AuthProvider;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.UserRole;
import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Cuenta de usuario del sistema.
 *
 * Refactor 2026-04-27 (REFACTOR_ROLES_PLAN_2026-04-27): el campo {@code role} ahora es
 * {@link AccountRole} (USER o ADMIN) — antes era {@link UserRole} con 5 valores.
 * Sistema de roles vigente:
 * - {@code role}: rol global de cuenta (USER default, ADMIN para staff VINDA).
 * - Roles dentro de empresas (OWNER, SUPERVISOR, PROFESSIONAL): manejados via
 *   {@link UserRoleAssignment}. Un mismo usuario puede ser OWNER en una empresa,
 *   PROFESSIONAL en otra, y simultáneamente "cliente" (visitante con turnos) en
 *   cualquier otra — eso último ya no es un rol formal, es comportamiento.
 */
@Entity
@Table(name = "user_accounts",
       uniqueConstraints = {
           @UniqueConstraint(columnNames = "email")
       },
       indexes = {
           @Index(name = "idx_user_account_email", columnList = "email"),
           @Index(name = "idx_user_account_role", columnList = "role"),
           @Index(name = "idx_user_account_active", columnList = "is_active"),
           @Index(name = "idx_user_account_email_verified", columnList = "email_verified"),
           @Index(name = "idx_user_account_google_id", columnList = "google_id"),
           @Index(name = "idx_user_account_phone", columnList = "phone"),
           // D 2026-04-19: ghost-account queries filter by status (GHOST/PENDING_CLAIM/ACTIVE)
           @Index(name = "idx_user_account_status", columnList = "account_status"),
           // FIX-LOW-2 (R-phase 2026-04-24): HardDeleteScheduler queries WHERE delete_requested_at < cutoff
           // nightly. Without index = full table scan. Negligible at V1 scale but added for V2 readiness.
           @Index(name = "idx_user_account_delete_requested_at", columnList = "delete_requested_at")
       })
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Email
    @NotNull
    @Column(nullable = false, unique = true)
    private String email;

    /**
     * Hashed password. Null for OAuth-only accounts (authProvider = GOOGLE).
     */
    @Column(nullable = true, name = "password_hash")
    private String passwordHash;

    /**
     * Nombre completo del usuario.
     * Usado para display en UI y notificaciones.
     */
    @Column(name = "full_name")
    private String fullName;

    /**
     * Teléfono de contacto del usuario.
     * Usado para WhatsApp y contacto directo.
     */
    @Column(name = "phone", length = 30)
    private String phone;

    /**
     * Google OAuth subject ID (the 'sub' claim from Google ID token).
     * Null for email/password users until they link Google.
     */
    @Column(name = "google_id", unique = true)
    private String googleId;

    /**
     * Authentication provider. Defaults to EMAIL.
     * GOOGLE = registered or linked via Google OAuth.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "auth_provider", nullable = false)
    @Builder.Default
    private AuthProvider authProvider = AuthProvider.EMAIL;

    /**
     * Profile picture URL from Google OAuth or other source.
     * Null if not set.
     */
    @Column(name = "profile_picture_url", length = 512)
    private String profilePictureUrl;

    /**
     * Rol global del usuario en el sistema.
     * Refactor 2026-04-27: ahora es {@link AccountRole} (USER o ADMIN). Antes era UserRole
     * con CLIENT/ADMINISTRATOR. Los roles dentro de empresas (OWNER, SUPERVISOR,
     * PROFESSIONAL) se manejan mediante UserRoleAssignment, no acá.
     *
     * columnDefinition="VARCHAR(20)": evita que Hibernate genere ENUM nativo MySQL.
     * ENUM nativo queda fijo al momento del CREATE TABLE — si AccountRole alguna vez
     * suma/elimina valores, la columna VARCHAR no rompe en runtime (Hibernate valida
     * el valor contra el enum Java antes de persistir, no la DB).
     * Causa raíz documentada en DEBUG_ENUM_ROLE_USER_ACCOUNTS_2026-05-11.md.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "VARCHAR(20)")
    @Builder.Default
    private AccountRole role = AccountRole.USER;

    /**
     * Estado de verificación de email.
     * Por defecto false — el usuario debe verificar su email tras el registro.
     */
    @Column(nullable = false, name = "email_verified")
    @Builder.Default
    private Boolean emailVerified = false;

    /**
     * Estado de verificación de teléfono.
     * Solo cuentas con phoneVerified=true pueden ser vinculadas
     * automáticamente a reservas hechas por WhatsApp.
     */
    @Column(nullable = false, name = "phone_verified")
    @Builder.Default
    private Boolean phoneVerified = false;

    /**
     * Código de verificación de teléfono (6 dígitos).
     * Almacenado temporalmente hasta que el usuario confirme.
     */
    @Column(name = "phone_verification_code", length = 6)
    private String phoneVerificationCode;

    /**
     * Expiración del código de verificación de teléfono.
     * El código es válido por 10 minutos desde el envío.
     */
    @Column(name = "phone_verification_expiry")
    private LocalDateTime phoneVerificationExpiry;

    /**
     * Fecha y hora de verificación de email.
     * Null si el email no ha sido verificado.
     */
    @Column(name = "email_verified_at")
    private LocalDateTime emailVerifiedAt;

    /**
     * Estado activo del usuario.
     * Si es false, el usuario no puede autenticarse.
     */
    @Column(nullable = false, name = "is_active")
    @Builder.Default
    private Boolean isActive = true;

    /**
     * Estado del ciclo de vida de la cuenta (D 2026-04-19).
     *
     * ACTIVE = comportamiento pre-D (todas las cuentas existentes).
     * GHOST  = creada por staff presencial, sin email/password del cliente real.
     * PENDING_CLAIM = en proceso de claim por OTP (transición de 10 min).
     *
     * Default ACTIVE para compatibilidad con código pre-D: ningún registro existente
     * se ve afectado ya que todos deben quedar como ACTIVE.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "account_status", nullable = false, length = 20)
    @Builder.Default
    private AccountStatus accountStatus = AccountStatus.ACTIVE;

    /**
     * ID del staff que creó esta cuenta en nombre del cliente (solo para cuentas GHOST).
     * Null para cuentas creadas por el propio usuario (registro estándar o OAuth).
     * Scoping: el staff pertenece a ghostOriginCompanyId (ver campo siguiente).
     */
    @Column(name = "created_by_staff_id")
    private Long createdByStaffId;

    /**
     * Empresa donde se originó la cuenta ghost (companyId del negocio donde ocurrió el walk-in).
     * Null para cuentas no-ghost.
     * Privacidad: solo esa empresa "conoce" al ghost hasta que el cliente reclame la cuenta.
     */
    @Column(name = "ghost_origin_company_id")
    private Long ghostOriginCompanyId;

    /**
     * Timestamp of the last successful login.
     * Updated on every successful authentication.
     * Null if the user has never logged in.
     */
    @Column(name = "last_login_at")
    private LocalDateTime lastLoginAt;

    /**
     * Ley 25.326 Art 5.2 — legal proof of informed consent. Null = legacy user, force re-accept on next login.
     * Version of Terms of Service the user explicitly accepted. Null = never accepted (pre-OR-07 account).
     * Must be >= TosAcceptanceFilter.CURRENT_TOS_VERSION; otherwise the filter returns 412.
     */
    @Column(name = "accepted_tos_version")
    private Integer acceptedTosVersion;

    /**
     * Server-side timestamp of ToS acceptance. Never trust client-supplied dates (legal audit requirement).
     * Set by AcceptLegalController using TimezoneUtils.nowDateTimeFallback().
     */
    @Column(name = "accepted_tos_at")
    private LocalDateTime acceptedTosAt;

    /**
     * Version of Privacy Policy the user explicitly accepted. Same null-means-legacy logic as acceptedTosVersion.
     * Must be >= TosAcceptanceFilter.CURRENT_PRIVACY_VERSION; otherwise the filter returns 412.
     */
    @Column(name = "accepted_privacy_version")
    private Integer acceptedPrivacyVersion;

    /**
     * Server-side timestamp of Privacy Policy acceptance.
     */
    @Column(name = "accepted_privacy_at")
    private LocalDateTime acceptedPrivacyAt;

    /**
     * Ley 25.326 Art 16 — soft delete + 30-day grace before hard delete.
     * Null = no deletion requested. Non-null = deletion scheduled for (this + 30d).
     */
    @Column(name = "delete_requested_at")
    private LocalDateTime deleteRequestedAt;

    // ==================== UNIFIED REGISTER INTENT (2026-04-25) ====================
    // Captured at unified registration to drive first-login routing logic. Distinct from
    // `role` (the AccountRole, USER by default): intent represents "what the user said
    // they wanted at signup". Cleared post first-login so subsequent logins do not
    // re-redirect to checkout/setup. Refactor 2026-04-27: `role` ya no es CLIENT — es
    // AccountRole.USER siempre, hasta que /owner/complete-setup crea el UserRoleAssignment(OWNER).

    /**
     * Role the user declared as their goal at unified registration time.
     * OWNER → wants to create a business (will go through setup wizard).
     * null   → consumer-only (book turnos at other businesses) o legacy registration.
     * Refactor 2026-04-27: el valor histórico CLIENT desapareció con el refactor del
     * enum UserRole. La intención "consumidor puro" se modela como intendedRole=null.
     * Persisted porque UserAccount.role queda como AccountRole.USER y necesitamos saber
     * si quería crear empresa (para redirigir a /owner/setup-company en primer login).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "intended_role", length = 20)
    private UserRole intendedRole;

    /**
     * Plan the user pre-selected at unified registration (OWNER intent only).
     * Null is valid for OWNER intent (means "aún no decido" → defaults to 30-day trial).
     * MUST be null when intendedRole=null (consumer puro), validated server-side en
     * UnifiedRegisterService.
     * Cleared after first-login redirect so subsequent logins skip the checkout funnel.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "intended_plan", length = 20)
    private SubscriptionPlan intendedPlan;

    /**
     * Server-side timestamp when intendedPlan was chosen. Useful for analytics
     * (time-to-first-paid-conversion) and audit. Null if intendedPlan never set.
     */
    @Column(name = "intended_plan_chosen_at")
    private LocalDateTime intendedPlanChosenAt;

    /**
     * IANA timezone identifier preferred by the user (e.g. "America/New_York", "Europe/Madrid").
     * Nullable: when null, the frontend falls back to {@code Intl.DateTimeFormat().resolvedOptions().timeZone}
     * (auto-detect from the browser at render time) — that is the V1.0 Laura default. A persisted value
     * is honored only when the user explicitly sets it from their profile (future V1.1 UX). The backend
     * MUST NOT convert times to this timezone; conversion is a frontend concern. The backend only emits
     * slots in the BUSINESS timezone (Branch.timezone) and lets the client decide the render policy.
     * Length 64 covers IANA's longest published zone identifier ({@code America/Argentina/Buenos_Aires} = 32 chars).
     */
    @Column(name = "timezone", length = 64)
    private String timezone;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    // ==================== COMPORTAMIENTO DE DOMINIO (GRASP: Information Expert) ====================

    /**
     * Indica si el usuario puede autenticarse en el sistema.
     * Requiere cuenta activa y email verificado.
     */
    public boolean canLogin() {
        return Boolean.TRUE.equals(isActive) && Boolean.TRUE.equals(emailVerified);
    }

    /**
     * Indica si el usuario es administrador global VINDA (no de empresa).
     * Refactor 2026-04-27: ahora chequea AccountRole.ADMIN (antes UserRole.ADMINISTRATOR).
     */
    public boolean isSystemAdministrator() {
        return role == AccountRole.ADMIN;
    }

    /**
     * Indica si el usuario tiene su email verificado.
     */
    public boolean hasVerifiedEmail() {
        return Boolean.TRUE.equals(emailVerified);
    }

    /**
     * Indica si el usuario tiene su teléfono verificado.
     */
    public boolean hasVerifiedPhone() {
        return Boolean.TRUE.equals(phoneVerified);
    }

    // ==================== DOMAIN METHODS — ACCOUNT STATUS (D 2026-04-19) ====================

    /**
     * Indica si la cuenta es ghost (creada por staff presencial, sin acceso directo del usuario real).
     * Las cuentas ghost no pueden autenticarse.
     */
    public boolean isGhost() {
        return accountStatus == AccountStatus.GHOST;
    }

    /**
     * Indica si la cuenta está en proceso de claim (OTP enviado, esperando verificación).
     */
    public boolean isPendingClaim() {
        return accountStatus == AccountStatus.PENDING_CLAIM;
    }

    /**
     * Indica si la cuenta es una cuenta completa y operativa.
     */
    public boolean isFullAccount() {
        return accountStatus == AccountStatus.ACTIVE;
    }

    /**
     * Inicia el proceso de claim de una cuenta ghost.
     * Requiere que la cuenta esté en estado GHOST.
     *
     * @param hashedOtpCode código OTP ya hasheado (bcrypt) — no almacenar en claro
     * @param expiry timestamp de expiración (now + 10 min)
     */
    public void initiateClaim(String hashedOtpCode, LocalDateTime expiry) {
        if (accountStatus != AccountStatus.GHOST) {
            throw new IllegalStateException("Solo cuentas GHOST pueden iniciar el proceso de claim");
        }
        this.accountStatus = AccountStatus.PENDING_CLAIM;
        this.phoneVerificationCode = hashedOtpCode;
        this.phoneVerificationExpiry = expiry;
    }

    /**
     * Completa el claim de la cuenta.
     * Requiere que la cuenta esté en estado PENDING_CLAIM.
     */
    public void completeClaim() {
        if (accountStatus != AccountStatus.PENDING_CLAIM) {
            throw new IllegalStateException("Solo cuentas PENDING_CLAIM pueden completar el claim");
        }
        this.accountStatus = AccountStatus.ACTIVE;
        this.phoneVerified = true;
        this.phoneVerificationCode = null;
        this.phoneVerificationExpiry = null;
    }

    /**
     * Revierte el claim fallido (OTP expirado o 3 intentos incorrectos).
     * La cuenta vuelve a GHOST para ser reclamada nuevamente.
     */
    public void revertClaim() {
        if (accountStatus != AccountStatus.PENDING_CLAIM) {
            throw new IllegalStateException("Solo cuentas PENDING_CLAIM pueden revertir el claim");
        }
        this.accountStatus = AccountStatus.GHOST;
        this.phoneVerificationCode = null;
        this.phoneVerificationExpiry = null;
    }
}

