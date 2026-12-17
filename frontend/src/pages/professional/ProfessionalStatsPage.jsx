import React, { useState, useEffect, useCallback } from 'react';
import { professionalStatsAPI } from '../../services/api/ownerClientsAPI';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import StatCard from '../../components/owner/stats/StatCard';
import PeriodSelector from '../../components/owner/stats/PeriodSelector';
import AppointmentsChart from '../../components/owner/stats/AppointmentsChart';
import logger from '../../utils/logger';
import './ProfessionalStatsPage.css';

export default function ProfessionalStatsPage() {
  const [period, setPeriod] = useState('THIS_MONTH');
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const res = await professionalStatsAPI.getMyStats(period);
      setData(res);
    } catch (err) {
      logger.error('Error cargando estadísticas', err);
    } finally {
      setLoading(false);
    }
  }, [period]);

  useEffect(() => { load(); }, [load]);

  if (loading) {
    return (
      <div className="psp-loading">
        <LoadingSpinner />
      </div>
    );
  }

  if (data && !data.enabled) {
    return (
      <div className="psp-disabled">
        <div className="psp-disabled__icon"></div>
        <h2 className="psp-disabled__title">
          Estadísticas no habilitadas
        </h2>
        <p className="psp-disabled__msg">
          Las estadísticas de tu perfil no están habilitadas por el administrador de tu empresa.
          Contactá al dueño del negocio para activarlas.
        </p>
      </div>
    );
  }

  return (
    <div className="psp-container">
      <div className="psp-header">
        <h1 className="psp-title">
          Mis estadísticas
        </h1>
        <PeriodSelector value={period} onChange={setPeriod} />
      </div>

      {data && (
        <>
          <div className="psp-stats-grid">
            <StatCard title="Completados" value={data.completedCount}
                      delta={data.deltaCompletedPercent} />
            <StatCard title="Cancelados" value={data.cancelledCount} delta={null} />
            <StatCard title="Inasistencias" value={data.noShowCount} delta={null} />
            <StatCard title="Calificación"
                      value={data.avgRating != null ? data.avgRating.toFixed(1) : '—'}
                      delta={null} />
          </div>

          <AppointmentsChart data={data.dailyCounts} />
        </>
      )}
    </div>
  );
}
