package com.vinda.vinda.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/**
 * Evento publicado cuando un ADMINISTRATOR realiza login.
 *
 * Aplica Observer Pattern - permite desacoplar la lógica de alertas de seguridad
 * de la lógica de autenticación principal.
 *
 * Created: 2026-04-18 (post brute-force attack hardening)
 */
@Getter
public class AdminLoginEvent extends ApplicationEvent {

    private final Long userId;
    private final String email;
    private final java.time.LocalDateTime loginTime;

    public AdminLoginEvent(Object source, Long userId, String email, java.time.LocalDateTime loginTime) {
        super(source);
        this.userId = userId;
        this.email = email;
        this.loginTime = loginTime;
    }
}
