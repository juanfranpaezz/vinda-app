import React, { useState } from 'react';
import RatingStars from './RatingStars';
import { createRating } from '../../services/api/ratingAPI';
import { showToast } from '../../utils/showToast';
import './RatingModal.css';

/**
 * Modal para calificar un turno completado.
 * Tres dimensiones independientes: profesional, sucursal, servicio.
 * El cliente puede calificar una, dos o las tres dimensiones.
 */
const RatingModal = ({ appointment, onClose, onSuccess }) => {
  const [ratings, setRatings] = useState({
    professionalRating: 0,
    branchRating: 0,
    serviceRating: 0,
    comment: '',
  });
  const [submitting, setSubmitting] = useState(false);

  const setField = (field, value) =>
    setRatings((prev) => ({ ...prev, [field]: value }));

  const handleSubmit = async (e) => {
    e.preventDefault();

    const hasAtLeastOne =
      ratings.professionalRating > 0 ||
      ratings.branchRating > 0 ||
      ratings.serviceRating > 0;

    if (!hasAtLeastOne) {
      showToast('Calificá al menos una dimensión (profesional, sucursal o servicio)', 'warning');
      return;
    }

    setSubmitting(true);
    try {
      await createRating({
        appointmentId: appointment.id,
        professionalRating: ratings.professionalRating || null,
        branchRating: ratings.branchRating || null,
        serviceRating: ratings.serviceRating || null,
        comment: ratings.comment.trim() || null,
      });
      showToast('¡Gracias por tu calificación! Tu opinión ayuda a mejorar el servicio.', 'success');
      onSuccess?.();
      onClose();
    } catch (err) {
      showToast(err.message || 'Error al enviar calificación', 'error');
    } finally {
      setSubmitting(false);
    }
  };

  const hasProfessional = !!appointment.professionalName;

  const dim = [
    ...(hasProfessional ? [{ key: 'professionalRating', emoji: '', label: 'Profesional', sublabel: 'Trato, conocimiento y puntualidad' }] : []),
    { key: 'branchRating', emoji: '', label: 'Sucursal', sublabel: 'Instalaciones, limpieza y ambiente' },
    { key: 'serviceRating', emoji: '', label: 'Servicio', sublabel: 'Calidad y relación precio-valor' },
  ];

  return (
    <div
      className="rm-overlay"
      onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}
    >
      <div className="rm-panel">
        {/* Header */}
        <div className="rm-header">
          <div>
            <h2 className="rm-title">
              Calificar turno
            </h2>
            <p className="rm-subtitle">
              Tu opinión es anónima y ayuda a mejorar el servicio
            </p>
          </div>
          <button onClick={onClose} className="rm-close-btn">
            ×
          </button>
        </div>

        {/* Info del turno */}
        <div className="rm-appt-info">
          {appointment.professionalName && (
            <div> <strong>{appointment.professionalName}</strong></div>
          )}
          {appointment.serviceName && (
            <div className="rm-appt-info__row"> {appointment.serviceName}</div>
          )}
          {(appointment.appointmentDate || appointment.startAt) && (
            <div className="rm-appt-info__row">
               {new Date(appointment.appointmentDate || appointment.startAt).toLocaleDateString('es-AR', {
                weekday: 'short', day: 'numeric', month: 'long',
              })}
            </div>
          )}
        </div>

        <form onSubmit={handleSubmit}>
          {/* Dimensiones */}
          {dim.map(({ key, emoji, label, sublabel }) => (
            <div key={key} className="rm-dimension">
              <div className="rm-dimension__header">
                <span className="rm-dimension__emoji">{emoji}</span>
                <div>
                  <div className="rm-dimension__label">{label}</div>
                  <div className="rm-dimension__sublabel">{sublabel}</div>
                </div>
              </div>
              <div className="rm-dimension__stars">
                <RatingStars
                  value={ratings[key]}
                  onChange={(v) => setField(key, v)}
                  interactive
                  size={28}
                />
                <span className="rm-dimension__score">
                  {ratings[key] > 0 ? `${ratings[key]}/5` : 'Opcional'}
                </span>
              </div>
            </div>
          ))}

          {/* Comentario */}
          <div className="rm-comment-section">
            <label className="rm-comment-label">
               Comentario <span className="rm-comment-label__optional">(opcional)</span>
            </label>
            <textarea
              value={ratings.comment}
              onChange={(e) => setField('comment', e.target.value)}
              rows={3}
              maxLength={1000}
              placeholder="Contanos cómo fue tu experiencia..."
              className="rm-comment-textarea"
            />
            <div className="rm-comment-count">
              {ratings.comment.length}/1000
            </div>
          </div>

          {/* Botones */}
          <div className="rm-actions">
            <button
              type="button"
              onClick={onClose}
              className="rm-btn-cancel"
            >
              Cancelar
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="rm-btn-submit"
            >
              {submitting ? 'Enviando...' : 'Enviar calificación'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};

export default RatingModal;
