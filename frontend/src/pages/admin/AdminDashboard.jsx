import React, { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { adminAPI } from '../../services/api/adminAPI';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import C from '../../constants/colors';
import './AdminDashboard.css';

function MetricCard({ title, value, sub, color }) {
  return (
    <div className="adash-metric-card">
      <span className="adash-metric-label">{title}</span>
      <span className="adash-metric-value" style={color ? { color } : undefined}>{value ?? '—'}</span>
      {sub && <span className="adash-metric-sub">{sub}</span>}
    </div>
  );
}

const SEVERITY_COLOR = {
  HIGH: C.red,
  MEDIUM: C.yellow,
  LOW: C.muted,
};

// WAVE-C2 fix CAT05-V024 (audit 2026-04-25): hex hardcoded -> design token
const SEVERITY_BG = {
  HIGH: C.redBg,
  MEDIUM: C.yellowBg,
  LOW: 'var(--color-surface)',
};

function HealthAlertCard({ signal, navigate }) {
  const severity = signal.severity || 'LOW';
  return (
    <div
      role="button"
      tabIndex={0}
      onClick={() => navigate('/admin/health')}
      onKeyDown={(e) => e.key === 'Enter' && navigate('/admin/health')}
      className="adash-alert-card"
      style={{
        background: SEVERITY_BG[severity],
        border: `1px solid ${SEVERITY_COLOR[severity]}33`,
      }}
    >
      <div>
        <div className="adash-alert-label">{signal.label}</div>
        {signal.description && (
          <div className="adash-alert-desc">{signal.description}</div>
        )}
      </div>
      <span
        className="adash-alert-count"
        style={{ background: SEVERITY_COLOR[severity] }}
      >
        {signal.count}
      </span>
    </div>
  );
}

export default function AdminDashboard() {
  const navigate = useNavigate();
  const [stats, setStats] = useState(null);
  const [health, setHealth] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let mounted = true;
    const load = async () => {
      try {
        const [statsData, healthData] = await Promise.all([
          adminAPI.getStats(),
          adminAPI.getHealth(),
        ]);
        if (!mounted) return;
        setStats(statsData);
        setHealth(healthData);
      } catch (e) {
        if (!mounted) return;
        showToast(e.message || 'Error al cargar datos', 'error');
      } finally {
        if (mounted) setLoading(false);
      }
    };
    load();
    return () => { mounted = false; };
  }, []);

  if (loading) return <LoadingSpinnerBlock minHeight="40vh" />;

  // Health signals — flatten to a list for display
  const healthSignals = [];
  if (health) {
    if (health.inactiveCompanies?.length > 0) {
      healthSignals.push({
        label: 'Empresas inactivas',
        description: 'Sin turnos hace +30 dias',
        count: health.inactiveCompanies.length,
        severity: 'HIGH',
      });
    }
    if (health.incompleteOnboarding?.length > 0) {
      healthSignals.push({
        label: 'Onboarding incompleto',
        description: 'Empresas que no completaron la configuracion',
        count: health.incompleteOnboarding.length,
        severity: 'MEDIUM',
      });
    }
    if (health.stuckAppointments?.length > 0) {
      healthSignals.push({
        label: 'Turnos pendientes',
        description: 'Turnos sin resolver por mas de 1 dia',
        count: health.stuckAppointments.length,
        severity: 'HIGH',
      });
    }
    if (health.highCancellationRates?.length > 0) {
      healthSignals.push({
        label: 'Alta tasa de cancelacion',
        description: 'Empresas con cancelaciones > 30%',
        count: health.highCancellationRates.length,
        severity: 'MEDIUM',
      });
    }
  }

  return (
    <div className="adash-page">
      <h1 className="adash-title">Dashboard</h1>

      {/* Metric cards grid */}
      <div className="adash-metrics-grid">
        <MetricCard
          title="Empresas"
          value={stats?.totalCompanies ?? '—'}
          sub={`${stats?.activeCompanies ?? '—'} activas`}
          color={C.blue}
        />
        <MetricCard
          title="Usuarios"
          value={stats?.totalUsers ?? '—'}
          sub={`+${stats?.newUsersThisWeek ?? 0} esta semana`}
          color={C.blue}
        />
        <MetricCard
          title="Turnos hoy"
          value={stats?.totalAppointmentsToday ?? '—'}
          color="#7c3aed"
        />
        <MetricCard
          title="Turnos esta semana"
          value={stats?.totalAppointmentsThisWeek ?? '—'}
          color="#7c3aed"
        />
        <MetricCard
          title="Turnos este mes"
          value={stats?.totalAppointmentsThisMonth ?? '—'}
          color="#7c3aed"
        />
        <MetricCard
          title="Nuevos esta semana"
          value={
            (stats?.newUsersThisWeek ?? 0) + (stats?.newCompaniesThisWeek ?? 0)
          }
          sub={`${stats?.newUsersThisWeek ?? 0} usuarios · ${stats?.newCompaniesThisWeek ?? 0} empresas`}
          color={C.green}
        />
      </div>

      {/* Health alerts */}
      <div>
        <h2 className="adash-health-title">Alertas de salud</h2>
        {healthSignals.length === 0 ? (
          <div className="adash-health-ok">Todo en orden — no hay alertas activas.</div>
        ) : (
          <div className="adash-alerts-list">
            {healthSignals.map((s) => (
              <HealthAlertCard key={s.label} signal={s} navigate={navigate} />
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
