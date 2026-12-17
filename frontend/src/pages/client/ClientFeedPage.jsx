import React, { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { clientAPI } from '../../services/api/clientAPI';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import logger from '../../utils/logger';
import './ClientFeedPage.css';

function timeAgo(dateStr) {
  if (!dateStr) return '';
  const diff = Date.now() - new Date(dateStr).getTime();
  const m = Math.floor(diff / 60000);
  if (m < 1) return 'ahora';
  if (m < 60) return `hace ${m} min`;
  const h = Math.floor(m / 60);
  if (h < 24) return `hace ${h} h`;
  const d = Math.floor(h / 24);
  if (d < 7) return `hace ${d} d`;
  return new Date(dateStr).toLocaleDateString('es-AR', { day: 'numeric', month: 'short', year: 'numeric' });
}

const ClientFeedPage = () => {
  const [items, setItems] = useState([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    clientAPI.getFeed()
      .then((data) => {
        if (!cancelled) setItems(Array.isArray(data) ? data : []);
      })
      .catch((err) => {
        if (!cancelled) {
          logger.error('[ClientFeed] Error cargando novedades', err);
          showToast('Error al cargar novedades', 'error');
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => { cancelled = true; };
  }, []);

  if (loading) {
    return (
      <div className="client-feed-page client-feed-page--loading">
        <LoadingSpinnerBlock minHeight="280px" />
      </div>
    );
  }

  return (
    <div className="client-feed-page">
      <header className="client-feed-header">
        <h1 className="client-feed-title">Novedades</h1>
        <p className="client-feed-subtitle">
          Últimas publicaciones de las empresas que tenés en favoritos.
        </p>
      </header>

      {items.length === 0 ? (
        <div className="client-feed-empty">
          <p>No hay novedades todavía.</p>
          <p className="client-feed-empty-hint">
            Explorá negocios y marcalos como favoritos para ver aquí sus novedades.
          </p>
          <div className="client-feed-empty-actions">
            <Link to="/companies" className="client-feed-empty-link">Explorar negocios</Link>
            <Link to="/search" className="client-feed-empty-link client-feed-empty-link--secondary">Buscar turno</Link>
          </div>
        </div>
      ) : (
        <ul className="client-feed-list">
          {items.map((u) => (
            <li key={`${u.companyId}-${u.id}`} className="client-feed-card">
              {u.imageUrl && (
                <img src={u.imageUrl} alt={u.title} className="client-feed-card-image" />
              )}
              <div className="client-feed-card-body">
                <div className="client-feed-card-meta">
                  <Link to={`/company/${u.companyId}`} className="client-feed-card-company">
                    {u.companyName}
                  </Link>
                  <span className="client-feed-card-time">{timeAgo(u.publishedAt)}</span>
                </div>
                <h2 className="client-feed-card-title">{u.title}</h2>
                <p className="client-feed-card-content">{u.content}</p>
                {u.ctaLabel && (
                  <div className="client-feed-card-cta-wrap">
                    {u.ctaType === 'CUSTOM_URL' && u.ctaUrl ? (
                      <a href={u.ctaUrl} target="_blank" rel="noopener noreferrer" className="client-feed-card-cta">
                        {u.ctaLabel}
                      </a>
                    ) : u.ctaType === 'BOOKING' ? (
                      <Link to="/search" className="client-feed-card-cta">{u.ctaLabel}</Link>
                    ) : (
                      <Link to={`/company/${u.companyId}`} className="client-feed-card-cta">{u.ctaLabel}</Link>
                    )}
                  </div>
                )}
                <Link to={`/company/${u.companyId}`} className="client-feed-card-link">
                  Ver empresa
                </Link>
              </div>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
};

export default ClientFeedPage;
