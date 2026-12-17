import React, { useState, useEffect, useCallback } from 'react';
import { Star } from 'lucide-react';
import { useAuth } from '../../state/AuthContext';
import { getOwnerReviews } from '../../services/api/reviewsAPI';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import './OwnerReviewsPage.css';

/* -- StarDisplay --------------------------------------------------------- */
function StarDisplay({ value = 0, size = 14 }) {
  return (
    <div className="orv-star-display" aria-label={`${value} de 5 estrellas`}>
      {[1, 2, 3, 4, 5].map((i) => (
        <Star
          key={i}
          size={size}
          fill={i <= value ? '#f59e0b' : 'none'}
          stroke={i <= value ? '#f59e0b' : '#d1d5db'}
          strokeWidth={1.5}
        />
      ))}
    </div>
  );
}

/* -- RatingBar ----------------------------------------------------------- */
function RatingBar({ label, count, total }) {
  const pct = total > 0 ? Math.round((count / total) * 100) : 0;
  return (
    <div className="orv-rating-bar">
      <span className="orv-rating-bar__label">{label}</span>
      <div className="orv-rating-bar__track">
        <div className="orv-rating-bar__fill" style={{ width: `${pct}%` }} />
      </div>
      <span className="orv-rating-bar__count">{count}</span>
    </div>
  );
}

/* -- Main component ------------------------------------------------------ */
export default function OwnerReviewsPage() {
  const { currentCompany } = useAuth();

  const [reviews, setReviews] = useState([]);
  const [loading, setLoading] = useState(true);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [filterRating, setFilterRating] = useState('');
  const [startDate, setStartDate] = useState('');
  const [endDate, setEndDate] = useState('');

  const load = useCallback(async () => {
    if (!currentCompany?.companyId) return;
    setLoading(true);
    try {
      const params = { page, size: 20 };
      if (filterRating) params.rating = filterRating;
      if (startDate) params.startDate = startDate;
      if (endDate) params.endDate = endDate;
      const data = await getOwnerReviews(params);
      if (Array.isArray(data)) {
        setReviews(data);
        setTotalPages(1);
      } else {
        setReviews(data.content ?? []);
        setTotalPages(data.totalPages ?? 1);
      }
    } catch {
      showToast('Error al cargar resenas', 'error');
    } finally {
      setLoading(false);
    }
  }, [currentCompany?.companyId, page, filterRating, startDate, endDate]);

  useEffect(() => { load(); }, [load]);

  const totalCount = reviews.length;
  const avgRating = totalCount > 0
    ? (reviews.reduce((s, r) => s + (r.rating ?? r.score ?? 0), 0) / totalCount).toFixed(1)
    : null;
  const distribution = [5, 4, 3, 2, 1].map((star) => ({
    star,
    count: reviews.filter((r) => (r.rating ?? r.score) === star).length,
  }));

  return (
    <div className="orv-root">
      <h1 className="orv-title">Resenas del negocio</h1>

      {/* -- Stats header -- */}
      {!loading && totalCount > 0 && (
        <div className="orv-stats-card">
          <div className="orv-stats-summary">
            <span className="orv-stats-avg">{avgRating}</span>
            <StarDisplay value={Math.round(parseFloat(avgRating))} size={16} />
            <span className="orv-stats-count">{totalCount} {totalCount === 1 ? 'resena' : 'resenas'}</span>
          </div>
          <div className="orv-stats-bars">
            {distribution.map(({ star, count }) => (
              <RatingBar key={star} label={`${star}`} count={count} total={totalCount} />
            ))}
          </div>
        </div>
      )}

      {/* -- Filters -- */}
      <div className="orv-filters">
        <div className="orv-filter-group">
          <label className="orv-filter-label">Calificacion</label>
          <select
            value={filterRating}
            onChange={(e) => { setFilterRating(e.target.value); setPage(0); }}
            className="orv-filter-select"
          >
            <option value="">Todas</option>
            {[5, 4, 3, 2, 1].map((n) => (
              <option key={n} value={n}>{n} estrellas</option>
            ))}
          </select>
        </div>
        <div className="orv-filter-group">
          <label className="orv-filter-label">Desde</label>
          <input type="date" value={startDate} onChange={(e) => { setStartDate(e.target.value); setPage(0); }}
            className="orv-filter-input" />
        </div>
        <div className="orv-filter-group">
          <label className="orv-filter-label">Hasta</label>
          <input type="date" value={endDate} onChange={(e) => { setEndDate(e.target.value); setPage(0); }}
            className="orv-filter-input" />
        </div>
      </div>

      {/* -- Review list -- */}
      {loading ? (
        <LoadingSpinnerBlock />
      ) : reviews.length === 0 ? (
        <div className="orv-empty">
          <Star size={32} className="orv-empty__icon" />
          <p className="orv-empty__title">No hay resenas todavia.</p>
          <p className="orv-empty__subtitle">Las resenas aparecen cuando tus clientes califican sus turnos.</p>
        </div>
      ) : (
        <div className="orv-review-list">
          {reviews.map((r, idx) => (
            <div key={r.id ?? idx} className="orv-review-card">
              <div className="orv-review-header">
                <div className="orv-review-left">
                  <StarDisplay value={r.rating ?? r.score ?? 0} size={14} />
                  <span className="orv-review-client">
                    {r.clientName ?? 'Cliente verificado'}
                  </span>
                </div>
                <div className="orv-review-right">
                  <span className="orv-verified-badge">
                    Reserva Verificada
                  </span>
                  {r.date && (
                    <span className="orv-review-date">
                      {new Date(r.date).toLocaleDateString('es-AR', { day: 'numeric', month: 'short', year: 'numeric' })}
                    </span>
                  )}
                </div>
              </div>

              {r.comment && (
                <p className="orv-review-comment">{r.comment}</p>
              )}

              <div className="orv-review-meta">
                {r.serviceName && (
                  <span className="orv-review-meta__item">
                    Servicio: <strong>{r.serviceName}</strong>
                  </span>
                )}
                {r.professionalName && (
                  <span className="orv-review-meta__item">
                    Profesional: <strong>{r.professionalName}</strong>
                  </span>
                )}
              </div>
            </div>
          ))}
        </div>
      )}

      {/* -- Pagination -- */}
      {totalPages > 1 && (
        <div className="orv-pagination">
          <button
            type="button"
            disabled={page === 0}
            onClick={() => setPage((p) => p - 1)}
            className="orv-pagination__btn"
          >
            &larr; Anterior
          </button>
          <span className="orv-pagination__info">
            {page + 1} / {totalPages}
          </span>
          <button
            type="button"
            disabled={page >= totalPages - 1}
            onClick={() => setPage((p) => p + 1)}
            className="orv-pagination__btn"
          >
            Siguiente &rarr;
          </button>
        </div>
      )}
    </div>
  );
}
