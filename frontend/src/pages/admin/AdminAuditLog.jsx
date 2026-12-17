import React, { useState, useEffect, useCallback } from 'react';
import { adminAPI } from '../../services/api/adminAPI';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import logger from '../../utils/logger';
import './AdminAuditLog.css';

const formatDateTime = (dateStr) => {
  if (!dateStr) return '—';
  return new Date(dateStr).toLocaleDateString('es-AR', {
    day: '2-digit', month: '2-digit', year: 'numeric',
    hour: '2-digit', minute: '2-digit',
  });
};

const DETAILS_MAX = 100;

function DetailsCell({ text }) {
  const [expanded, setExpanded] = useState(false);
  // WAVE-C2 fix CAT05-V024 (audit 2026-04-25): hex hardcoded -> token tertiary
  if (!text) return <span style={{ color: 'var(--color-text-tertiary)' }}>—</span>;

  const needsTruncate = text.length > DETAILS_MAX;
  if (!needsTruncate) return <span className="aal-details-text">{text}</span>;

  return (
    <span className="aal-details-text">
      {expanded ? text : `${text.slice(0, DETAILS_MAX)}…`}
      {' '}
      <button
        className="aal-expand-btn"
        onClick={() => setExpanded((v) => !v)}
      >
        {expanded ? 'Ver menos' : 'Ver más'}
      </button>
    </span>
  );
}

export default function AdminAuditLog() {
  const [entries, setEntries] = useState([]);
  const [loading, setLoading] = useState(true);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);

  const PAGE_SIZE = 30;

  const loadEntries = useCallback(async () => {
    setLoading(true);
    try {
      const data = await adminAPI.getAuditLog({ page, size: PAGE_SIZE });
      setEntries(data.content || []);
      setTotalPages(data.totalPages || 0);
      setTotalElements(data.totalElements || 0);
    } catch (err) {
      logger.error('Error al cargar el registro de auditoría', err);
      showToast('Error al cargar el registro de auditoría', 'error');
    } finally {
      setLoading(false);
    }
  }, [page]);

  useEffect(() => { loadEntries(); }, [loadEntries]);

  return (
    <div className="aal-container">
      <div className="aal-header">
        <div>
          <h1 className="aal-title">Registro de auditoría</h1>
          <p className="aal-subtitle">{totalElements} entradas en total</p>
        </div>
        <button className="aal-refresh-btn" onClick={loadEntries}>
          Recargar
        </button>
      </div>

      {loading ? (
        <LoadingSpinnerBlock minHeight="240px" />
      ) : entries.length === 0 ? (
        <div className="aal-empty">
          <p>No hay entradas en el registro de auditoría</p>
        </div>
      ) : (
        <div className="aal-table-wrap">
          <table className="aal-table">
            <thead>
              <tr>
                <th>Fecha</th>
                <th>Admin</th>
                <th>Acción</th>
                <th>Tipo</th>
                <th>Target ID</th>
                <th>Detalles</th>
              </tr>
            </thead>
            <tbody>
              {entries.map((entry) => (
                <tr key={entry.id}>
                  <td className="aal-date">{formatDateTime(entry.createdAt)}</td>
                  <td className="aal-admin">{entry.adminEmail || entry.adminId || '—'}</td>
                  <td>
                    <span className="aal-action">{entry.action || '—'}</span>
                  </td>
                  <td className="aal-type">{entry.targetType || '—'}</td>
                  <td className="aal-target-id">{entry.targetId || '—'}</td>
                  <td>
                    <DetailsCell text={entry.details} />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {/* Paginación */}
      {totalPages > 1 && (
        <div className="aal-pagination">
          <button
            className="aal-page-btn"
            disabled={page === 0}
            onClick={() => setPage((p) => p - 1)}
          >
            ← Anterior
          </button>
          <span className="aal-page-info">Página {page + 1} de {totalPages}</span>
          <button
            className="aal-page-btn"
            disabled={page >= totalPages - 1}
            onClick={() => setPage((p) => p + 1)}
          >
            Siguiente →
          </button>
        </div>
      )}
    </div>
  );
}
