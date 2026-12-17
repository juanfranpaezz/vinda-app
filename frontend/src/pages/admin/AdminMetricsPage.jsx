import React, { useState, useEffect } from 'react';
import { adminAPI } from '../../services/api/adminAPI';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import C from '../../constants/colors';
import './AdminMetricsPage.css';

function MetricCard({ title, value, color }) {
  return (
    <div className="amp-card">
      <span className="amp-card__label">{title}</span>
      <span className="amp-card__value" style={color ? { color } : undefined}>
        {value ?? '—'}
      </span>
    </div>
  );
}

export default function AdminMetricsPage() {
  const [metrics, setMetrics] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let mounted = true;
    const load = async () => {
      try {
        const data = await adminAPI.getMetrics();
        if (!mounted) return;
        setMetrics(data);
      } catch (e) {
        if (!mounted) return;
        showToast(e.message || 'Error al cargar metricas', 'error');
      } finally {
        if (mounted) setLoading(false);
      }
    };
    load();
    return () => { mounted = false; };
  }, []);

  if (loading) return <LoadingSpinnerBlock minHeight="40vh" />;

  const formatCurrency = (amount) => {
    if (amount == null) return '$0';
    return new Intl.NumberFormat('es-AR', {
      style: 'currency',
      currency: 'ARS',
      minimumFractionDigits: 0,
      maximumFractionDigits: 0,
    }).format(amount);
  };

  return (
    <div className="amp-container">
      <h1 className="amp-title">Metricas Internas</h1>
      {/* WAVE-C2 fix CAT05-V024 (audit 2026-04-25): hex hardcoded -> tokens en MetricCards */}
      <div className="amp-grid">
        <MetricCard
          title="Total empresas"
          value={metrics?.totalCompanies ?? 0}
          color="var(--color-primary)"
        />
        <MetricCard
          title="Total usuarios"
          value={metrics?.totalUsers ?? 0}
          color="var(--color-primary)"
        />
        <MetricCard
          title="Total turnos"
          value={metrics?.totalAppointments ?? 0}
          color="#7c3aed"
        />
        <MetricCard
          title="Ingresos totales"
          value={formatCurrency(metrics?.totalRevenue)}
          color={C.green}
        />
        <MetricCard
          title="Suscripciones activas"
          value={metrics?.activeSubscriptions ?? 0}
          color="var(--color-warning)"
        />
        <MetricCard
          title="Nuevos registros este mes"
          value={metrics?.newSignupsThisMonth ?? 0}
          color={C.blue}
        />
      </div>
    </div>
  );
}
