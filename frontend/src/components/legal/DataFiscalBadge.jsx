/**
 * DataFiscalBadge — ARCA (ex-AFIP) F960 compliance badge
 *
 * Legal requirement (Monotributista): every Argentine entity that sells goods
 * or services online must display the fiscal consultation badge linking to the
 * official ARCA fiscal consultation page for that CUIT.
 * Source: AFIP RG 1415/2003 (still in force). AFIP was renamed ARCA by
 * Decreto 595/2024 (July 2024). The old afip.gob.ar/genericos/dataFiscal URL
 * now returns 404 — replaced by the ARCA padron constancia service.
 *
 * CUIT hardcoded to VINDA's monotributo CUIT (20-45500278-9, active since 2026-04-01).
 * Update only when company structure changes and ARCA issues a new CUIT.
 *
 * Placement: footer of every public commercial page (Landing, Pricing, Billing).
 */

import React from 'react';
import './DataFiscalBadge.css';

// 2026-05-12: AFIP/ARCA borró la imagen `https://www.afip.gob.ar/sitio/images/ARCA.png`
// (devuelve ERR_FAILED). El componente ahora renderiza un badge text-based estilizado con
// CSS — cero dependencia de URLs externas que AFIP cambia sin aviso. RG 1415/2003 NO exige
// usar la imagen oficial, solo que el badge linkee a la constancia del CUIT.
//
// Para volver a usar imagen externa en el futuro: agregar `ARCA_BADGE_URL` + restaurar
// el `<img>` en el JSX. Antes verificar 200 OK contra la URL nueva.

// Query param format: CUIT without hyphens per ARCA/AFIP spec
const CUIT = '20455002789';

// Constancia de Inscripción en el Padrón — official ARCA replacement for dataFiscal.
// Old URL: https://www.afip.gob.ar/genericos/dataFiscal/?cuit=XXXX (404 since ARCA rename).
// New URL: https://seti.afip.gob.ar/padron-puc-constancia-internet/ConsultaConstanciaAction.do
// Verified 200 OK on 2026-04-25. Found via ARCA landing page (/landing/default.asp).
const ARCA_CONSULTA_URL = `https://seti.afip.gob.ar/padron-puc-constancia-internet/ConsultaConstanciaAction.do?accion=consultarConstancia&nroDoc=${CUIT}`;

/**
 * @param {object} props
 * @param {'light' | 'dark'} [props.theme='dark'] - 'dark' for dark footers (Landing/Pricing),
 *   'light' for light-background pages (BillingPage inside owner panel).
 */
export default function DataFiscalBadge({ theme = 'dark' }) {
  return (
    <div
      className={`data-fiscal-badge data-fiscal-badge--${theme}`}
      title="Datos Fiscales — ARCA (ex-AFIP)"
    >
      <a
        href={ARCA_CONSULTA_URL}
        target="_blank"
        rel="noopener noreferrer"
        aria-label="Consultar datos fiscales de VINDA en ARCA"
        className="data-fiscal-badge__link"
      >
        {/* Badge text-based — reemplaza la imagen ARCA.png 404 del CDN AFIP (ver comentario arriba) */}
        <span className="data-fiscal-badge__label">Datos Fiscales</span>
        <span className="data-fiscal-badge__brand">ARCA</span>
      </a>
    </div>
  );
}
