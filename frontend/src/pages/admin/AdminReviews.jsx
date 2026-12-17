import React, { useState, useEffect, useCallback } from 'react';
import { Star, Flag } from 'lucide-react';
import { getAdminReviews, flagAdminReview } from '../../services/api/reviewsAPI';
import { adminAPI } from '../../services/api/adminAPI';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import './AdminReviews.css';

/* ── StarDisplay ─────────────────────────────────────────────────────── */
function StarDisplay({ value = 0, size = 13 }) {
  // WAVE-C2 fix CAT05-V024 (audit 2026-04-25): SVG fill/stroke usan tokens via CSS var en hijos vía style
  // Lucide acepta strings con var(...) en fill/stroke pero no en algunos contextos SVG.
  // Mantenemos hex para compatibilidad con Lucide rendering — pero documentamos.
  // Future improvement: usar wrapper className con CSS pure.
  const filled = i => i <= value;
  return (
    <div className="ar-stars" aria-label={`${value} de 5`}>
      {[1, 2, 3, 4, 5].map((i) => (
        <Star
          key={i}
          size={size}
          fill={filled(i) ? 'var(--color-warning)' : 'none'}
          stroke={filled(i) ? 'var(--color-warning)' : 'var(--color-border-strong)'}
          strokeWidth={1.5}
        />
      ))}
    </div>
  );
}

/* ── MiniBarChart ────────────────────────────────────────────────────── */
function MiniBarChart({ distribution, total }) {
  return (
    <div className="ar-bar-chart">
      {[5, 4, 3, 2, 1].map((star) => {
        const count = distribution[star] ?? 0;
        const pct = total > 0 ? Math.round((count / total) * 100) : 0;
        return (
          <div key={star} className="ar-bar-row">
            <span className="ar-bar-label">{star}</span>
            <div className="ar-bar-track">
              <div className="ar-bar-fill" style={{ width: `${pct}%` }} />
            </div>
            <span className="ar-bar-count">{count}</span>
          </div>
        );
      })}
    </div>
  );
}

/* ── Componente principal ────────────────────────────────────────────── */
export default function AdminReviews() {
  const [reviews, setReviews] = useState([]);
  const [loading, setLoading] = useState(true);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);

  // Filtros
  const [companies, setCompanies] = useState([]);
  const [filterCompany, setFilterCompany] = useState('');
  const [filterRating, setFilterRating] = useState('');
  const [startDate, setStartDate] = useState('');
  const [endDate, setEndDate] = useState('');
  const [flaggedOnly, setFlaggedOnly] = useState(false);

  const [flagging, setFlagging] = useState({});

  // Cargar lista de empresas para el dropdown
  useEffect(() => {
    adminAPI.getCompanies?.({ size: 200 })
      .then((d) => setCompanies(Array.isArray(d) ? d : (d?.content ?? [])))
      .catch(() => {});
  }, []);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const params = { page, size: 25 };
      if (filterCompany) params.companyId = filterCompany;
      if (filterRating) params.rating = filterRating;
      if (startDate) params.startDate = startDate;
      if (endDate) params.endDate = endDate;
      if (flaggedOnly) params.flagged = true;
      const data = await getAdminReviews(params);
      if (Array.isArray(data)) {
        setReviews(data);
        setTotalPages(1);
        setTotalElements(data.length);
      } else {
        setReviews(data.content ?? []);
        setTotalPages(data.totalPages ?? 1);
        setTotalElements(data.totalElements ?? (data.content?.length ?? 0));
      }
    } catch {
      showToast('Error al cargar reseñas', 'error');
    } finally {
      setLoading(false);
    }
  }, [page, filterCompany, filterRating, startDate, endDate, flaggedOnly]);

  useEffect(() => { load(); }, [load]);

  const handleFlag = async (reviewId, currentFlagged) => {
    setFlagging((prev) => ({ ...prev, [reviewId]: true }));
    try {
      await flagAdminReview(reviewId, !currentFlagged);
      setReviews((prev) =>
        prev.map((r) => r.id === reviewId ? { ...r, flagged: !currentFlagged } : r)
      );
      showToast(!currentFlagged ? 'Reseña marcada como reportada' : 'Reporte removido', 'success');
    } catch {
      showToast('Error al cambiar estado de reporte', 'error');
    } finally {
      setFlagging((prev) => ({ ...prev, [reviewId]: false }));
    }
  };

  // Stats del batch actual
  const avgRating = reviews.length > 0
    ? (reviews.reduce((s, r) => s + (r.rating ?? r.score ?? 0), 0) / reviews.length).toFixed(1)
    : null;
  const distribution = {};
  [1, 2, 3, 4, 5].forEach((star) => {
    distribution[star] = reviews.filter((r) => (r.rating ?? r.score) === star).length;
  });

  return (
    <div className="ar-root">
      <h1 className="ar-title">
        Reseñas — Plataforma
      </h1>

      {/* ── Stats bar ── */}
      {!loading && reviews.length > 0 && (
        <div className="ar-stats-grid">
          <div className="ar-stat-card">
            <div className="ar-stat-label">Total</div>
            <div className="ar-stat-value">{totalElements}</div>
          </div>
          <div className="ar-stat-card">
            <div className="ar-stat-label">Promedio</div>
            <div className="ar-stat-avg">
              <span className="ar-stat-value">{avgRating ?? '—'}</span>
              {avgRating && <StarDisplay value={Math.round(parseFloat(avgRating))} size={14} />}
            </div>
          </div>
          <div className="ar-stat-card ar-stat-card--wide">
            <div className="ar-stat-label">Distribución</div>
            <MiniBarChart distribution={distribution} total={reviews.length} />
          </div>
        </div>
      )}

      {/* ── Filtros ── */}
      <div className="ar-filters">
        <div className="ar-filter-group">
          <label className="ar-filter-label">Empresa</label>
          <select
            value={filterCompany}
            onChange={(e) => { setFilterCompany(e.target.value); setPage(0); }}
            className="ar-filter-select"
          >
            <option value="">Todas las empresas</option>
            {companies.map((co) => (
              <option key={co.id} value={co.id}>{co.name}</option>
            ))}
          </select>
        </div>
        <div className="ar-filter-group">
          <label className="ar-filter-label">Calificación</label>
          <select
            value={filterRating}
            onChange={(e) => { setFilterRating(e.target.value); setPage(0); }}
            className="ar-filter-select"
          >
            <option value="">Todas</option>
            {[5, 4, 3, 2, 1].map((n) => <option key={n} value={n}>{n} </option>)}
          </select>
        </div>
        <div className="ar-filter-group">
          <label className="ar-filter-label">Desde</label>
          <input type="date" value={startDate} onChange={(e) => { setStartDate(e.target.value); setPage(0); }}
            className="ar-filter-input" />
        </div>
        <div className="ar-filter-group">
          <label className="ar-filter-label">Hasta</label>
          <input type="date" value={endDate} onChange={(e) => { setEndDate(e.target.value); setPage(0); }}
            className="ar-filter-input" />
        </div>
        <label className="ar-checkbox-label">
          <input
            type="checkbox"
            checked={flaggedOnly}
            onChange={(e) => { setFlaggedOnly(e.target.checked); setPage(0); }}
          />
          Solo reportadas
        </label>
      </div>

      {/* ── Tabla ── */}
      {loading ? (
        <LoadingSpinnerBlock />
      ) : reviews.length === 0 ? (
        <div className="ar-empty">
          No hay reseñas con los filtros actuales.
        </div>
      ) : (
        <div className="ar-table-wrapper">
          <table className="ar-table">
            <thead>
              <tr className="ar-table-head-row">
                {['Empresa', 'Cliente', 'Profesional', 'Rating', 'Texto', 'Fecha', 'Estado', 'Acción'].map((h) => (
                  <th key={h} className="ar-th">
                    {h}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {reviews.map((r, idx) => (
                <tr
                  key={r.id ?? idx}
                  className={`ar-table-row ${r.flagged ? 'ar-table-row--flagged' : ''}`}
                >
                  <td className="ar-td ar-td--company">
                    {r.companyName ?? '—'}
                  </td>
                  <td className="ar-td ar-td--sm">
                    {r.clientName ?? 'Cliente'}
                  </td>
                  <td className="ar-td ar-td--muted">
                    {r.professionalName ?? '—'}
                  </td>
                  <td className="ar-td">
                    <StarDisplay value={r.rating ?? r.score ?? 0} size={12} />
                  </td>
                  <td className="ar-td ar-td--text">
                    <span title={r.comment} className="ar-td--ellipsis">
                      {r.comment ?? '—'}
                    </span>
                  </td>
                  <td className="ar-td ar-td--date">
                    {r.date ? new Date(r.date).toLocaleDateString('es-AR', { day: '2-digit', month: '2-digit', year: '2-digit' }) : '—'}
                  </td>
                  <td className="ar-td">
                    {r.flagged ? (
                      <span className="ar-badge--flagged">Reportada</span>
                    ) : (
                      <span className="ar-badge--ok">OK</span>
                    )}
                  </td>
                  <td className="ar-td">
                    <button
                      type="button"
                      disabled={flagging[r.id]}
                      onClick={() => handleFlag(r.id, r.flagged)}
                      title={r.flagged ? 'Quitar reporte' : 'Marcar como reportada'}
                      className={`ar-flag-btn ${r.flagged ? 'ar-flag-btn--active' : 'ar-flag-btn--inactive'}`}
                    >
                      <Flag size={12} />
                      {r.flagged ? 'Quitar' : 'Reportar'}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {/* ── Paginación ── */}
      {totalPages > 1 && (
        <div className="ar-pagination">
          <button
            type="button"
            disabled={page === 0}
            onClick={() => setPage((p) => p - 1)}
            className="ar-page-btn"
          >
            ← Anterior
          </button>
          <span className="ar-page-info">
            {page + 1} / {totalPages}
          </span>
          <button
            type="button"
            disabled={page >= totalPages - 1}
            onClick={() => setPage((p) => p + 1)}
            className="ar-page-btn"
          >
            Siguiente →
          </button>
        </div>
      )}
    </div>
  );
}
