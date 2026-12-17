import React, { useRef, useState } from 'react';
import { createRating, markRedirectedToStore } from '../../services/api/ratingAPI';
import { showToast } from '../../utils/showToast';
// NEW-03 W-B10b: privacy-mode crash protection
import { safeSetItem } from '../../utils/safeLocalStorage';
import './FeedbackModal.css';

/**
 * Modal de feedback in-app post-turno.
 *
 * Flujo:
 *  1. Usuario califica con 1-5 estrellas.
 *  2. Si 4-5 estrellas → pantalla de "¡Gracias! ¿Dejás una reseña en Google?"
 *     con texto pre-llenado para copiar y link a Google Maps/Play Store.
 *  3. Si 1-3 estrellas → agradecimiento interno, feedback queda guardado.
 *  4. Si se descarta → suprimir por 7 días (manejado externamente via localStorage).
 *
 * Props:
 *   appointment  — objeto con { id, professionalName, serviceName, startAt }
 *   googleReviewUrl — URL directa de Google Maps para dejar reseña (configurable por tenant)
 *   onClose      — callback al cerrar/descartar
 *   onSuccess    — callback al enviar exitosamente
 *
 * [UX-LOCK] Flujo divergente por puntaje (>=4 → Google, <4 → interno)
 * Razón: maximizar reseñas positivas en Google manteniendo feedback negativo interno.
 * Ver PO_REVIEW_MODAL_2026-04-06.md
 */
const FeedbackModal = ({ appointment, googleReviewUrl, onClose, onSuccess }) => {
  const [step, setStep] = useState('rating'); // 'rating' | 'high_cta' | 'low_thanks'
  const [stars, setStars] = useState(0);
  const [reviewText, setReviewText] = useState('');
  const [hoveredStar, setHoveredStar] = useState(0);
  const [submitting, setSubmitting] = useState(false);
  const [copied, setCopied] = useState(false);
  // Guarda si el usuario fue redirigido a Google para no re-enviar el rating
  const redirectedToStoreRef = useRef(false);

  // ── Helpers ──────────────────────────────────────────────────────────────

  const getStarLabel = (s) => {
    if (s === 1) return 'Muy malo';
    if (s === 2) return 'Malo';
    if (s === 3) return 'Regular';
    if (s === 4) return 'Bueno';
    if (s === 5) return 'Excelente';
    return '';
  };

  const getPrefilledReview = () => {
    const svc = appointment?.serviceName || 'el servicio';
    const prof = appointment?.professionalName ? ` con ${appointment.professionalName}` : '';
    return `Excelente experiencia${prof}. ${svc} de muy buena calidad. Lo recomiendo.`;
  };

  const handleCopyText = async () => {
    try {
      await navigator.clipboard.writeText(getPrefilledReview());
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      showToast('No se pudo copiar. Copialo manualmente.', 'warning');
    }
  };

  const handleDismiss = () => {
    // Guardar timestamp de descarte para frequency suppression en cliente
    safeSetItem('feedback_dismissed_at', Date.now().toString());
    onClose();
  };

  // ── Submit ────────────────────────────────────────────────────────────────

  const handleSubmit = async () => {
    if (stars === 0) {
      showToast('Seleccioná una calificación primero', 'warning');
      return;
    }

    setSubmitting(true);
    try {
      // Mapear las estrellas a las dimensiones disponibles
      const payload = {
        appointmentId: appointment.id,
        serviceRating: stars,
        reviewText: reviewText.trim() || null,
        source: 'IN_APP_MODAL',
        // redirectedToStore se actualiza por handleGoogleRedirect() después del submit
        redirectedToStore: false,
      };
      if (appointment.professionalName) {
        payload.professionalRating = stars;
      }

      await createRating(payload);

      showToast('¡Gracias por tu calificación!', 'success');
      onSuccess?.();

      if (stars >= 4) {
        setStep('high_cta');
      } else {
        setStep('low_thanks');
      }
    } catch (err) {
      showToast(err.message || 'Error al enviar calificación', 'error');
    } finally {
      setSubmitting(false);
    }
  };

  // Trackea cuando el usuario hace click en el link de Google Maps/Play Store
  // BACK-4: fires PATCH to update redirectedToStore=true in DB for analytics
  const handleGoogleRedirect = () => {
    if (!redirectedToStoreRef.current) {
      redirectedToStoreRef.current = true;
      const key = `feedback_redirected_${appointment?.id}`;
      safeSetItem(key, Date.now().toString());
      // Persist analytics flag to backend (fire-and-forget, never blocks UX)
      if (appointment?.id) {
        markRedirectedToStore(appointment.id);
      }
    }
  };

  // ── Render helpers ────────────────────────────────────────────────────────

  const StarRow = () => (
    <div className="fm-stars-row">
      {[1, 2, 3, 4, 5].map((s) => (
        <button
          key={s}
          type="button"
          onClick={() => setStars(s)}
          onMouseEnter={() => setHoveredStar(s)}
          onMouseLeave={() => setHoveredStar(0)}
          className="fm-star-btn"
          style={{
            transform: (hoveredStar || stars) >= s ? 'scale(1.15)' : 'scale(1)',
            filter: (hoveredStar || stars) >= s ? 'none' : 'grayscale(1) opacity(0.35)',
          }}
          aria-label={`${s} estrellas`}
        >
          &#9733;
        </button>
      ))}
    </div>
  );

  // ── Steps ─────────────────────────────────────────────────────────────────

  const renderRatingStep = () => (
    <>
      <h2 className="fm-title">¿Cómo estuvo tu turno?</h2>
      <p className="fm-subtitle">Tu opinión es anónima y ayuda a mejorar el servicio</p>

      {appointment?.professionalName && (
        <div className="fm-info-box">
          <strong>{appointment.professionalName}</strong>
          {appointment.serviceName && <span> · {appointment.serviceName}</span>}
        </div>
      )}

      <StarRow />

      {stars > 0 && (
        <p className="fm-star-label">{getStarLabel(stars)}</p>
      )}

      {stars > 0 && stars <= 3 && (
        <div className="fm-review-field">
          <label className="fm-label">
            ¿Qué podría mejorar? <span className="fm-label__optional">(opcional)</span>
          </label>
          <textarea
            value={reviewText}
            onChange={(e) => setReviewText(e.target.value)}
            rows={3}
            maxLength={500}
            placeholder="Contanos qué pasó..."
            className="fm-textarea"
          />
        </div>
      )}

      <button
        onClick={handleSubmit}
        disabled={submitting || stars === 0}
        className="fm-primary-btn"
      >
        {submitting ? 'Enviando...' : 'Enviar'}
      </button>
    </>
  );

  const renderHighCta = () => (
    <>
      <div className="fm-emoji-icon"></div>
      <h2 className="fm-title">¡Gracias por tu calificación!</h2>
      <p className="fm-subtitle">
        ¿Te animás a compartir tu experiencia en Google? Ayuda a que más personas descubran este lugar.
      </p>

      <div className="fm-info-box">
        <p className="fm-info-box__hint">Podés usar este texto como base:</p>
        <p className="fm-info-box__text">{getPrefilledReview()}</p>
      </div>

      <button onClick={handleCopyText} className="fm-secondary-btn">
        {copied ? '¡Copiado!' : 'Copiar texto'}
      </button>

      {googleReviewUrl && (
        <a href={googleReviewUrl} target="_blank" rel="noopener noreferrer" className="fm-google-link" onClick={handleGoogleRedirect}>
          <button className="fm-primary-btn" type="button">
            Dejar reseña en Google
          </button>
        </a>
      )}

      <div className="fm-wa-section">
        <p className="fm-wa-hint">¿Recomendás este lugar?</p>
        <a
          href={`https://wa.me/?text=${encodeURIComponent(
            `Te recomiendo ${appointment?.businessName || 'este lugar'} — reservá tu turno en VINDA`
          )}`}
          target="_blank"
          rel="noopener noreferrer"
          className="fm-wa-link"
        >
          <button className="fm-wa-btn" type="button">
            Compartir por WhatsApp
          </button>
        </a>
      </div>

      <button onClick={onClose} className="fm-ghost-btn">
        Cerrar
      </button>
    </>
  );

  const renderLowThanks = () => (
    <>
      <div className="fm-emoji-icon"></div>
      <h2 className="fm-title">Gracias por tu feedback</h2>
      <p className="fm-subtitle">
        Lo compartimos con el negocio para que puedan mejorar. Tu opinión hace la diferencia.
      </p>
      <button onClick={onClose} className="fm-primary-btn">
        Cerrar
      </button>
    </>
  );

  return (
    <div className="fm-overlay" onClick={(e) => { if (e.target === e.currentTarget) handleDismiss(); }}>
      <div className="fm-modal">
        {step === 'rating' && (
          <button onClick={handleDismiss} className="fm-close-btn" aria-label="Cerrar">×</button>
        )}

        {step === 'rating' && renderRatingStep()}
        {step === 'high_cta' && renderHighCta()}
        {step === 'low_thanks' && renderLowThanks()}
      </div>
    </div>
  );
};

export default FeedbackModal;
