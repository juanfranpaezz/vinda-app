package com.vinda.vinda.model.dto.professional;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * Resumen del dashboard "Mis cobros" del profesional empleado.
 *
 * <p>Incluye KPIs cards (totales del periodo) + tabla de filas detalladas. Bajo modelo Laura,
 * el profesional empleado SOLO ve sus cobros del resto (la seña va al owner — no es relevante para el profesional
 * salvo como informativo de qué turnos tuvieron seña pagada).
 *
 * LF-7 Q4=A (2026-05-16).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfessionalPayoutSummaryDTO {

    // ==== KPIs ====
    /** Total cobrado por el profesional en el periodo (suma de saldos restantes APPROVED). */
    private BigDecimal totalCobradoEnPeriodo;

    /** Total pendiente de cobrar (saldos restantes con status PENDING + appointments futuros con remaining > 0). */
    private BigDecimal totalPendiente;

    /** Total en disputa/refundeado/charged_back (suma de remainingAmount de status REFUNDED/IN_MEDIATION/CHARGED_BACK). */
    private BigDecimal totalEnDisputa;

    /** Cantidad de turnos APPROVED en el periodo. */
    private Integer cantidadTurnosCobrados;

    /** Cantidad de turnos pendientes de cobro en el periodo. */
    private Integer cantidadTurnosPendientes;

    // ==== Tabla ====
    /** Lista de filas detalladas (un appointment por fila). */
    private List<ProfessionalPayoutRowDTO> rows;
}
