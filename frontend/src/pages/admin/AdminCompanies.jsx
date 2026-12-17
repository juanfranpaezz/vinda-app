import React, { useState, useEffect, useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import { adminAPI } from '../../services/api/adminAPI';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import './AdminCompanies.css';

const STATUS_COLORS = {
  ACTIVE: { color: 'var(--color-success)', bg: 'var(--color-success-bg)' },
  TEMPORARILY_CLOSED: { color: 'var(--color-warning)', bg: 'var(--color-warning-bg)' },
  INACTIVE: { color: 'var(--color-error)', bg: 'var(--color-error-bg)' },
  SUSPENDED: { color: '#7c3aed', bg: '#faf5ff' },
};

const STATUS_LABELS = {
  ACTIVE: 'Activa',
  TEMPORARILY_CLOSED: 'Temp. cerrada',
  INACTIVE: 'Inactiva',
  SUSPENDED: 'Suspendida',
};

function StatusBadge({ status }) {
  const cfg = STATUS_COLORS[status] || { color: 'var(--color-text-tertiary)', bg: 'var(--color-surface-raised)' };
  const label = STATUS_LABELS[status] || status;
  return (
    <span
      className="admin-companies__status-badge"
      style={{ color: cfg.color, background: cfg.bg }}
    >
      {label}
    </span>
  );
}

const PLANS = ['', 'AGENDA', 'ASISTENTE', 'SECRETARIA', 'OFICINA'];
const STATUSES = ['', 'ACTIVE', 'INACTIVE', 'TEMPORARILY_CLOSED', 'SUSPENDED'];
const PAGE_SIZE = 20;

export default function AdminCompanies() {
  const navigate = useNavigate();
  const [companies, setCompanies] = useState([]);
  const [loading, setLoading] = useState(true);
  const [search, setSearch] = useState('');
  const [plan, setPlan] = useState('');
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [total, setTotal] = useState(0);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const params = { page, size: PAGE_SIZE };
      if (search) params.search = search;
      if (plan) params.plan = plan;
      if (status) params.status = status;
      const data = await adminAPI.getCompanies(params);
      // Support both paginated {content, totalElements} and plain array
      if (Array.isArray(data)) {
        setCompanies(data);
        setTotal(data.length);
      } else {
        setCompanies(data.content ?? []);
        setTotal(data.totalElements ?? 0);
      }
    } catch (e) {
      showToast(e.message || 'Error al cargar empresas', 'error');
    } finally {
      setLoading(false);
    }
  }, [search, plan, status, page]);

  useEffect(() => { load(); }, [load]);

  const handleSearch = (e) => {
    e.preventDefault();
    setPage(0);
    load();
  };

  const totalPages = Math.ceil(total / PAGE_SIZE);

  const formatDate = (d) => {
    if (!d) return '—';
    return new Date(d).toLocaleDateString('es-AR', { day: '2-digit', month: '2-digit', year: '2-digit' });
  };

  return (
    <div className="admin-companies">
      <h1 className="admin-companies__title">
        Empresas
      </h1>

      {/* Filters */}
      <form onSubmit={handleSearch} className="admin-companies__filters">
        <input
          type="text"
          placeholder="Buscar empresa..."
          value={search}
          onChange={(e) => { setSearch(e.target.value); setPage(0); }}
          className="admin-companies__search-input"
        />
        <select
          value={plan}
          onChange={(e) => { setPlan(e.target.value); setPage(0); }}
          className="admin-companies__select"
        >
          <option value="">Todos los planes</option>
          {PLANS.filter(Boolean).map((p) => (
            <option key={p} value={p}>{p.charAt(0) + p.slice(1).toLowerCase()}</option>
          ))}
        </select>
        <select
          value={status}
          onChange={(e) => { setStatus(e.target.value); setPage(0); }}
          className="admin-companies__select"
        >
          <option value="">Todos los estados</option>
          {STATUSES.filter(Boolean).map((s) => (
            <option key={s} value={s}>{s}</option>
          ))}
        </select>
        <button type="submit" className="admin-companies__search-btn">
          Buscar
        </button>
      </form>

      {/* Table */}
      {loading ? (
        <LoadingSpinnerBlock minHeight="30vh" />
      ) : (
        <>
          <div className="admin-companies__table-wrap">
            <table className="admin-companies__table">
              <thead className="admin-companies__thead">
                <tr>
                  {['Nombre', 'Plan', 'Estado', 'Profesionales', 'Turnos (30d)', 'Ultima actividad', 'Creada'].map((h) => (
                    <th key={h} className="admin-companies__th">
                      {h}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {companies.length === 0 ? (
                  <tr>
                    <td colSpan={7} className="admin-companies__empty-row">
                      No se encontraron empresas
                    </td>
                  </tr>
                ) : (
                  companies.map((co) => (
                    <tr
                      key={co.id}
                      className="admin-companies__tr"
                      onClick={() => navigate(`/admin/companies/${co.id}`)}
                    >
                      <td className="admin-companies__td admin-companies__td--name">
                        {co.name}
                      </td>
                      <td className="admin-companies__td admin-companies__td--plan">
                        {co.subscriptionPlan ? co.subscriptionPlan.charAt(0) + co.subscriptionPlan.slice(1).toLowerCase() : '—'}
                      </td>
                      <td className="admin-companies__td">
                        <StatusBadge status={co.status} />
                      </td>
                      <td className="admin-companies__td admin-companies__td--center">
                        {co.professionalsCount ?? '—'}
                      </td>
                      <td className="admin-companies__td admin-companies__td--center">
                        {co.appointmentsLast30Days ?? '—'}
                      </td>
                      <td className="admin-companies__td admin-companies__td--nowrap">
                        {formatDate(co.lastActivity)}
                      </td>
                      <td className="admin-companies__td admin-companies__td--nowrap">
                        {formatDate(co.createdAt)}
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>

          {/* Pagination */}
          {totalPages > 1 && (
            <div className="admin-companies__pagination">
              <button
                type="button"
                disabled={page === 0}
                onClick={() => setPage((p) => p - 1)}
                className="admin-companies__page-btn"
              >
                Anterior
              </button>
              <span className="admin-companies__page-info">
                Pagina {page + 1} de {totalPages} ({total} resultados)
              </span>
              <button
                type="button"
                disabled={page >= totalPages - 1}
                onClick={() => setPage((p) => p + 1)}
                className="admin-companies__page-btn"
              >
                Siguiente
              </button>
            </div>
          )}
        </>
      )}
    </div>
  );
}
