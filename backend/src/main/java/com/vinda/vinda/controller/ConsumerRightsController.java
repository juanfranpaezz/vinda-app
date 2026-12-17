package com.vinda.vinda.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * ConsumerRightsController — stub pre-cableado para V2.1+
 *
 * Cubre derechos del consumidor final (Ley 24.240 + Res 424/2020) que
 * recién se activan cuando VINDA habilite pagos directos B2C
 * (Laura V2.1+ membresías de clientes pagadas a través de la plataforma).
 *
 * Hoy NO hay flujo de cobro consumer-to-VINDA, por lo que el endpoint
 * devuelve 501 Not Implemented + payload explicativo. Esto permite:
 *  (a) responder a auditoría AAIP/Defensa Consumidor con evidencia
 *      de que el endpoint EXISTE y está documentado, no fue olvidado;
 *  (b) activar con un solo cambio (reemplazar el body) cuando llegue V2.1.
 *
 * Frontend correspondiente: BotonArrepentimiento.jsx (también stub deferred).
 *
 * NO confundir con:
 *  - AccountDataRightsController (ARCOPO Ley 25.326 — borrar cuenta, exportar
 *    datos personales). Esos derechos YA están implementados.
 *  - Este controller es ESPECÍFICO para revocación de COMPRAS (10 días Art 34
 *    Ley 24.240), distinto del derecho de supresión de datos personales.
 *
 * Ver auditoría C03-06 (AUDIT_CAT03_LEGAL_COMPLIANCE_2026-04-24.md).
 */
@Slf4j
@RestController
@RequestMapping("/api/consumer-rights")
@Tag(name = "Consumer Rights",
     description = "Derechos del consumidor final (Ley 24.240). Stub pre-cableado para V2.1+")
public class ConsumerRightsController {

    /**
     * Stub para Botón de Arrepentimiento (Ley 24.240 Art 34).
     *
     * Cuando V2.1+ habilite cobros directos B2C: reemplazar el cuerpo
     * por (1) validar consumer + transacción a revocar, (2) marcar
     * solicitud en BD, (3) disparar refund MP automático si está dentro
     * de 10 días corridos, (4) email confirmación al consumer + soporte@.
     *
     * Hoy: 501 Not Implemented documentado. El endpoint NO devuelve 404
     * porque el wiring existe — devolver 404 sugeriría que VINDA ignora
     * la obligación legal, lo cual sería peor en una auditoría.
     */
    @PostMapping("/withdraw")
    @Operation(summary = "Botón de Arrepentimiento — Ley 24.240 Art 34",
               description = "Stub: V2.1+ habilitará cuando exista cobro directo B2C")
    public ResponseEntity<Map<String, Object>> withdraw() {
        // [UX-LOCK] 501 intencional, no implementar hasta V2.1+ pago consumer.
        // Cambiar cuando exista flujo cobro B2C real. Audit C03-06.
        log.info("ConsumerRights.withdraw stub invoked — V2.1+ feature, not yet active");
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).body(Map.of(
                "status", "NOT_IMPLEMENTED",
                "message", "El Botón de Arrepentimiento estará disponible cuando VINDA habilite "
                        + "cobros directos a consumidores finales. Por ahora, los pagos se realizan "
                        + "directamente al negocio que prestó el servicio. Para reclamos, escribí a "
                        + "soporte@vinda.app o contactá al negocio donde realizaste la compra.",
                "legalReference", "Ley 24.240 Art 34 + Resolución Sec. Comercio Interior 424/2020",
                "contactEmail", "soporte@vinda.app",
                "version", "V2.1-pending"
        ));
    }
}
