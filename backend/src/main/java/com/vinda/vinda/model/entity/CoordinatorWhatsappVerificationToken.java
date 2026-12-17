package com.vinda.vinda.model.entity;

import com.vinda.vinda.utils.TimezoneUtils;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Token de verificación del WhatsApp del coordinador de una empresa.
 *
 * Espejo del patrón {@link EmailVerificationToken}: SHA-256 hex de un código 6 dígitos,
 * TTL acotado, max attempts, cooldown de resend.
 *
 * Diferencias deliberadas vs EmailVerificationToken:
 *   - El discriminador es company_id (NO user_id). Un OWNER puede tener N empresas; cada
 *     empresa tiene su propio coordinador y su propio token de verificación.
 *   - TTL más corto (10 min vs 15 min email): cada OTP por WhatsApp cuesta plata a Meta;
 *     ventanas más cortas = menos abuse surface + UX más simple (el código sigue fresco
 *     en el inbox).
 *   - phone_e164 guardado en el token (NO derivable de la company porque el owner puede
 *     estar verificando un número que aún NO persistió en Company.coordinatorWhatsapp).
 *
 * Lifecycle:
 *   1. Owner pide "verificar WA del coordinador" → service borra token previo de esa
 *      empresa (si hay), genera código, guarda SHA-256 hex, manda WA al teléfono.
 *   2. Owner ingresa código en la modal → service compara hash, si OK marca usedAt y
 *      persiste Company.coordinatorWhatsappVerified=true + coordinatorWhatsapp=phone_e164.
 *   3. Cada wrong attempt incrementa attempts. attempts >= MAX → token "quemado" (used_at
 *      set con semántica burned), debe pedir resend.
 *   4. Cron limpia expired tokens (similar a EmailVerification.purgeExpiredTokens).
 *
 * @since 2026-05-29 (Q-Coordinator-Verify flow)
 */
@Entity
@Table(name = "coordinator_whatsapp_verification_tokens",
       indexes = {
           // company_id es el discriminador principal: lookup "¿hay un token activo para esta empresa?"
           @Index(name = "idx_cwvt_company", columnList = "company_id"),
           @Index(name = "idx_cwvt_expires", columnList = "expires_at")
       })
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CoordinatorWhatsappVerificationToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Empresa dueña del token. Discriminador principal: cada empresa puede tener a lo sumo
     * UN token activo en vuelo (los previos se borran al pedir un código nuevo).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /**
     * SHA-256 hex (64 chars) del código 6 dígitos.
     * length=128 mantenido por simetría con EmailVerificationToken para evitar mismatch
     * si en el futuro se migra el algoritmo. Nunca guardar el código en plano.
     */
    @Column(nullable = false, length = 128, name = "token_hash")
    private String tokenHash;

    /**
     * Número de teléfono al que se mandó este OTP en formato E.164.
     * Se guarda explícitamente (no se deriva de Company) porque el owner puede estar
     * verificando un número distinto al ya persistido en Company.coordinatorWhatsapp.
     * El verify exitoso recién persiste este número en Company.
     */
    @Column(nullable = false, length = 20, name = "phone_e164")
    private String phoneE164;

    /**
     * userId del candidato seleccionado en el dropdown al pedir el código.
     * Persistido para auditoría + para que el verify exitoso pueda setear
     * Company.coordinatorUserId sin necesidad de re-validar pertenencia.
     */
    @Column(nullable = false, name = "user_id")
    private Long userId;

    @Column(nullable = false, name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "used_at")
    private LocalDateTime usedAt;

    /**
     * Failed verify attempts. attempts >= MAX → token quemado (set usedAt sentinel).
     * 5 attempts × 1M códigos = 5e-6 brute-force success per token, combinado con TTL 10min
     * + rate-limit de resend = surface microscópica.
     */
    @Column(nullable = false, name = "attempts")
    @Builder.Default
    private Integer attempts = 0;

    /**
     * Timestamp del último resend (cooldown 60s entre resends, layer UX).
     * Layer cost-protection es el rate-limit /hour del controller (M-08 — TODO).
     */
    @Column(name = "last_resend_at")
    private LocalDateTime lastResendAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    public boolean isExpired() {
        return TimezoneUtils.nowDateTimeFallback().isAfter(expiresAt);
    }

    public boolean isUsed() {
        return usedAt != null;
    }
}
