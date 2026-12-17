import React from 'react';
import VirtualSessionBadge from '../ui/VirtualSessionBadge';

/**
 * Tarjeta de turno dentro del chat de VINDA AI.
 * Muestra detalles del turno y botones Confirmar/Cambiar.
 * Si el turno es virtual (card.isVirtual o card.streamingUrl presente),
 * muestra el link de sesión con VirtualSessionBadge.
 */
const AppointmentCard = ({ card, onConfirm, onChange }) => {
  if (!card || card.type !== 'appointment') return null;

  const formattedDate = (() => {
    try {
      const d = new Date(card.dateTime);
      return d.toLocaleDateString('es-AR', {
        weekday: 'long',
        day: 'numeric',
        month: 'long',
      }) + ' a las ' + d.toLocaleTimeString('es-AR', {
        hour: '2-digit',
        minute: '2-digit',
      });
    } catch {
      return card.dateTime;
    }
  })();

  return (
    <div className="vindaai-appointment-card">
      <div className="vindaai-appointment-card__header">Turno disponible</div>
      <div className="vindaai-appointment-card__body">
        <div className="vindaai-appointment-card__row">
          <span className="vindaai-appointment-card__label">Servicio</span>
          <span className="vindaai-appointment-card__value">{card.serviceName}</span>
        </div>
        <div className="vindaai-appointment-card__row">
          <span className="vindaai-appointment-card__label">Profesional</span>
          <span className="vindaai-appointment-card__value">{card.professional}</span>
        </div>
        <div className="vindaai-appointment-card__row">
          <span className="vindaai-appointment-card__label">Sucursal</span>
          <span className="vindaai-appointment-card__value">{card.location}</span>
        </div>
        <div className="vindaai-appointment-card__row">
          <span className="vindaai-appointment-card__label">Fecha</span>
          <span className="vindaai-appointment-card__value">{formattedDate}</span>
        </div>
        <div className="vindaai-appointment-card__row">
          <span className="vindaai-appointment-card__label">Precio</span>
          <span className="vindaai-appointment-card__value vindaai-appointment-card__price">{card.price}</span>
        </div>
      </div>
      {/* Link sesión virtual — visible cuando el turno es virtual.
          card.isVirtual viene del backend cuando branch.isVirtual=true.
          Si el turno es virtual pero el dueño aún no cargó el link (streamingUrl vacío),
          VirtualSessionBadge muestra el empty state explicativo. */}
      {(card.isVirtual || card.streamingUrl) && (
        <VirtualSessionBadge url={card.streamingUrl || null} />
      )}

      <div className="vindaai-appointment-card__actions">
        <button
          className="vindaai-appointment-card__btn vindaai-appointment-card__btn--confirm"
          onClick={() => onConfirm?.(card)}
        >
          Confirmar
        </button>
        <button
          className="vindaai-appointment-card__btn vindaai-appointment-card__btn--change"
          onClick={() => onChange?.(card)}
        >
          Cambiar
        </button>
      </div>
    </div>
  );
};

export default AppointmentCard;
