import React, { useState, useEffect, useCallback } from 'react';
import { adminAPI } from '../../services/api/adminAPI';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import logger from '../../utils/logger';
import { getAppointmentStatusLabel } from '../../utils/statusLabels';
import './AdminAppointments.css';
import C from '../../constants/colors';

const STATUS_OPTIONS = [
  { value: '', label: 'Todos los estados' },
  { value: 'AVAILABLE', label: 'Disponible' },
  { value: 'PENDING', label: 'Pendiente' },
  { value: 'CONFIRMED', label: 'Confirmado' },
  { value: 'CANCELLED', label: 'Cancelado' },
  { value: 'COMPLETED', label: 'Completado' },
  { value: 'NO_SHOW', label: 'No se presentó' },
];

// WAVE-C2 fix CAT05-V024 (audit 2026-04-25): status styles migrados a tokens semánticos
// Tokens --color-success/warning/error/info-bg/border existen y son theme-aware.
const STATUS_STYLES = {
  CONFIRMED: { bg: 'var(--color-success-bg)', color: 'var(--color-success)' },
  PENDING:   { bg: 'var(--color-warning-bg)', color: 'var(--color-warning)' },
  CANCELLED: { bg: 'var(--color-error-bg)',   color: 'var(--color-error)' },
  COMPLETED: { bg: 'var(--color-info-bg)',    color: 'var(--color-primary)' },
  NO_SHOW:   { bg: 'var(--color-surface)',    color: 'var(--color-text-secondary)' },
  AVAILABLE: { bg: 'var(--color-info-bg)',    color: 'var(--color-primary)' },
};

const formatDate = (dateStr) => {
  if (!dateStr) return '—';
  return new Date(dateStr).toLocaleDateString('es-AR', {
    day: '2-digit', month: '2-digit', year: 'numeric',
  });
};

export default function AdminAppointments() {
  const [appointments, setAppointments] = useState([]);
  const [loading, setLoading] = useState(true);

  const [companyFilter, setCompanyFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [dateFrom, setDateFrom] = useState('');
  const [dateTo, setDateTo] = useState('');
  const [includeSoftDeleted, setIncludeSoftDeleted] = useState(false);

  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);

  const PAGE_SIZE = 25;

  const loadAppointments = useCallback(async () => {
    setLoading(true);
    try {
      const params = {
        page,
        size: PAGE_SIZE,
        ...(companyFilter.trim() && { company: companyFilter.trim() }),
        ...(statusFilter && { status: statusFilter }),
        ...(dateFrom && { dateFrom }),
        ...(dateTo && { dateTo }),
        includeSoftDeleted,
      };
      const data = await adminAPI.getAppointments(params);
      setAppointments(data.content || []);
      setTotalPages(data.totalPages || 0);
      setTotalElements(data.totalElements || 0);
    } catch (err) {
      logger.error('Error al cargar turnos', err);
      showToast('Error al cargar turnos', 'error');
    } finally {
      setLoading(false);
    }
  }, [page, companyFilter, statusFilter, dateFrom, dateTo, includeSoftDeleted]);

  useEffect(() => { loadAppointments(); }, [loadAppointments]);

  const resetPage = () => setPage(0);

  return (
    <div className="aap-container">
      <div className="aap-header">
        <div>
          <h1 className="aap-title">Turnos</h1>
          <p className="aap-subtitle">{totalElements} turnos encontrados</p>
        </div>
      </div>

      {/* Filtros */}
      <div className="aap-filters">
        <input
          className="aap-input"
          type="text"
          placeholder="Filtrar por empresa..."
          value={companyFilter}
          onChange={(e) => { setCompanyFilter(e.target.value); resetPage(); }}
        />
        <select
          className="aap-select"
          value={statusFilter}
          onChange={(e) => { setStatusFilter(e.target.value); resetPage(); }}
        >
          {STATUS_OPTIONS.map((o) => (
            <option key={o.value} value={o.value}>{o.label}</option>
          ))}
        </select>
        <div className="aap-date-group">
          <label className="aap-date-label">Desde</label>
          <input
            className="aap-input aap-date-input"
            type="date"
            value={dateFrom}
            onChange={(e) => { setDateFrom(e.target.value); resetPage(); }}
          />
        </div>
        <div className="aap-date-group">
          <label className="aap-date-label">Hasta</label>
          <input
            className="aap-input aap-date-input"
            type="date"
            value={dateTo}
            onChange={(e) => { setDateTo(e.target.value); resetPage(); }}
          />
        </div>
        <label className="aap-check-label">
          <input
            type="checkbox"
            checked={includeSoftDeleted}
            onChange={(e) => { setIncludeSoftDeleted(e.target.checked); resetPage(); }}
          />
          <span>Incluir eliminados</span>
        </label>
      </div>

      {/* Tabla */}
      {loading ? (
        <LoadingSpinnerBlock minHeight="240px" />
      ) : appointments.length === 0 ? (
        <div className="aap-empty">
          <p>No se encontraron turnos con los filtros aplicados</p>
        </div>
      ) : (
        <div className="aap-table-wrap">
          <table className="aap-table">
            <thead>
              <tr>
                <th>ID</th>
                <th>Empresa</th>
                <th>Profesional</th>
                <th>Cliente</th>
                <th>Servicio</th>
                <th>Fecha</th>
                <th>Hora</th>
                <th>Estado</th>
                <th>Activo</th>
              </tr>
            </thead>
            <tbody>
              {appointments.map((apt) => {
                // WAVE-C2 fix CAT05-V024: fallback usa tokens en lugar de hex
                const sc = STATUS_STYLES[apt.status] || { bg: 'var(--color-surface)', color: 'var(--color-text-secondary)' };
                const isDeleted = apt.active === false;
                return (
                  <tr key={apt.id} className={isDeleted ? 'aap-row-deleted' : ''}>
                    <td className="aap-id">{apt.id}</td>
                    <td className="aap-td-sm">{apt.companyName || apt.companyId || '—'}</td>
                    <td className="aap-td-sm">{apt.professionalName || '—'}</td>
                    <td className="aap-td-sm">{apt.clientName || apt.clientEmail || '—'}</td>
                    <td className="aap-td-sm">{apt.serviceName || '—'}</td>
                    <td className="aap-td-sm">{formatDate(apt.date)}</td>
                    <td className="aap-td-sm">{apt.startTime || '—'}</td>
                    <td>
                      <span className="aap-status-badge" style={{ background: sc.bg, color: sc.color }}>
                        {getAppointmentStatusLabel(apt.status)}
                      </span>
                    </td>
                    <td>
                      <span className={`aap-check ${isDeleted ? 'aap-check-no' : 'aap-check-yes'}`}>
                        {isDeleted ? '' : ''}
                      </span>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      {/* Paginación */}
      {totalPages > 1 && (
        <div className="aap-pagination">
          <button
            className="aap-page-btn"
            disabled={page === 0}
            onClick={() => setPage((p) => p - 1)}
          >
            ← Anterior
          </button>
          <span className="aap-page-info">Página {page + 1} de {totalPages}</span>
          <button
            className="aap-page-btn"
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
