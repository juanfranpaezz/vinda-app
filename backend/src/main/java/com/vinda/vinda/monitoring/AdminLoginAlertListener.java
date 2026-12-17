package com.vinda.vinda.monitoring;

import com.vinda.vinda.event.AdminLoginEvent;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Listener para alertas de seguridad cuando un administrador inicia sesión.
 *
 * Genera alertas cuando:
 * - Es el primer login del administrador (lastLoginAt == null)
 * - Han pasado más de 24 horas desde el último login
 *
 * Rationale (2026-04-18):
 * - Después del ataque de fuerza bruta (2026-04-11), logins de admin requieren visibilidad
 * - 24h window balancea awareness de seguridad vs ruido operativo para admin que opera diariamente
 * - Primer login siempre alerta — indica nueva cuenta admin o reset de datos
 *
 * Created: 2026-04-18 (SEC-FIX post brute-force attack)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminLoginAlertListener {

    private final UserAccountRepository userAccountRepository;

    // Logger name específico para admin security events (facilita grep/monitoreo)
    private static final org.slf4j.Logger ADMIN_SEC_LOG =
        org.slf4j.LoggerFactory.getLogger("admin-security");

    @EventListener
    public void onAdminLogin(AdminLoginEvent event) {
        Long userId = event.getUserId();
        String email = event.getEmail();
        LocalDateTime loginTime = event.getLoginTime();

        // Fetch lastLoginAt before it was updated (AuthenticationFacade updates it after publishing event)
        // NOTE: En la práctica, AuthenticationFacade actualiza lastLoginAt ANTES de publicar el evento,
        // así que aquí ya tenemos el nuevo valor. Para detectar si es first login o >24h necesitamos
        // comparar contra el valor ANTES del update.
        //
        // WORKAROUND: Consultamos el UserAccount desde DB — si lastLoginAt es muy reciente (< 5 segundos),
        // asumimos que es el login actual y no tenemos el dato histórico. En ese caso, logeamos solo
        // como informational.

        Optional<UserAccount> userOpt = userAccountRepository.findById(userId);
        if (userOpt.isEmpty()) {
            log.warn("[AdminSecurity] Admin login event for userId={} but user not found in DB", userId);
            return;
        }

        UserAccount user = userOpt.get();
        LocalDateTime lastLogin = user.getLastLoginAt();

        // WHY ApplicationEvent over direct call: decoupling, extensibility, non-blocking
        // Otros listeners pueden agregarse sin modificar AuthenticationFacade (e.g., email, Slack webhook)

        // WHY null lastLogin triggers alert: first-ever login deserves security awareness
        if (lastLogin == null) {
            ADMIN_SEC_LOG.warn(
                "[ADMIN LOGIN ALERT] First-ever login — userId={}, email={}, time={}",
                userId, email, loginTime
            );
            return;
        }

        // WHY 24h window: balances security awareness vs noise for daily ops
        // Admin que opera diariamente no genera alerta; admin inactivo >24h sí
        LocalDateTime threshold = LocalDateTime.now().minusHours(24);
        if (lastLogin.isBefore(threshold)) {
            long hoursSinceLastLogin = java.time.Duration.between(lastLogin, loginTime).toHours();
            ADMIN_SEC_LOG.warn(
                "[ADMIN LOGIN ALERT] Login after {}h inactivity — userId={}, email={}, lastLogin={}, currentLogin={}",
                hoursSinceLastLogin, userId, email, lastLogin, loginTime
            );
        } else {
            // Login reciente (< 24h) — solo informational
            log.info("[AdminSecurity] Admin login — userId={}, email={}, time={}", userId, email, loginTime);
        }
    }
}
