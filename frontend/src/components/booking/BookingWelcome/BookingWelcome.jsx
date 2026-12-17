/**
 * BookingWelcome — V1.0 Laura SIN cobro VINDA (2026-05-22)
 *
 * Pantalla de bienvenida al inicio del flujo manual confirm. La VE clienta DESPUÉS
 * de responder el formulario filtro (BookingFormStep) y ANTES de elegir servicio.
 *
 * Marketing/psicología (R-46 — decisión non-obvious):
 *   La clienta de Laura (María, 38, primera vez consultando psicología, ansiosa) llegó
 *   por Instagram, abrió el link y respondió "tipo de consulta". ACÁ es la primera prueba
 *   de "esto es serio, no es scam". Por eso:
 *   - bookingWelcomeMessage del owner es el speech humano que ella curó (max 1000 chars).
 *     Es lo PRIMERO que la clienta lee. NO debe estar oculto debajo de otra UI.
 *   - Lista de servicios contextualizada — NO un catálogo frío, sino "esto es lo que hacemos".
 *   - CTA "Continuar a la reserva" > "Reservar turno" — "continuar" implica que ya estamos
 *     en medio de un proceso (el form ya lo arrancó). "Reservar" reset cognitivo
 *     que pierde la energía narrativa que llevamos.
 *
 * Fallbacks (R-46 — orden importa):
 *   1. company.bookingWelcomeMessage (configurable owner-side, anti-hardcode)
 *   2. company.description (fallback razonable si owner no configuró bienvenida — la
 *      description ya describe el negocio, OK como bienvenida genérica)
 *   3. null → solo título + lista de servicios + CTA (sin párrafo descriptivo)
 *
 * Empty states:
 *   - services=[] o services=null → sección "Nuestros servicios" oculta (graceful)
 *   - Toda la UI principal sigue renderizando si bookingWelcomeMessage Y description
 *     son null Y services está vacío — el CTA "Continuar" siempre presente.
 *
 * NO usa Modal — está embedded dentro del BranchBookingModal padre (el modal padre
 * ya provee overlay/focus trap/close button).
 */
// R-46: NO usamos prop-types (dep NO instalada en el proyecto — verificado 2026-05-22).
// El contrato de props vive en el JSDoc del componente arriba. Si en V1.1 el proyecto
// agrega prop-types, este archivo + ProfessionalStep + BookingSuccessTentative pueden
// re-agregar PropTypes.shape().
import React from 'react';
import Button from '../../ui/Button';
import './BookingWelcome.css';

const BookingWelcome = ({ company, onContinue }) => {
  // R-46: priority chain configurable > fallback razonable > omit graceful.
  // No hardcodeamos "Bienvenido a {company.name}" como default — eso es fabricar
  // contenido que el owner no escribió (R-51 violation if applied to mock).
  const welcomeMessage = company?.bookingWelcomeMessage || company?.description || null;

  const services = Array.isArray(company?.services) ? company.services : [];

  return (
    <div className="booking-welcome">
      {/* Título — usa el nombre real de la empresa configurada (anti-hardcode) */}
      <h2 className="booking-welcome__title">{company?.name || 'Reserva tu turno'}</h2>

      {/* Mensaje configurable o fallback a description. Solo renderiza si hay contenido
          real — no mostramos placeholders fabricados.
          [UX-LOCK] white-space: pre-wrap preserva los párrafos del owner (Laura escribe
          en su voz, con saltos de línea intencionales). NO usamos dangerouslySetInnerHTML
          (XSS defense-in-depth — el owner es trusted source pero plain text es más seguro). */}
      {welcomeMessage && (
        <p className="booking-welcome__message">{welcomeMessage}</p>
      )}

      {/* Lista de servicios — solo si hay servicios. Empty state graceful (omit). */}
      {services.length > 0 && (
        <section className="booking-welcome__services">
          <h3 className="booking-welcome__services-title">Nuestros servicios</h3>
          <ul className="booking-welcome__services-list">
            {services.map((s) => (
              <li key={s.id} className="booking-welcome__service-item">
                <span className="booking-welcome__service-name">{s.name}</span>
                {s.durationMinutes && (
                  <span className="booking-welcome__service-duration">
                    {s.durationMinutes} min
                  </span>
                )}
              </li>
            ))}
          </ul>
        </section>
      )}

      {/* CTA principal — "Continuar" en lugar de "Reservar turno" para preservar
          la energía narrativa (R-46: la clienta ya empezó el proceso en BookingFormStep). */}
      <div className="booking-welcome__actions">
        <Button variant="primary" onClick={onContinue}>
          Continuar a la reserva
        </Button>
      </div>
    </div>
  );
};

// Contract (sin prop-types):
//   company: { name, bookingWelcomeMessage?, description?, services?: [{id, name, durationMinutes?}] }
//   onContinue: () => void

export default BookingWelcome;
