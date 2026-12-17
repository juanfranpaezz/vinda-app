import React, { useState, useEffect, useCallback } from 'react';
import { adminAPI } from '../../services/api/adminAPI';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import './AdminFinancePage.css';

function StatCard({ title, value, sub, color }) {
  return (
    <div className="afp-stat-card">
      <span className="afp-stat-card-label">{title}</span>
      <span className="afp-stat-card-value" style={color ? { color } : undefined}>
        {value ?? '—'}
      </span>
      {sub && <span className="afp-stat-card-sub">{sub}</span>}
    </div>
  );
}

const PERIODS = [
  { value: 'TODAY', label: 'Hoy' },
  { value: 'THIS_WEEK', label: 'Esta semana' },
  { value: 'THIS_MONTH', label: 'Este mes' },
  { value: 'LAST_3_MONTHS', label: 'Ultimos 3 meses' },
];

const PAGE_SIZE = 20;

export default function AdminFinancePage() {
  const [period, setPeriod] = useState('THIS_MONTH');
  const [stats, setStats] = useState(null);
  const [companies, setCompanies] = useState([]);
  const [health, setHealth] = useState(null);
  const [loading, setLoading] = useState(true);
  const [page, setPage] = useState(0);
  const [total, setTotal] = useState(0);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [statsData, companiesData, healthData] = await Promise.all([
        adminAPI.getFinanceStats(period),
        adminAPI.getFinanceCompanies(period, page, PAGE_SIZE),
        adminAPI.getFinanceHealth(),
      ]);
      setStats(statsData);
      setHealth(healthData);
      if (Array.isArray(companiesData)) {
        setCompanies(companiesData);
        setTotal(companiesData.length);
      } else {
        setCompanies(companiesData.content ?? []);
        setTotal(companiesData.totalElements ?? 0);
      }
    } catch (e) {
      showToast(e.message || 'Error al cargar datos financieros', 'error');
    } finally {
      setLoading(false);
    }
  }, [period, page]);

  useEffect(() => { load(); }, [load]);

  const handlePeriodChange = (e) => {
    setPeriod(e.target.value);
    setPage(0);
  };

  const totalPages = Math.ceil(total / PAGE_SIZE);

  const formatCurrency = (amount) => {
    if (amount == null) return '$0';
    return new Intl.NumberFormat('es-AR', {
      style: 'currency',
      currency: 'ARS',
      minimumFractionDigits: 0,
      maximumFractionDigits: 0,
    }).format(amount);
  };

  const formatPercent = (value) => {
    if (value == null) return '—';
    const sign = value >= 0 ? '+' : '';
    return `${sign}${value.toFixed(1)}%`;
  };

  const formatDate = (d) => {
    if (!d) return '—';
    return new Date(d).toLocaleDateString('es-AR', {
      day: '2-digit',
      month: '2-digit',
      year: '2-digit',
    });
  };

  if (loading && !stats) return <LoadingSpinnerBlock minHeight="40vh" />;

  const avgTicket = stats?.companiesWithRevenue > 0
    ? stats.platformGMV / stats.companiesWithRevenue
    : 0;

  const mpAdoptionRate = stats?.totalCompanies > 0
    ? (stats.companiesWithMPIntegration / stats.totalCompanies) * 100
    : 0;

  return (
    <div className="afp-root">
      <div className="afp-topbar">
        <h1 className="afp-title">Finanzas</h1>
        <select
          value={period}
          onChange={handlePeriodChange}
          className="afp-period-select"
        >
          {PERIODS.map((p) => (
            <option key={p.value} value={p.value}>{p.label}</option>
          ))}
        </select>
      </div>

      {/* Stats cards */}
      <div className="afp-stats-grid">
        <StatCard
          title="GMV plataforma"
          value={formatCurrency(stats?.platformGMV)}
          sub={
            stats?.deltaGMVPercent != null
              ? `${formatPercent(stats.deltaGMVPercent)} vs periodo anterior`
              : undefined
          }
          color="var(--color-success)"
        />
        <StatCard
          title="Empresas con ingresos"
          value={stats?.companiesWithRevenue ?? 0}
          sub={`${stats?.companiesWithZeroRevenue ?? 0} sin ingresos`}
          color="var(--color-primary)"
        />
        <StatCard
          title="Ticket promedio"
          value={formatCurrency(avgTicket)}
          color="#7c3aed"
        />
        <StatCard
          title="Membresias activas"
          value={stats?.activeMemberships ?? 0}
          color="var(--color-warning)"
        />
        <StatCard
          title="Paquetes de credito activos"
          value={stats?.activeCreditPackages ?? 0}
          color="var(--color-info)"
        />
        <StatCard
          title="Adopcion MercadoPago"
          value={`${mpAdoptionRate.toFixed(0)}%`}
          sub={`${stats?.companiesWithMPIntegration ?? 0} de ${stats?.totalCompanies ?? 0} empresas`}
          color="var(--color-accent)"
        />
      </div>

      {/* Health indicators */}
      {health && (
        <div className="afp-health-section">
          <h2 className="afp-section-title">Indicadores de salud financiera</h2>
          <div className="afp-health-grid">
            {/* Declining revenue */}
            <div className={`afp-health-card ${health.decliningRevenue?.length > 0 ? 'afp-health-card--warning' : ''}`}>
              <div className="afp-health-card-header">
                <span className={`afp-health-dot ${health.decliningRevenue?.length > 0 ? 'afp-health-dot--warning' : 'afp-health-dot--ok'}`} />
                <span className="afp-health-card-label">Empresas con caida de ingresos</span>
              </div>
              <span className={`afp-health-value ${health.decliningRevenue?.length > 0 ? 'afp-health-value--warning' : 'afp-health-value--ok'}`}>
                {health.decliningRevenue?.length ?? 0}
              </span>
              {health.decliningRevenue?.length > 0 && (
                <ul className="afp-health-list">
                  {health.decliningRevenue.slice(0, 3).map((co) => (
                    <li key={co.companyId} className="afp-health-list-item">
                      {co.companyName}{' '}
                      <span className="afp-text-error">
                        {co.declinePercent != null ? `${co.declinePercent.toFixed(1)}%` : ''}
                      </span>
                    </li>
                  ))}
                  {health.decliningRevenue.length > 3 && (
                    <li className="afp-health-list-item">
                      +{health.decliningRevenue.length - 3} mas...
                    </li>
                  )}
                </ul>
              )}
            </div>

            {/* Zero revenue */}
            <div className={`afp-health-card ${health.zeroRevenueCompanies?.length > 0 ? 'afp-health-card--error' : ''}`}>
              <div className="afp-health-card-header">
                <span className={`afp-health-dot ${health.zeroRevenueCompanies?.length > 0 ? 'afp-health-dot--error' : 'afp-health-dot--ok'}`} />
                <span className="afp-health-card-label">Sin ingresos (30 dias)</span>
              </div>
              <span className={`afp-health-value ${health.zeroRevenueCompanies?.length > 0 ? 'afp-health-value--error' : 'afp-health-value--ok'}`}>
                {health.zeroRevenueCompanies?.length ?? 0}
              </span>
              {health.zeroRevenueCompanies?.length > 0 && (
                <ul className="afp-health-list">
                  {health.zeroRevenueCompanies.slice(0, 3).map((co) => (
                    <li key={co.companyId} className="afp-health-list-item">
                      {co.companyName}
                      {co.daysSinceLastPaidAppointment >= 0 && (
                        <span className="afp-text-error"> ({co.daysSinceLastPaidAppointment}d sin pago)</span>
                      )}
                    </li>
                  ))}
                  {health.zeroRevenueCompanies.length > 3 && (
                    <li className="afp-health-list-item">
                      +{health.zeroRevenueCompanies.length - 3} mas...
                    </li>
                  )}
                </ul>
              )}
            </div>

            {/* Low payment adoption */}
            <div className={`afp-health-card ${health.lowPaymentAdoption?.length > 0 ? 'afp-health-card--warning' : ''}`}>
              <div className="afp-health-card-header">
                <span className={`afp-health-dot ${health.lowPaymentAdoption?.length > 0 ? 'afp-health-dot--warning' : 'afp-health-dot--ok'}`} />
                <span className="afp-health-card-label">Baja adopcion de pagos (&lt;10%)</span>
              </div>
              <span className={`afp-health-value ${health.lowPaymentAdoption?.length > 0 ? 'afp-health-value--warning' : 'afp-health-value--ok'}`}>
                {health.lowPaymentAdoption?.length ?? 0}
              </span>
              {health.lowPaymentAdoption?.length > 0 && (
                <ul className="afp-health-list">
                  {health.lowPaymentAdoption.slice(0, 3).map((co) => (
                    <li key={co.companyId} className="afp-health-list-item">
                      {co.companyName}{' '}
                      <span className="afp-text-warning">
                        {(co.paymentRate * 100).toFixed(0)}%
                      </span>
                    </li>
                  ))}
                  {health.lowPaymentAdoption.length > 3 && (
                    <li className="afp-health-list-item">
                      +{health.lowPaymentAdoption.length - 3} mas...
                    </li>
                  )}
                </ul>
              )}
            </div>

            {/* Missing MP integration */}
            <div className={`afp-health-card ${health.missingMPIntegration?.length > 0 ? 'afp-health-card--warning' : ''}`}>
              <div className="afp-health-card-header">
                <span className={`afp-health-dot ${health.missingMPIntegration?.length > 0 ? 'afp-health-dot--warning' : 'afp-health-dot--ok'}`} />
                <span className="afp-health-card-label">Sin integracion MercadoPago</span>
              </div>
              <span className={`afp-health-value ${health.missingMPIntegration?.length > 0 ? 'afp-health-value--warning' : 'afp-health-value--ok'}`}>
                {health.missingMPIntegration?.length ?? 0}
              </span>
              {health.missingMPIntegration?.length > 0 && (
                <ul className="afp-health-list">
                  {health.missingMPIntegration.slice(0, 3).map((co) => (
                    <li key={co.companyId} className="afp-health-list-item">
                      {co.companyName}
                      <span> ({co.subscriptionPlan})</span>
                    </li>
                  ))}
                  {health.missingMPIntegration.length > 3 && (
                    <li className="afp-health-list-item">
                      +{health.missingMPIntegration.length - 3} mas...
                    </li>
                  )}
                </ul>
              )}
            </div>
          </div>
        </div>
      )}

      {/* Table */}
      <div>
        <h2 className="afp-section-title">Ingresos por empresa</h2>
        {loading ? (
          <LoadingSpinnerBlock minHeight="20vh" />
        ) : (
          <>
            <div className="afp-table-wrapper">
              <table className="afp-table">
                <thead>
                  <tr className="afp-table-head-row">
                    {['Empresa', 'Plan', 'Ingresos', 'Variacion', 'Turnos pagos', 'Total turnos', 'Ticket promedio', 'Ultimo turno pago'].map((h) => (
                      <th key={h} className="afp-th">{h}</th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {companies.length === 0 ? (
                    <tr className="afp-empty-row">
                      <td colSpan={8}>No hay datos para el periodo seleccionado</td>
                    </tr>
                  ) : (
                    companies.map((co) => {
                      const avgTicketCompany = co.paidAppointments > 0
                        ? co.totalRevenue / co.paidAppointments
                        : 0;
                      const deltaColor = co.deltaRevenuePercent != null
                        ? co.deltaRevenuePercent >= 0
                          ? 'var(--color-success)'
                          : 'var(--color-error)'
                        : 'var(--color-text-tertiary)';
                      return (
                        <tr key={co.companyId} className="afp-table-row">
                          <td className="afp-td afp-td--name">{co.companyName}</td>
                          <td className="afp-td afp-td--capitalize">
                            {co.subscriptionPlan
                              ? co.subscriptionPlan.charAt(0) + co.subscriptionPlan.slice(1).toLowerCase()
                              : '—'}
                          </td>
                          <td className="afp-td afp-td--revenue">
                            {formatCurrency(co.totalRevenue)}
                          </td>
                          <td className="afp-td" style={{ color: deltaColor }}>
                            {co.deltaRevenuePercent != null ? formatPercent(co.deltaRevenuePercent) : '—'}
                          </td>
                          <td className="afp-td afp-td--center">{co.paidAppointments}</td>
                          <td className="afp-td afp-td--center">{co.totalAppointments}</td>
                          <td className="afp-td afp-td--muted">{formatCurrency(avgTicketCompany)}</td>
                          <td className="afp-td afp-td--nowrap">{formatDate(co.lastPaidAppointmentDate)}</td>
                        </tr>
                      );
                    })
                  )}
                </tbody>
              </table>
            </div>

            {totalPages > 1 && (
              <div className="afp-pagination">
                <button
                  type="button"
                  disabled={page === 0}
                  onClick={() => setPage((p) => p - 1)}
                  className="afp-page-btn"
                >
                  Anterior
                </button>
                <span className="afp-page-info">
                  Pagina {page + 1} de {totalPages} ({total} empresas)
                </span>
                <button
                  type="button"
                  disabled={page >= totalPages - 1}
                  onClick={() => setPage((p) => p + 1)}
                  className="afp-page-btn"
                >
                  Siguiente
                </button>
              </div>
            )}
          </>
        )}
      </div>
    </div>
  );
}
