package com.vinda.vinda.model.dto.company.settings;

import java.time.LocalDateTime;

/**
 * Respuesta del POST send-code.
 *
 *   status           — "SENT" si el WA salió, "COOLDOWN" si se pidió reenvío dentro de los 60s
 *                      desde el último, "WA_DISABLED" si el sistema no tiene config Meta (dev mode).
 *   maskedPhone      — número con últimos 4 dígitos visibles (ej "+5491********5678"). Frontend
 *                      lo muestra al usuario en la modal: "Mandamos el código a {maskedPhone}".
 *   cooldownSeconds  — segundos a esperar antes de pedir resend. Frontend bloquea botón resend.
 *   expiresAt        — cuándo expira el OTP (10 min después del send). Frontend muestra countdown.
 *
 * SECURITY R1: NO devolvemos el número completo (el owner ya lo escribió, pero esto reduce
 * el shoulder-surfing risk + simetría con SECURITY R1 que ya excluye coordinatorWhatsapp
 * del GET /manual-confirm).
 */
public record CoordinatorSendCodeResponse(
        String status,
        String maskedPhone,
        Integer cooldownSeconds,
        LocalDateTime expiresAt
) {}
