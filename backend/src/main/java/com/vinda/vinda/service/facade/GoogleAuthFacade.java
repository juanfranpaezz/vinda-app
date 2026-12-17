package com.vinda.vinda.service.facade;

import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.dto.security.CompanyRoleEntry;
import com.vinda.vinda.model.dto.user.LoginResponseDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.RefreshToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AccountRole;
import com.vinda.vinda.model.enums.AuthProvider;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.FamilyMemberService;
import com.vinda.vinda.service.GoogleOAuthService;
import com.vinda.vinda.service.JwtService;
import com.vinda.vinda.service.RefreshTokenService;
import com.vinda.vinda.service.UserRoleAssignmentService;
import com.vinda.vinda.util.EmailNormalizer;
import com.vinda.vinda.utils.InputSanitizer;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.utils.TimezoneUtils;
import com.vinda.vinda.util.PiiMaskUtil;
import java.time.LocalDateTime;

/**
 * Facade that orchestrates the Google OAuth login/register flow.
 *
 * Flow (Phase 1 — CLIENT only):
 * 1. Verify Google ID token → extract claims
 * 2. Look up by googleId → login
 * 3. Look up by email → merge (add googleId to existing account) → login
 * 4. Not found → create new CLIENT account → login
 * 5. Return same LoginResponseDTO as regular login
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoogleAuthFacade {

    private final GoogleOAuthService googleOAuthService;
    private final UserAccountRepository userAccountRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final FamilyMemberService familyMemberService;
    private final UserRoleAssignmentService userRoleAssignmentService;

    /**
     * Authenticates or registers a CLIENT via Google OAuth.
     *
     * @param idToken Google ID token from the frontend
     * @return LoginResponseDTO identical in shape to regular login
     */
    @Transactional
    public LoginResponseDTO authenticateOrRegister(String idToken) {
        // 1. Verify token — throws InvalidEntityException if invalid
        GoogleOAuthService.GoogleUserInfo info = googleOAuthService.verifyToken(idToken);
        // W1-H-01 (2026-05-08 audit): mask PII email in logs — Ley 25.326 / GDPR Art.5(1)(f)
        log.debug("Google OAuth: verified token for email={}", PiiMaskUtil.maskEmail(info.email()));

        // 2. Find or create account
        UserAccount account = resolveAccount(info);

        // 3. Update lastLoginAt
        account.setLastLoginAt(TimezoneUtils.nowDateTimeFallback());

        // 4. Ensure ClientProfile exists
        Long profileId = resolveClientProfile(account);

        // 5. Resolver companies + generate tokens (refactor 2026-04-27 Fase 4: nuevo shape JWT)
        List<CompanyRoleEntry> companies = userRoleAssignmentService.findActiveByUserAccount(account)
                .stream()
                .map(a -> new CompanyRoleEntry(a.getCompany().getId(), a.getRole().name()))
                .toList();
        String token = jwtService.generateToken(
                account.getId(),
                account.getEmail(),
                account.getRole(),
                companies,
                profileId
        );
        RefreshToken refreshToken = refreshTokenService.createRefreshToken(account);

        // 6. Auto-link family members (same pattern as regular login)
        try {
            familyMemberService.checkAndLinkNewAccount(account);
        } catch (Exception e) {
            log.warn("checkAndLinkNewAccount failed silently for Google user {}: {}",
                    PiiMaskUtil.maskEmail(account.getEmail()), e.getMessage());
        }

        String[] nameParts = splitFullName(account.getFullName());
        log.debug("Google OAuth login successful for userId={}, email={}", account.getId(), PiiMaskUtil.maskEmail(account.getEmail()));

        return LoginResponseDTO.builder()
                .token(token)
                .refreshToken(refreshToken.getToken())
                .email(account.getEmail())
                .accountRole(account.getRole())
                .companies(companies)
                .userId(account.getId())
                .profileId(profileId)
                .firstName(nameParts[0])
                .lastName(nameParts[1])
                .fullName(account.getFullName() != null ? account.getFullName().trim() : "")
                .build();
    }

    // ──────────────────────────────────────────────────────────────────────────

    private UserAccount resolveAccount(GoogleOAuthService.GoogleUserInfo info) {
        // Sanitize Google-supplied data before any persistence (REVIEW-2 / REVIEW-7 / REVIEW-12)
        // name: strict allowlist via sanitizeName (also enforces 100-char max)
        // pictureUrl: only https:// URLs are accepted; anything else is discarded
        String sanitizedName = InputSanitizer.sanitizeName(info.name());
        String sanitizedPictureUrl = sanitizePictureUrl(info.pictureUrl());

        // Q13-2026-05-11: normalizar email de Google antes de buscar/crear la cuenta.
        // Google puede entregar user.name@gmail.com; la cuenta registrada manualmente pudo
        // ser username@gmail.com. Sin normalización se crearían dos cuentas duplicadas.
        String normalizedEmail = EmailNormalizer.normalize(info.email());

        // Case 1: account already linked to this Google ID
        var byGoogleId = userAccountRepository.findByGoogleId(info.googleId());
        if (byGoogleId.isPresent()) {
            log.debug("Google OAuth: existing account found by googleId={}", info.googleId());
            UserAccount acc = byGoogleId.get();
            // REVIEW-3: check that the account is active and verified before proceeding.
            // An admin-disabled account must not be re-activated via Google login.
            if (!acc.canLogin()) {
                log.warn("Google OAuth: blocked login attempt on inactive/unverified account id={}",
                        acc.getId());
                throw new InvalidEntityException(
                        "Tu cuenta está inactiva o no verificada. Contactá soporte.");
            }
            // Update profile picture in case it changed
            if (sanitizedPictureUrl != null) {
                acc.setProfilePictureUrl(sanitizedPictureUrl);
            }
            return acc;
        }

        // Case 2: email already registered (merge) — buscar por email normalizado
        var byEmail = userAccountRepository.findByEmail(normalizedEmail);
        if (byEmail.isPresent()) {
            // W1-H-01 R-PHASE follow-up: mask PII in log — R-46
            log.debug("Google OAuth: merging Google account into existing email account for email={}",
                    PiiMaskUtil.maskEmail(info.email()));
            UserAccount acc = byEmail.get();
            // REVIEW-3: check that the existing account is active.
            // A disabled user must not bypass this check by using Google login.
            if (!acc.canLogin()) {
                log.warn("Google OAuth: blocked merge attempt on inactive/unverified account id={}",
                        acc.getId());
                throw new InvalidEntityException(
                        "Tu cuenta está inactiva o no verificada. Contactá soporte.");
            }
            acc.setGoogleId(info.googleId());
            // Do not overwrite authProvider so existing password still works
            // (user can login via both methods)
            if (sanitizedPictureUrl != null && acc.getProfilePictureUrl() == null) {
                acc.setProfilePictureUrl(sanitizedPictureUrl);
            }
            return acc;
        }

        /**
         * Case 3: new user — create CLIENT account via Google OAuth.
         *
         * NOTE: New accounts created via Google OAuth are NOT prompted for ToS/Privacy consent
         * at registration time. They will be intercepted by TosAcceptanceFilter on their first
         * authenticated API call (412 LEGAL_REACCEPT_REQUIRED → LegalReacceptModal).
         *
         * This is a known gap per R-phase HIGH-1 (2026-04-24). Acceptable for V1 because:
         * 1. Consent IS captured before any state-changing action (filter blocks all writes).
         * 2. Audit trail records the timestamp of acceptance via POST /api/auth/accept-legal.
         *
         * V1.1 improvement: add consent step to OAuth landing page before issuing JWT.
         * Tracked in AUTO_TASK_QUEUE.md as V1.1-LEGAL-OAUTH-CONSENT-GATE.
         */
        // Refactor 2026-04-27: AccountRole.USER (antes UserRole.CLIENT). El client no puede
        // especificar role via este endpoint — el server-side fija USER por default.
        // W1-H-01 (2026-05-08 audit): mask PII email in logs — Ley 25.326 / GDPR Art.5(1)(f)
        log.debug("Google OAuth: creating new USER account for email={}", PiiMaskUtil.maskEmail(normalizedEmail));
        UserAccount newAccount = UserAccount.builder()
                .email(normalizedEmail)
                .fullName(sanitizedName)
                .googleId(info.googleId())
                .authProvider(AuthProvider.GOOGLE)
                .profilePictureUrl(sanitizedPictureUrl)
                .role(AccountRole.USER)
                .emailVerified(true)          // Google verifies email for us
                .emailVerifiedAt(TimezoneUtils.nowDateTimeFallback())
                .isActive(true)
                .passwordHash("")             // OAuth users have no local password; empty string satisfies NOT NULL DB constraint
                .build();
        return userAccountRepository.save(newAccount);
    }

    /**
     * Validates and returns a picture URL from Google.
     * REVIEW-2 / REVIEW-12: Only https:// scheme URLs are accepted.
     * javascript:, data:, http:, and any other scheme are rejected (return null).
     * This is enforced at storage time so downstream renderers are safe regardless
     * of how they use the value.
     */
    private String sanitizePictureUrl(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        // Strict: must start with https:// to be a valid CDN image URL.
        // Google profile pictures always use https://lh3.googleusercontent.com/...
        if (!url.startsWith("https://")) {
            log.warn("Google OAuth: rejecting non-https pictureUrl scheme from tokeninfo response");
            return null;
        }
        // Basic length guard to prevent abnormally large URLs
        if (url.length() > 512) {
            log.warn("Google OAuth: pictureUrl exceeds 512 chars, discarding");
            return null;
        }
        return url;
    }

    private Long resolveClientProfile(UserAccount account) {
        return clientProfileRepository
                .findByUserAccount(account)
                .map(ClientProfile::getId)
                .orElseGet(() -> {
                    log.info("Google OAuth: creating ClientProfile for userId={}", account.getId());
                    ClientProfile profile = ClientProfile.builder()
                            .userAccount(account)
                            .fullName(account.getFullName() != null ? account.getFullName() : account.getEmail())
                            .build();
                    return clientProfileRepository.save(profile).getId();
                });
    }

    private String[] splitFullName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return new String[]{"", ""};
        }
        String trimmed = fullName.trim();
        int idx = trimmed.indexOf(' ');
        if (idx < 0) {
            return new String[]{trimmed, ""};
        }
        return new String[]{trimmed.substring(0, idx), trimmed.substring(idx + 1).trim()};
    }
}
