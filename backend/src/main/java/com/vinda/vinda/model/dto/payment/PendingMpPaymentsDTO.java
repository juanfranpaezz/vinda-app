package com.vinda.vinda.model.dto.payment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Respuesta del endpoint GET /api/integrations/mercadopago/pending-payments.
 *
 * Devuelve cuántos turnos tienen seña PENDING de cobro vía MercadoPago y
 * el monto total acumulado. Se usa en el modal de confirmación al desconectar
 * MP para que el owner sepa cuántos cobros quedarían "en limbo".
 *
 * Si la empresa no tiene MP conectado, el servicio devuelve count=0 / totalAmount=0
 * en lugar de un error, para que el modal no bloquee el flujo de desconexión.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PendingMpPaymentsDTO {

    /**
     * Cantidad de turnos con onlinePaymentStatus = PENDING y proveedor MercadoPago.
     * Puede ser 0 si no hay pendientes.
     */
    private int count;

    /**
     * Suma de onlinePaymentAmount de esos turnos en ARS.
     * 0 si count = 0 o si los montos son null (turnos legacy).
     */
    private BigDecimal totalAmount;

    /**
     * Moneda del monto acumulado. Siempre "ARS" para MercadoPago Argentina.
     * Constante por ahora — si MP soporta multi-moneda en el futuro, este campo lo expresa.
     */
    private String currency;
}
