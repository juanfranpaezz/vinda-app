import React, { useEffect, useState } from 'react';
import { Link, useNavigate, useLocation } from 'react-router-dom';
import { LayoutGrid, Users, UserCircle, Building2, BarChart3, Settings, CalendarHeart, Bell, AlertTriangle, Link2, Copy, CheckCircle, ChevronRight, Clock, UserX, Shuffle, ListOrdered, GraduationCap, UserCheck, CalendarDays } from 'lucide-react';
import { useAuth } from '../../state/AuthContext';
import { useNavContextMode } from '../../hooks/useNavContextMode';
import Card from '../../components/ui/Card';
import Button from '../../components/ui/Button';
import { companyStatsAPI } from '../../services/api/ownerClientsAPI';
import { reminderConfigAPI } from '../../services/api/reminderConfigAPI';
import { holidayConfigAPI } from '../../services/api/holidayConfigAPI';
import { showToast } from '../../utils/showToast';
import OnboardingChecklist from '../../components/owner/OnboardingChecklist';
import QuickScheduleWizard from '../../components/owner/QuickScheduleWizard';
import OnboardingTooltips from '../../components/owner/OnboardingTooltips';
import PaymentReadinessCard from '../../components/owner/PaymentReadinessCard';
import './OwnerSummaryPage.css';

/**
 * PO §31 — Resumen del dueño/supervisor: atajo al modo Personal y enlaces operativos.
 */
const OwnerSummaryPage = () => {
  const { currentCompany, isOwner, isSupervisor, loading } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const canBusiness = isOwner || isSupervisor;
  const { setNavMode } = useNavContextMode(canBusiness, location.pathname);

  // SETUP-01: Redirect new owners to company setup if they have no company yet.
  useEffect(() => {
    if (!loading && currentCompany === null && !isSupervisor) {
      navigate('/owner/company-setup', { replace: true });
    }
  }, [loading, currentCompany, isSupervisor, navigate]);

  // PV-01: Quick Schedule Wizard
  const [wizardOpen, setWizardOpen] = useState(false);

  useEffect(() => {
    if (location.state?.openWizard) {
      setWizardOpen(true);
      window.history.replaceState({}, document.title);
    }
  }, [location.state]);

  const [hasActivity, setHasActivity] = useState(true);
  const [reminderStatus, setReminderStatus] = useState(null);

  useEffect(() => {
    const checkActivity = async () => {
      if (!currentCompany?.companyId) return;
      try {
        const hasFuture = await companyStatsAPI.hasFutureSlots(currentCompany.companyId);
        setHasActivity(hasFuture);
      } catch {
        setHasActivity(true);
      }
    };
    checkActivity();
  }, [currentCompany?.companyId]);

  useEffect(() => {
    const checkReminders = async () => {
      if (!currentCompany?.companyId) return;
      try {
        const configs = await reminderConfigAPI.list(currentCompany.companyId);
        setReminderStatus(Array.isArray(configs) ? configs : []);
      } catch {
        setReminderStatus([]);
      }
    };
    checkReminders();
  }, [currentCompany?.companyId]);

  // Professionals working today (MIS-007)
  const [professionalsToday, setProfessionalsToday] = useState(null);

  useEffect(() => {
    const loadProfessionalsToday = async () => {
      if (!currentCompany?.companyId) return;
      try {
        const data = await companyStatsAPI.getProfessionalsToday(currentCompany.companyId);
        setProfessionalsToday(Array.isArray(data) ? data : []);
      } catch {
        setProfessionalsToday([]);
      }
    };
    loadProfessionalsToday();
  }, [currentCompany?.companyId]);

  // PV-06: Revenue summary widget
  const [revenueSummary, setRevenueSummary] = useState(null);

  useEffect(() => {
    const loadRevenue = async () => {
      if (!currentCompany?.companyId) return;
      try {
        const [weekData, monthData] = await Promise.all([
          companyStatsAPI.getSummary(currentCompany.companyId, 'THIS_WEEK'),
          companyStatsAPI.getSummary(currentCompany.companyId, 'THIS_MONTH'),
        ]);
        setRevenueSummary({ week: weekData, month: monthData });
      } catch {
        setRevenueSummary(null);
      }
    };
    loadRevenue();
  }, [currentCompany?.companyId]);

  // PV-19: Pending approvals count
  const [pendingApprovalsCount, setPendingApprovalsCount] = useState(0);

  useEffect(() => {
    const loadPendingApprovals = async () => {
      if (!currentCompany?.companyId) return;
      try {
        const count = await companyStatsAPI.getPendingApprovalsCount(currentCompany.companyId);
        setPendingApprovalsCount(typeof count === 'number' ? count : 0);
      } catch {
        setPendingApprovalsCount(0);
      }
    };
    loadPendingApprovals();
  }, [currentCompany?.companyId]);

  // Holiday/closure banner state
  const [todayHoliday, setTodayHoliday] = useState(null);

  useEffect(() => {
    const checkTodayHoliday = async () => {
      if (!currentCompany?.companyId) return;
      try {
        const config = await holidayConfigAPI.getConfig(currentCompany.companyId);
        if (!config?.considerHolidays) { setTodayHoliday(false); return; }
        const todayStr = new Date().toISOString().split('T')[0];
        const customBlocked = (config.customBlockedDates || []).find(d => d.date === todayStr);
        if (customBlocked) { setTodayHoliday({ name: customBlocked.reason || 'Día bloqueado' }); return; }
        const exclusions = new Set((config.exclusions || []).map(e => e.date || e));
        const holiday = (config.holidays || []).find(h => h.date === todayStr && !exclusions.has(h.date));
        setTodayHoliday(holiday ? { name: holiday.name || holiday.localName || 'Feriado' } : false);
      } catch {
        setTodayHoliday(false);
      }
    };
    checkTodayHoliday();
  }, [currentCompany?.companyId]);

  const goPersonal = () => {
    setNavMode('personal');
    navigate('/client/agenda');
  };

  const getBookingUrl = () => {
    const base = import.meta.env.VITE_APP_BASE_URL || window.location.origin;
    return `${base}/reservar/${currentCompany?.companyId}`;
  };

  const copyBookingLink = async () => {
    const url = getBookingUrl();
    try {
      await navigator.clipboard.writeText(url);
      showToast('¡Link copiado!', 'success');
    } catch {
      const el = document.createElement('textarea');
      el.value = url;
      document.body.appendChild(el);
      el.select();
      document.execCommand('copy');
      document.body.removeChild(el);
      showToast('¡Link copiado!', 'success');
    }
  };

  const tile = (to, icon, title, desc) => (
    <Link to={to} className="osp-tile-link">
      <Card style={{ padding: 'var(--space-4)', height: '100%', transition: `box-shadow var(--transition-fast), border-color var(--transition-fast)` }}>
        <div className="osp-tile__header">
          <div className="osp-tile__icon">{icon}</div>
          <div>
            <div className="osp-tile__name">{title}</div>
            <div className="osp-tile__desc">{desc}</div>
          </div>
        </div>
      </Card>
    </Link>
  );

  return (
    <div className="osp-page">

      {/* Banner: sin turnos disponibles */}
      {!hasActivity && (
        <div className="osp-banner">
          <AlertTriangle size={22} className="osp-banner__icon" />
          <div className="osp-banner__body">
            <div className="osp-banner__title">
              Tu negocio no tiene turnos disponibles para clientes
            </div>
            <div className="osp-banner__desc">
              Configurá tus horarios de atención en menos de 1 minuto con nuestro asistente rápido.
            </div>
            <div className="osp-banner__actions">
              <Button
                type="button"
                variant="primary"
                className="osp-banner__btn"
                onClick={() => setWizardOpen(true)}
              >
                Configurar horarios rápido
              </Button>
              <Button
                type="button"
                variant="secondary"
                className="osp-banner__btn"
                onClick={() => navigate('/dashboard/branches')}
              >
                Configuración avanzada
              </Button>
            </div>
          </div>
        </div>
      )}

      {/* Banner: closed today (holiday or custom block) */}
      {todayHoliday && (
        <div className="osp-banner osp-banner--holiday">
          <AlertTriangle size={20} className="osp-banner__icon" />
          <div className="osp-holiday-text">
            <strong>Tu negocio está cerrado hoy</strong>
            {todayHoliday.name && ` — ${todayHoliday.name}`}
            {'. '}
            <Link to="/owner/company-settings" className="osp-inline-link">
              Ir a Configuración
            </Link>
          </div>
        </div>
      )}

      {/* Onboarding checklist (MIS-001) */}
      {currentCompany?.companyId && (
        <OnboardingChecklist companyId={currentCompany.companyId} onOpenQuickSchedule={() => setWizardOpen(true)} />
      )}

      {/* PV-11: Onboarding tooltips */}
      {currentCompany?.companyId && (
        <OnboardingTooltips companyId={currentCompany.companyId} />
      )}

      {/* Bloque F — Widget de readiness para cobrar.
          Solo se monta si el owner tiene companyId y el endpoint está disponible.
          Fallback silencioso si F backend aún no está desplegado. */}
      {currentCompany?.companyId && (
        <PaymentReadinessCard companyId={currentCompany.companyId} />
      )}

      <div className="osp-header">
        <div>
          <h1 className="osp-title">Resumen del negocio</h1>
          {currentCompany?.companyName && (
            <p className="osp-subtitle">
              Empresa activa: <strong>{currentCompany.companyName}</strong>
            </p>
          )}
        </div>
        <Button type="button" variant="outline" onClick={goPersonal} className="osp-btn-flex">
          <CalendarHeart size={18} />
          Modo Personal (turnos y calendario)
        </Button>
      </div>

      <p className="osp-help-text">
        Este panel no reemplaza tu agenda personal: usá el botón de arriba o el conmutador <strong>Personal / Mi negocio</strong> en la barra para volver a tus turnos como cliente.
      </p>

      {/* Booking link card — prominent CTA */}
      {currentCompany?.companyId && (
        <div className="osp-booking-card">
          <Link2 size={22} className="osp-booking-card__icon" />
          <div className="osp-booking-card__body">
            <div className="osp-booking-card__title">
              Tu link de reservas
            </div>
            <div className="osp-booking-card__url">
              {getBookingUrl()}
            </div>
          </div>
          <Button
            type="button"
            variant="primary"
            onClick={copyBookingLink}
            className="osp-btn-flex-sm"
          >
            <Copy size={16} />
            Copiar link
          </Button>
        </div>
      )}

      {/* PV-06: Revenue summary widget */}
      {revenueSummary && (
        <div className="osp-revenue-grid">
          {/* Turnos realizados esta semana */}
          <div className="osp-stat-card">
            <div className="osp-stat-card__label">Turnos semana</div>
            <div className="osp-stat-card__value">{revenueSummary.week?.completedCount ?? 0}</div>
            {revenueSummary.week?.completionRate != null && (
              <div className="osp-stat-card__delta">
                {Math.round(revenueSummary.week.completionRate * 100)}% asistencia
              </div>
            )}
          </div>

          {/* Ingresos semana */}
          <div className="osp-stat-card">
            <div className="osp-stat-card__label">Ingresos semana</div>
            <div className="osp-stat-card__value osp-stat-card__value--success">
              ${Number(revenueSummary.week?.registeredIncome ?? 0).toLocaleString('es-AR')}
            </div>
            {revenueSummary.week?.deltaIncomePercent != null && (
              <div className={`osp-stat-card__delta ${revenueSummary.week.deltaIncomePercent >= 0 ? 'osp-stat-card__delta--positive' : 'osp-stat-card__delta--negative'}`}>
                {revenueSummary.week.deltaIncomePercent >= 0 ? '+' : ''}{Math.round(revenueSummary.week.deltaIncomePercent)}% vs anterior
              </div>
            )}
          </div>

          {/* Ingresos mes */}
          <div className="osp-stat-card">
            <div className="osp-stat-card__label">Ingresos mes</div>
            <div className="osp-stat-card__value osp-stat-card__value--success">
              ${Number(revenueSummary.month?.registeredIncome ?? 0).toLocaleString('es-AR')}
            </div>
            {revenueSummary.month?.deltaIncomePercent != null && (
              <div className={`osp-stat-card__delta ${revenueSummary.month.deltaIncomePercent >= 0 ? 'osp-stat-card__delta--positive' : 'osp-stat-card__delta--negative'}`}>
                {revenueSummary.month.deltaIncomePercent >= 0 ? '+' : ''}{Math.round(revenueSummary.month.deltaIncomePercent)}% vs anterior
              </div>
            )}
          </div>

          {/* Clientes únicos */}
          <div className="osp-stat-card">
            <div className="osp-stat-card__label">Clientes mes</div>
            <div className="osp-stat-card__value">{revenueSummary.month?.uniqueClients ?? 0}</div>
            {revenueSummary.month?.deltaClientsPercent != null && (
              <div className={`osp-stat-card__delta ${revenueSummary.month.deltaClientsPercent >= 0 ? 'osp-stat-card__delta--positive' : 'osp-stat-card__delta--negative'}`}>
                {revenueSummary.month.deltaClientsPercent >= 0 ? '+' : ''}{Math.round(revenueSummary.month.deltaClientsPercent)}% vs anterior
              </div>
            )}
          </div>
        </div>
      )}

      {/* Reminder status badge */}
      {reminderStatus !== null && (
        <div className={`osp-reminder-badge ${reminderStatus.length > 0 ? 'osp-reminder-badge--active' : 'osp-reminder-badge--inactive'}`}>
          {reminderStatus.length > 0 ? (
            <>
              <CheckCircle size={14} />
              Recordatorios: Email activo ({reminderStatus.length} regla{reminderStatus.length !== 1 ? 's' : ''})
            </>
          ) : (
            <>
              <Bell size={14} />
              Recordatorios: No configurados
              <Link to="/owner/company-settings" className="osp-inline-link--ml">
                Configurar
              </Link>
            </>
          )}
        </div>
      )}

      {/* PV-19: Pending approvals badge */}
      {pendingApprovalsCount > 0 && (
        <Link to="/owner/agenda" className="osp-approvals-link">
          <div className="osp-approvals">
            <div className="osp-approvals__badge">{pendingApprovalsCount}</div>
            <div>
              <div className="osp-approvals__title">
                {pendingApprovalsCount === 1 ? 'Turno pendiente de aprobación' : 'Turnos pendientes de aprobación'}
              </div>
              <div className="osp-approvals__desc">
                {pendingApprovalsCount === 1
                  ? 'Hay 1 turno que requiere tu revisión manual'
                  : `Hay ${pendingApprovalsCount} turnos que requieren tu revisión manual`}
              </div>
            </div>
            <ChevronRight size={18} className="osp-approvals__chevron" />
          </div>
        </Link>
      )}

      <div className="osp-tiles-grid">
        {tile('/owner/agenda', <CalendarDays size={22} />, 'Agenda del día', 'Todos los turnos de hoy por profesional')}
        {tile('/dashboard/clients', <Users size={22} />, 'Clientes', 'Listado y gestión de clientes')}
        {tile('/dashboard/professionals', <UserCircle size={22} />, 'Profesionales', 'Equipo y asignaciones')}
        {tile('/dashboard/branches', <Building2 size={22} />, 'Sucursales y salas', 'Estructura operativa')}
        {isOwner && tile('/dashboard/services', <LayoutGrid size={22} />, 'Servicios', 'Duraciones y catálogo')}
        {tile('/owner/stats', <BarChart3 size={22} />, 'Estadísticas', 'Métricas del negocio')}
        {/* R-41: Finanzas tile hidden — backend not implemented, would show broken page in production */}
        {tile('/owner/reminders-sent', <Bell size={22} />, 'Recordatorios', 'Ver recordatorios automáticos enviados')}
        {tile('/owner/company-settings', <Settings size={22} />, 'Configuración', 'Ajustes de empresa')}
      </div>

      {/* Panel: profesionales con turnos hoy (MIS-007) */}
      {professionalsToday !== null && (
        <div className="osp-professionals-panel">
          <div className="osp-professionals-panel__header">
            <UserCircle size={16} className="osp-professionals-panel__header-icon" />
            <span className="osp-professionals-panel__header-text">Hoy trabajan:</span>
          </div>
          {professionalsToday.length === 0 ? (
            <p className="osp-professionals-panel__empty">
              Ningún profesional tiene turnos reservados para hoy.
            </p>
          ) : (
            <div className="osp-professionals-panel__chips">
              {professionalsToday.map((p) => (
                <span key={p.professionalId} className="osp-pro-chip">
                  {p.fullName}
                  <span className="osp-pro-chip__count">({p.appointmentsToday})</span>
                </span>
              ))}
            </div>
          )}
        </div>
      )}

      {/* Herramientas avanzadas */}
      <div className="osp-tools-section">
        <h2 className="osp-tools-section__title">Herramientas avanzadas</h2>
        <div className="osp-tools-section__chips">
          {[
            { to: '/owner/strikes',                    icon: <UserX size={14} />,        label: 'Penalizaciones' },
            { to: '/owner/substitutions',              icon: <Shuffle size={14} />,      label: 'Suplencias' },
            { to: '/dashboard/emergency-appointments', icon: <Clock size={14} />,        label: 'Turnos de última hora' },
            { to: '/dashboard/waitlist',               icon: <ListOrdered size={14} />,  label: 'Lista de espera' },
            { to: '/owner/fixed-classes',              icon: <GraduationCap size={14} />, label: 'Clases fijas' },
            { to: '/owner/walk-in-clients',            icon: <UserCheck size={14} />,    label: 'Walk-in (presenciales)' },
          ].map(({ to, icon, label }) => (
            <Link key={to} to={to} className="osp-tool-chip">
              {icon}
              {label}
              <ChevronRight size={12} className="osp-tool-chip__chevron" />
            </Link>
          ))}
        </div>
      </div>

      {/* PV-01: Quick Schedule Wizard */}
      <QuickScheduleWizard
        isOpen={wizardOpen}
        onClose={() => setWizardOpen(false)}
        onComplete={() => {
          setHasActivity(true);
          showToast('¡Horarios configurados! Tu negocio ya puede recibir reservas.', 'success');
        }}
      />
    </div>
  );
};

export default OwnerSummaryPage;
