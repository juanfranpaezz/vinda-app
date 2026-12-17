import React, { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { adminAPI } from '../../services/api/adminAPI';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import C from '../../constants/colors';
import './AdminHealth.css';

function CountBadge({ count, color }) {
  return (
    <span className="ah-count-badge" style={{ background: color }}>
      {count}
    </span>
  );
}

function SectionCard({ title, badgeCount, badgeColor, children }) {
  return (
    <div className="ah-section-card">
      <div className={`ah-section-header${badgeCount > 0 ? ' ah-section-header--bordered' : ''}`}>
        <span className="ah-section-title">{title}</span>
        {badgeCount > 0 && <CountBadge count={badgeCount} color={badgeColor} />}
        {badgeCount === 0 && <span className="ah-section-ok">Todo en orden</span>}
      </div>
      {badgeCount > 0 && <div>{children}</div>}
    </div>
  );
}

// WAVE-C2 fix CAT05-V024 (audit 2026-04-25): hover usa token --color-surface en Table rows
function Table({ columns, rows, onRowClick }) {
  return (
    <div className="ah-table-wrapper">
      <table className="ah-table">
        <thead>
          <tr>
            {columns.map((col) => (
              <th key={col}>{col}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((row, i) => (
            <tr
              key={i}
              style={{
                borderBottom: `1px solid ${C.border}`,
                cursor: onRowClick ? 'pointer' : 'default',
              }}
              onClick={() => onRowClick && onRowClick(row)}
              onMouseEnter={(e) => onRowClick && (e.currentTarget.style.background = 'var(--color-surface)')}
              onMouseLeave={(e) => onRowClick && (e.currentTarget.style.background = 'transparent')}
            >
              {row.cells.map((cell, j) => (
                <td key={j} style={{ color: cell.accent ? C.red : undefined }}>
                  {cell.value}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function MissingBadges({ steps }) {
  if (!Array.isArray(steps) || steps.length === 0) return <span className="ah-missing-dash">—</span>;
  return (
    <span className="ah-missing-badges">
      {steps.map((s) => (
        <span key={s} className="ah-missing-badge">{s}</span>
      ))}
    </span>
  );
}

const fmt = (d) =>
  d ? new Date(d).toLocaleDateString('es-AR', { day: '2-digit', month: '2-digit', year: '2-digit' }) : '—';

export default function AdminHealth() {
  const navigate = useNavigate();
  const [health, setHealth] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let mounted = true;
    adminAPI.getHealth()
      .then((data) => { if (mounted) setHealth(data); })
      .catch((e) => { if (mounted) showToast(e.message || 'Error al cargar salud', 'error'); })
      .finally(() => { if (mounted) setLoading(false); });
    return () => { mounted = false; };
  }, []);

  if (loading) return <LoadingSpinnerBlock minHeight="40vh" />;
  if (!health) return null;

  const inactive = health.inactiveCompanies || [];
  const incomplete = health.incompleteOnboarding || [];
  const pending = health.stuckAppointments || [];
  const highCancel = health.highCancellationRates || [];

  return (
    <div className="ah-page">
      <h1 className="ah-page-title">Salud de plataforma</h1>

      {/* Empresas inactivas */}
      <SectionCard
        title="Empresas inactivas (sin turnos +30 días)"
        badgeCount={inactive.length}
        badgeColor={C.red}
      >
        <Table
          columns={['Empresa', 'Días sin turnos', 'Último turno']}
          rows={inactive.map((co) => ({
            id: co.id,
            cells: [
              { value: co.name },
              { value: co.daysSinceLastAppointment ?? '—', accent: (co.daysSinceLastAppointment ?? 0) > 60 },
              { value: fmt(co.lastAppointmentAt) },
            ],
          }))}
          onRowClick={(row) => navigate(`/admin/companies/${row.id}`)}
        />
      </SectionCard>

      {/* Onboarding incompleto */}
      <SectionCard
        title="Onboarding incompleto"
        badgeCount={incomplete.length}
        badgeColor={C.yellow}
      >
        <Table
          columns={['Empresa', 'Pasos faltantes', 'Creada']}
          rows={incomplete.map((co) => ({
            id: co.id,
            cells: [
              { value: co.name },
              { value: <MissingBadges steps={co.missingSteps} /> },
              { value: fmt(co.createdAt) },
            ],
          }))}
          onRowClick={(row) => navigate(`/admin/companies/${row.id}`)}
        />
      </SectionCard>

      {/* Turnos pendientes */}
      <SectionCard
        title="Turnos pendientes"
        badgeCount={pending.length}
        badgeColor={C.red}
      >
        <Table
          columns={['ID', 'Empresa', 'Fecha', 'Días pendiente', 'Estado']}
          rows={pending.map((ap) => ({
            id: ap.companyId,
            cells: [
              { value: ap.id },
              { value: ap.companyName || ap.companyId },
              { value: fmt(ap.appointmentDate) },
              { value: ap.daysPending ?? '—', accent: (ap.daysPending ?? 0) > 3 },
              { value: ap.status || '—' },
            ],
          }))}
          onRowClick={(row) => row.id && navigate(`/admin/companies/${row.id}`)}
        />
      </SectionCard>

      {/* Alta tasa de cancelación */}
      <SectionCard
        title="Alta tasa de cancelación (> 30%)"
        badgeCount={highCancel.length}
        badgeColor={C.orange}
      >
        <Table
          columns={['Empresa', 'Tasa de cancelación', 'Período']}
          rows={highCancel.map((co) => ({
            id: co.id,
            cells: [
              { value: co.name },
              { value: co.cancellationRate != null ? `${(co.cancellationRate * 100).toFixed(1)}%` : '—', accent: (co.cancellationRate ?? 0) > 0.5 },
              { value: co.period || '—' },
            ],
          }))}
          onRowClick={(row) => navigate(`/admin/companies/${row.id}`)}
        />
      </SectionCard>
    </div>
  );
}
