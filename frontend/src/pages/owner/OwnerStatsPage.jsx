import React, { useState, useEffect, useCallback } from 'react';
import { useAuth } from '../../state/AuthContext';
import { companyStatsAPI } from '../../services/api/ownerClientsAPI';
import { ownerAPI } from '../../services/api/ownerAPI';
import { statsPeriodToDateRange } from '../../utils/statsPeriodUtils';
import { downloadOwnerAppointmentsCsv, downloadOwnerAppointmentsPdf } from '../../services/api/ownerReportsAPI';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import ErrorMessage from '../../components/ui/ErrorMessage';
import StatCard from '../../components/owner/stats/StatCard';
import PeriodSelector from '../../components/owner/stats/PeriodSelector';
import BranchFilter from '../../components/owner/stats/BranchFilter';
import AppointmentsChart from '../../components/owner/stats/AppointmentsChart';
import TopServicesTable from '../../components/owner/stats/TopServicesTable';
import ProfessionalPerformanceTable from '../../components/owner/stats/ProfessionalPerformanceTable';
import logger from '../../utils/logger';
import './OwnerStatsPage.css';

export default function OwnerStatsPage() {
  const { currentCompany } = useAuth();
  const companyId = currentCompany?.companyId;

  const [period, setPeriod] = useState('THIS_MONTH');
  const [branchId, setBranchId] = useState(null);
  const [branches, setBranches] = useState([]);
  const [summary, setSummary] = useState(null);
  const [dailyCounts, setDailyCounts] = useState([]);
  const [topServices, setTopServices] = useState([]);
  const [profPerformance, setProfPerformance] = useState([]);
  const [loading, setLoading] = useState(true);
  const [statsError, setStatsError] = useState(null);
  const [professionals, setProfessionals] = useState([]);
  const [exportProfessionalId, setExportProfessionalId] = useState('');
  const [exporting, setExporting] = useState(false);
  const [exportingPdf, setExportingPdf] = useState(false);

  useEffect(() => {
    if (!companyId) return;
    ownerAPI.getBranches().then((data) => {
      if (Array.isArray(data)) setBranches(data);
    }).catch(() => {});
  }, [companyId]);

  useEffect(() => {
    if (!companyId) return;
    ownerAPI.getProfessionals(companyId).then((data) => {
      if (Array.isArray(data)) setProfessionals(data);
    }).catch(() => {});
  }, [companyId]);

  const loadStats = useCallback(async () => {
    if (!companyId) return;
    setLoading(true);
    setStatsError(null);
    try {
      const [sum, daily, services, profs] = await Promise.all([
        companyStatsAPI.getSummary(companyId, period, branchId),
        companyStatsAPI.getAppointmentsOverTime(companyId, period, branchId),
        companyStatsAPI.getTopServices(companyId, period, branchId),
        companyStatsAPI.getProfessionalPerformance(companyId, period, branchId),
      ]);
      setSummary(sum);
      setDailyCounts(daily);
      setTopServices(services);
      setProfPerformance(profs);
    } catch (err) {
      logger.error('Error cargando estadísticas', err);
      setStatsError('No se pudieron cargar las estadísticas. Intentá de nuevo.');
    } finally {
      setLoading(false);
    }
  }, [companyId, period, branchId]);

  useEffect(() => { loadStats(); }, [loadStats]);

  const buildExportOptions = () => {
    const { startDate, endDate } = statsPeriodToDateRange(period);
    return { startDate, endDate, branchId, professionalId: exportProfessionalId || undefined };
  };

  const handleExportError = async (e, label) => {
    logger.error(`Export ${label} error`, e);
    const msg = e?.response?.data instanceof Blob
      ? await e.response.data.text().then((t) => {
          try { return JSON.parse(t).message || t; } catch { return t || `Error al exportar ${label}`; }
        })
      : (e?.message || `No se pudo exportar el ${label}`);
    alert(msg);
  };

  const handleExportCsv = async () => {
    if (!companyId || exporting) return;
    setExporting(true);
    try {
      await downloadOwnerAppointmentsCsv(companyId, buildExportOptions());
    } catch (e) {
      await handleExportError(e, 'CSV');
    } finally {
      setExporting(false);
    }
  };

  const handleExportPdf = async () => {
    if (!companyId || exportingPdf) return;
    setExportingPdf(true);
    try {
      await downloadOwnerAppointmentsPdf(companyId, buildExportOptions());
    } catch (e) {
      await handleExportError(e, 'PDF');
    } finally {
      setExportingPdf(false);
    }
  };

  if (!companyId) {
    return <div className="osp-no-company">No se encontró empresa asociada.</div>;
  }

  return (
    <div className="osp-page">
      <div className="osp-header">
        <h1 className="osp-title">Estadísticas</h1>
        <div className="osp-controls">
          <PeriodSelector value={period} onChange={setPeriod} />
          <BranchFilter branches={branches} value={branchId} onChange={setBranchId} />
          <select
            aria-label="Profesional para exportar CSV"
            value={exportProfessionalId}
            onChange={(e) => setExportProfessionalId(e.target.value)}
            className="osp-prof-select"
          >
            <option value="">Todos los profesionales</option>
            {professionals.map((p) => (
              <option key={p.id} value={String(p.id)}>{p.fullName || p.email || `#${p.id}`}</option>
            ))}
          </select>
          <button
            type="button"
            onClick={handleExportCsv}
            disabled={exporting}
            className="osp-export-btn"
          >
            {exporting ? 'Exportando…' : 'Exportar CSV'}
          </button>
          {/* R-41: PDF export hidden — backend returns 400 for format=pdf (only CSV implemented). Re-enable in V2 when PDF generation is built. */}
          {false && (
            <button
              type="button"
              onClick={handleExportPdf}
              disabled={exportingPdf}
              className="osp-export-btn osp-export-btn--pdf"
            >
              {exportingPdf ? 'Generando PDF…' : 'Exportar PDF'}
            </button>
          )}
        </div>
      </div>

      {statsError && <ErrorMessage message={statsError} onRetry={loadStats} />}

      {loading ? (
        <div className="osp-loading"><LoadingSpinner /></div>
      ) : (
        <>
          {summary && (
            <div className="osp-summary-grid">
              <StatCard title="Completados" value={summary.completedCount} delta={summary.deltaCompletedPercent} />
              <StatCard title="Cancelados" value={summary.cancelledCount} delta={summary.deltaCancelledPercent} />
              <StatCard title="Inasistencias" value={summary.noShowCount} delta={null} />
              <StatCard title="Clientes únicos" value={summary.uniqueClients} delta={summary.deltaClientsPercent} />
              <StatCard title="Ingresos" value={summary.registeredIncome} delta={summary.deltaIncomePercent} format="currency" />
            </div>
          )}

          <div className="osp-chart-wrap">
            <AppointmentsChart data={dailyCounts} />
          </div>

          <div className="osp-tables-grid">
            <TopServicesTable services={topServices} />
            <ProfessionalPerformanceTable professionals={profPerformance} />
          </div>
        </>
      )}
    </div>
  );
}
