package com.vinda.vinda.model.dto.professional;

import com.vinda.vinda.model.enums.OnlinePaymentStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Una fila del dashboard "Mis cobros" del profesional empleado.
 *
 * <p>Representa un appointment + qué cobró el profesional (seña o resto) y a qué cuenta fue.
 * Bajo modelo Laura: seña SIEMPRE va al owner, resto VA al profesional cuando split activo + Q2=A no aplica.
 *
 * <p>El campo {@code depositRecipient} muestra a quién fue la seña (típicamente OWNER bajo modelo Laura),
 * y {@code remainingRecipient} a quién fue el resto (típicamente PROFESSIONAL bajo modelo Laura).
 *
 * LF-7 Q4=A (2026-05-16).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfessionalPayoutRowDTO {
    private Long appointmentId;
    private LocalDate date;
    private LocalTime startTime;
    private String clientName;
    private String serviceName;

    /** Monto de seña pagado por el cliente (BigDecimal o null si no aplicaba seña). */
    private BigDecimal depositAmount;

    /** Estado del pago de la seña: APPROVED, PENDING, REJECTED, etc. */
    private OnlinePaymentStatus depositStatus;

    /** Quién cobró la seña: "OWNER" (modelo Laura), "PROFESSIONAL", o null si no se cobró. */
    private String depositRecipient;

    /** Fecha aprobación de la seña. */
    private LocalDateTime depositApprovedAt;

    /** Monto del saldo restante (priceAtBooking - depositAmount). */
    private BigDecimal remainingAmount;

    /** Estado del saldo restante. */
    private OnlinePaymentStatus remainingStatus;

    /** Quién cobra/cobró el saldo restante: "OWNER" o "PROFESSIONAL". */
    private String remainingRecipient;

    /** Fecha aprobación saldo restante. */
    private LocalDateTime remainingApprovedAt;

    /** Plazo límite del saldo restante (referencia para "Pendiente vence en X días"). */
    private LocalDateTime remainingDeadline;
}
