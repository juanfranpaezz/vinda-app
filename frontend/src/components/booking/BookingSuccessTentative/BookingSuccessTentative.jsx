/**
 * BookingSuccessTentative — V1.0 Laura SIN cobro VINDA (2026-05-22)
 *
 * Pantalla final del flujo manual confirm. La clienta acaba de completar su reserva,
 * el backend creó el Appointment en status=PENDING con manualPendingConfirm=true,
 * y ahora le mostramos: (a) confirmación visual de que la reserva entró, (b) speech
 * configurable del owner explicando los próximos pasos, (c) info de la coordinadora.
 *
 * CONTEXTO CRÍTICO DE NEGOCIO (R-46 — decisión non-obvious):
 *   Esta pantalla es la MÁS sensible de todo el flujo. La clienta esperaba CONFIRMACIÓN
 *   pero recibe "en espera". Sin un speech humano explícito, lee como RECHAZO. La diferencia
 *   entre "te confirmamos en 24h" y "tu reserva está pendiente" es ENORME emocionalmente:
 *   - Primera lee como continuación normal de un proceso humano.
 *   - Segunda lee como gatekeeping burocrático ("¿me van a aceptar o no?").
 *
 *   Por eso:
 *   - Título: "Recibimos tu reserva" — NO "Reserva pendiente" (rechazo connotativo).
 *   - Subtítulo: "Estamos coordinando tu turno" — proceso humano en curso, no espera pasiva.
 *   - Speech del owner (postBookingMessage) es OBLIGATORIAMENTE visible cuando existe — es
 *     el speech que Laura escribió específicamente para este momento (24h hábiles, Andy llama, etc).
 *
 * SIN BOTÓN WA.ME (CEO directive 2026-05-18):
 *   Mostramos coordinatorName + coordinatorWhatsapp como TEXTO INFORMATIVO únicamente.
 *   NO renderizamos <a href="wa.me/..."> en esta pantalla. El motivo es UX deliberado:
 *   Andy (coordinadora) INICIA el contacto vía WhatsApp en 24h. Si la clienta tuviera
 *   un botón "Escribir a Andy" sentiría presión para escribir primero, rompiendo el
 *   diseño operativo de Laura. La clienta espera, Andy llama. Punto.
 *
 *   (El botón wa.me SÍ existe en el panel Andy → cliente — pero ese es EJE 16, fuera
 *   del scope de esta sesión IMPL.)
 *
 * SIN BOTÓN "Agregar al calendario" V1.0:
 *   El turno está en PENDING. No tiene sentido agregar al calendario un turno que
 *   todavía no fue confirmado por Andy. V1.1 podrá agregar el botón post-confirmación
 *   vía email/notification al cliente cuando Andy haga click en "Confirmar".
 */
// R-46: sin prop-types (dep NO instalada — verificado 2026-05-22). Contrato en JSDoc abajo.
import React from 'react';
import './BookingSuccessTentative.css';

const BookingSuccessTentative = ({ appointment }) => {
  if (!appointment) return null;

  // Datos normalizados — el AppointmentResponseDTO trae snake_case en algunos campos
  // y camelCase en otros (legacy). Defensive read con fallbacks.
  const serviceName = appointment.serviceName || appointment.service?.name || null;
  const professionalName = appointment.professionalName || appointment.professional?.fullName || null;
  const date = appointment.date || null;
  const time = appointment.time || appointment.startTime || null;
  const postBookingMessage = appointment.postBookingMessage || null;
  const coordinatorName = appointment.coordinatorName || null;
  const coordinatorWhatsapp = appointment.coordinatorWhatsapp || null;

  // Formato fecha en español. Si la fecha está malformada (raro), mostramos el string crudo.
  const formattedDate = (() => {
    if (!date) return null;
    try {
      const d = new Date(date);
      if (isNaN(d.getTime())) return date;
      return d.toLocaleDateString('es-AR', {
        weekday: 'long',
        day: 'numeric',
        month: 'long',
      });
    } catch {
      return date;
    }
  })();

  return (
    <div className="booking-success-tentative" role="region" aria-label="Confirmación de reserva tentativa">
      {/* Icono check — SVG inline para evitar dependencia emoji + soportar tema dark/light */}
      <div className="booking-success-tentative__icon" aria-hidden="true">
        <svg
          xmlns="http://www.w3.org/2000/svg"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth="2.5"
          strokeLinecap="round"
          strokeLinejoin="round"
          width="48"
          height="48"
        >
          <path d="M22 11.08V12a10 10 0 1 1-5.93-9.14" />
          <polyline points="22 4 12 14.01 9 11.01" />
        </svg>
      </div>

      {/* [UX-LOCK] Título "Recibimos tu reserva" — NO "Reserva pendiente" (lee como rechazo).
          [UX-LOCK] Subtítulo "Estamos coordinando" — proceso humano vs gatekeeping burocrático.
          Ambos son decisiones de marketing/psicología validadas con CEO 2026-05-18. */}
      <h2 className="booking-success-tentative__title">Recibimos tu reserva</h2>
      <p className="booking-success-tentative__subtitle">
        Estamos coordinando tu turno.
      </p>

      {/* Detalles de la reserva — solo los datos que el cliente ya conoce (los puso él) */}
      {(serviceName || professionalName || formattedDate) && (
        <dl className="booking-success-tentative__details">
          {serviceName && (
            <div className="booking-success-tentative__detail-row">
              <dt className="booking-success-tentative__detail-label">Servicio</dt>
              <dd className="booking-success-tentative__detail-value">{serviceName}</dd>
            </div>
          )}
          {professionalName && (
            <div className="booking-success-tentative__detail-row">
              <dt className="booking-success-tentative__detail-label">Profesional</dt>
              <dd className="booking-success-tentative__detail-value">{professionalName}</dd>
            </div>
          )}
          {formattedDate && (
            <div className="booking-success-tentative__detail-row">
              <dt className="booking-success-tentative__detail-label">Fecha</dt>
              <dd className="booking-success-tentative__detail-value">
                {formattedDate}{time ? ` a las ${time}` : ''}
              </dd>
            </div>
          )}
        </dl>
      )}

      {/* Speech configurable del owner (postBookingMessage). OBLIGATORIO visible cuando existe.
          white-space: pre-wrap preserva los párrafos del speech (Laura escribe en su voz).
          Plain text — NO dangerouslySetInnerHTML (XSS defense-in-depth). */}
      {postBookingMessage && (
        <div className="booking-success-tentative__speech">
          <p>{postBookingMessage}</p>
        </div>
      )}

      {/* Info coordinadora — SOLO texto, SIN botón wa.me (CEO directive — Andy inicia contacto).
          Renderiza solo si hay coordinatorName configurado. coordinatorWhatsapp es opcional
          adicional — si está, se muestra el número como info, pero NO es link clickable. */}
      {coordinatorName && (
        <div className="booking-success-tentative__coordinator">
          <p className="booking-success-tentative__coordinator-text">
            {coordinatorName} se va a poner en contacto con vos.
            {coordinatorWhatsapp && (
              <>
                {' '}
                <span className="booking-success-tentative__coordinator-wa">
                  WhatsApp: {coordinatorWhatsapp}
                </span>
              </>
            )}
          </p>
        </div>
      )}
    </div>
  );
};

// Contract:
//   appointment: {
//     serviceName? | service?: {name},
//     professionalName? | professional?: {fullName},
//     date?, time?, startTime?,
//     postBookingMessage?, coordinatorName?, coordinatorWhatsapp?
//   }

export default BookingSuccessTentative;
