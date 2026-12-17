import React, { useEffect, useState } from 'react';
import RatingStars from './RatingStars';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import './RatingSummaryDisplay.css';

/**
 * Display de resumen de calificaciones para perfiles públicos.
 * Muestra promedio, cantidad y últimas reseñas.
 * Si totalCount < 3 muestra "Nuevo" en lugar de estrellas.
 *
 * Props:
 *  - fetchSummary: función async que retorna RatingSummaryDTO
 *  - dimension: 'professionalAverage' | 'branchAverage' | 'serviceAverage'
 *  - title: label de la sección
 */
const RatingSummaryDisplay = ({ fetchSummary, dimension = 'professionalAverage', title = 'Calificaciones' }) => {
  const [summary, setSummary] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    fetchSummary()
      .then((data) => { if (!cancelled) setSummary(data); })
      .catch(() => {})
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [fetchSummary]);

  if (loading) {
    return (
      <div className="rsd-loading">
        <LoadingSpinnerBlock size="sm" minHeight="100px" padding="0.5rem 0" />
      </div>
    );
  }

  if (!summary) return null;

  const avg = summary[dimension];
  const count = summary.totalCount ?? 0;
  const hasEnough = summary.hasEnoughRatings;
  const reviews = summary.recentReviews ?? [];

  return (
    <div>
      <h3 className="rsd-title">{title}</h3>

      <div className="rsd-avg-row">
        {hasEnough && avg != null ? (
          <>
            <span className="rsd-avg-number">{avg.toFixed(1)}</span>
            <div>
              <RatingStars value={avg} size={18} />
              <div className="rsd-avg-count">
                {count} {count === 1 ? 'calificación' : 'calificaciones'}
              </div>
            </div>
          </>
        ) : (
          <div className="rsd-new-row">
            <span className="rsd-new-badge">Nuevo</span>
            <span className="rsd-new-hint">
              {count > 0
                ? `${count} calificación${count > 1 ? 'es' : ''} — promedio disponible a partir de 3`
                : 'Aún no tiene calificaciones'}
            </span>
          </div>
        )}
      </div>

      {reviews.length > 0 && (
        <div>
          <div className="rsd-reviews-title">Reseñas recientes</div>
          {reviews.map((r) => (
            <div key={r.id} className="rsd-review-card">
              <div className="rsd-review-ratings">
                {r.professionalRating != null && (
                  <span className="rsd-review-rating-item"> <strong>{r.professionalRating}</strong></span>
                )}
                {r.branchRating != null && (
                  <span className="rsd-review-rating-item"> <strong>{r.branchRating}</strong></span>
                )}
                {r.serviceRating != null && (
                  <span className="rsd-review-rating-item"> <strong>{r.serviceRating}</strong></span>
                )}
              </div>
              {r.comment && (
                <p className="rsd-review-comment">"{r.comment}"</p>
              )}
              <div className="rsd-review-date">
                {new Date(r.createdAt).toLocaleDateString('es-AR', {
                  day: 'numeric', month: 'long', year: 'numeric',
                })}
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};

export default RatingSummaryDisplay;
