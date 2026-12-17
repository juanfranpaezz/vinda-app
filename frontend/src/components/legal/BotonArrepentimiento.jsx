/**
 * BotonArrepentimiento — Ley 24.240 Art 34 (Defensa del Consumidor)
 *
 * Stub component pre-cableado para V2.1+ cuando VINDA habilite pagos
 * directos B2C (Laura: membresías de clientes finales pagadas a través
 * de la plataforma).
 *
 * Ley 24.240 Art 34 + Resolución Sec. Comercio Interior 424/2020 obligan
 * a exhibir un "Botón de Arrepentimiento" visible en sitios que vendan
 * a consumidores finales, permitiendo ejercer revocación dentro de 10
 * días corridos sin necesidad de invocar causa.
 *
 * STATUS: deferred render (returns null) hasta que CEO active flag
 * V2.1+. La intención es mantener el wiring listo (componente + endpoint
 * stub) para activar con un solo flag cuando exista flujo de pago
 * consumer real, evitando re-revisión legal en último momento.
 *
 * Cuando se active:
 *  - mostrar como link visible en footer (no oculto en submenú)
 *  - texto exacto requerido por Res 424/2020: "Botón de Arrepentimiento"
 *  - debe abrir formulario que dispara POST /api/consumer-rights/withdraw
 *  - devolver acuse de recibo automático (email + comprobante on-screen)
 *
 * NO duplicate consent UX: este botón cubre CONSUMER PAYMENT WITHDRAWAL.
 * El derecho a borrar cuenta (Ley 25.326 Art 16) ya existe en
 * /client/account → "Eliminar mi cuenta" con grace period 30d. Distintos
 * derechos, distintas leyes.
 *
 * [UX-LOCK] deferred render — solo activar cuando exista flujo pago
 * directo B2C en VINDA. Antes de eso, el botón sería engañoso (no hay
 * compra que arrepentirse). Aprobado CEO 2026-04-24 (audit C03-06).
 */

import React from 'react';

/**
 * @param {object} props
 * @param {boolean} [props.enabled=false] — activar al habilitar pago consumer V2.1+
 */
export default function BotonArrepentimiento({ enabled = false }) {
  // Stub: deferred render hasta V2.1+. Cuando enabled=true, agregar JSX
  // con link visible cumpliendo Res 424/2020 (texto exacto + ubicación).
  if (!enabled) return null;

  // Placeholder UI mínimo para cuando se active. Diseño final pendiente
  // de PO + revisión lawyer (pregunta abogado §3 lista — cláusula B2B/B2C).
  return (
    <a
      href="/consumer-rights/withdraw"
      className="boton-arrepentimiento-link"
      aria-label="Botón de Arrepentimiento (Ley 24.240 Art 34)"
    >
      Botón de Arrepentimiento
    </a>
  );
}
