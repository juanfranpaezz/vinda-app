package com.vinda.vinda.config;

import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AccountRole;
import com.vinda.vinda.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Arrays;

/**
 * Production-safe admin seeder con self-healing password sync + promoción idempotente.
 *
 * Refactor 2026-04-27 (REFACTOR_ROLES_PLAN_2026-04-27 Bloque H #4): seeder mejorado.
 * Antes solo creaba la cuenta si NO existía. Ahora también:
 *   - Si la cuenta existe pero su {@code role != AccountRole.ADMIN} → la promueve a ADMIN.
 *   - Si la cuenta existe + ADMIN_SEED_PASSWORD está seteado + hash no matchea → updatea hash.
 *   - Si la cuenta no existe → la crea con AccountRole.ADMIN directamente.
 *
 * Esto resuelve el chicken-and-egg post-drop-DB: vindaappteam@gmail.com puede registrarse
 * via /api/auth/register (queda como USER), y al próximo restart el seeder lo promueve.
 *
 * W1-H-02 (2026-05-08 audit): @Profile("!prod") — dev/test fallback password "REDACTED_DEV_ADMIN_PASSWORD"
 * must NOT run in prod even if ADMIN_SEED_PASSWORD is unset. In prod, admin creation is handled
 * by a separate mechanism or by manually setting ADMIN_SEED_PASSWORD before first deploy.
 *
 * Password resolution:
 *   1. ADMIN_SEED_PASSWORD env var (mandatory in prod)
 *   2. Fallback "REDACTED_DEV_ADMIN_PASSWORD" only in non-prod profiles (dev / test)
 *
 * Order(0) ensures this runs before DataSeeder (Order defaults to Integer.MAX_VALUE).
 */
@Slf4j
@Component
@Order(0)
@Profile("!prod") // W1-H-02: prevent known-password fallback from running in production
@RequiredArgsConstructor
public class AdminSeeder implements CommandLineRunner {

    // SEC-FIX-2026-04-18: Changed from predictable admin@vinda.com to CEO's actual email
    // after brute-force attack on 2026-04-11. Never use generic admin@ emails.
    private static final String ADMIN_EMAIL = "vindaappteam@gmail.com";
    private static final String DEV_FALLBACK_PASSWORD = "REDACTED_DEV_ADMIN_PASSWORD";

    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final Environment environment;

    @Value("${ADMIN_SEED_PASSWORD:}")
    private String adminSeedPassword;

    @Override
    public void run(String... args) {
        String password = resolvePassword();

        userAccountRepository.findByEmail(ADMIN_EMAIL).ifPresentOrElse(
            existing -> {
                boolean dirty = false;

                // Refactor 2026-04-27 (Bloque H #4): si la cuenta existe pero NO es ADMIN
                // (registrada via /api/auth/register como USER), la promovemos. Idempotente.
                if (existing.getRole() != AccountRole.ADMIN) {
                    log.info("[AdminSeeder] Promoting existing account {} from {} to ADMIN",
                            ADMIN_EMAIL, existing.getRole());
                    existing.setRole(AccountRole.ADMIN);
                    dirty = true;
                }

                // Self-healing password: ADMIN_SEED_PASSWORD seteado y hash no matchea.
                if (password != null && !passwordEncoder.matches(password, existing.getPasswordHash())) {
                    existing.setPasswordHash(passwordEncoder.encode(password));
                    log.info("[AdminSeeder] Admin account password updated from ADMIN_SEED_PASSWORD env var: {}", ADMIN_EMAIL);
                    dirty = true;
                }

                if (dirty) {
                    userAccountRepository.save(existing);
                } else {
                    log.info("[AdminSeeder] Admin account {} already in correct state — skipping.", ADMIN_EMAIL);
                }
            },
            () -> {
                // Account does not exist — create it.
                if (password == null) {
                    log.error("[AdminSeeder] ADMIN_SEED_PASSWORD is not set and the active profile is 'prod'. " +
                              "Set the environment variable and restart. Admin account NOT created.");
                    return;
                }

                userAccountRepository.save(UserAccount.builder()
                        .email(ADMIN_EMAIL)
                        .passwordHash(passwordEncoder.encode(password))
                        .fullName("Admin VINDA")
                        .role(AccountRole.ADMIN)
                        .isActive(true)
                        .emailVerified(true)
                        .emailVerifiedAt(LocalDateTime.now())
                        .build());

                log.info("[AdminSeeder] Admin account created: {} (role=ADMIN)", ADMIN_EMAIL);
            }
        );
    }

    /**
     * Returns the password to use, or null if running in prod without an env var.
     */
    private String resolvePassword() {
        if (adminSeedPassword != null && !adminSeedPassword.isBlank()) {
            return adminSeedPassword;
        }
        boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        if (isProd) {
            return null; // hard block — no fallback in prod
        }
        log.warn("[AdminSeeder] ADMIN_SEED_PASSWORD not set — using dev fallback password. " +
                 "Never deploy to prod without this env var.");
        return DEV_FALLBACK_PASSWORD;
    }
}
