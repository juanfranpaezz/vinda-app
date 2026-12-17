import React, { useState, useEffect, useCallback } from 'react';
import { useParams, useNavigate } from 'react-router-dom';
import {
  ArrowLeft,
  User,
  Phone,
  Mail,
  Calendar,
  CheckCircle,
  XCircle,
  AlertTriangle,
  ShieldOff,
  CreditCard,
  Award,
  Clock,
} from 'lucide-react';
import { useAuth } from '../../state/AuthContext';
import Card from '../../components/ui/Card';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import { ownerClientsAPI } from '../../services/api/ownerClientsAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import './OwnerClientDetailPage.css';

/**
 * OwnerClientDetailPage — CRM detail view for a single client (MIS-002).
 *
 * Route: /dashboard/clients/:clientId
 *
 * Shows:
 * - Header: name, contact info (hidden for visited-only clients)
 * - Stats: total / completed / cancelled / no-shows / strikes
 * - Appointment history table (last 50)
 * - Active memberships
 * - Credit packages
 */
const STATUS_LABELS = {
  COMPLETED: 'Completado',
  CONFIRMED: 'Confirmado',
  PENDING: 'Pendiente',
  PENDING_APPROVAL: 'Pendiente aprobación',
  PENDING_PROFESSIONAL_APPROVAL: 'Pendiente profesional',
  EMERGENCY_PENDING: 'Emergencia pendiente',
  CANCELLED: 'Cancelado',
  NO_SHOW: 'No asistió',
  AVAILABLE: 'Disponible',
};

const STATUS_COLORS = {
  COMPLETED: { bg: 'var(--color-success-bg)', color: 'var(--color-success)' },
  CONFIRMED: { bg: 'var(--color-info-bg)', color: 'var(--color-primary)' },
  PENDING: { bg: 'var(--color-warning-bg)', color: 'var(--color-warning)' },
  PENDING_APPROVAL: { bg: 'var(--color-warning-bg)', color: 'var(--color-warning)' },
  PENDING_PROFESSIONAL_APPROVAL: { bg: 'var(--color-warning-bg)', color: 'var(--color-warning)' },
  EMERGENCY_PENDING: { bg: '#fce7f3', color: '#9d174d' },
  CANCELLED: { bg: 'var(--color-error-bg)', color: 'var(--color-error)' },
  NO_SHOW: { bg: '#fde8d8', color: '#c2410c' },
  AVAILABLE: { bg: 'var(--color-surface-raised)', color: 'var(--color-text-secondary)' },
};

const formatDate = (dateString) => {
  if (!dateString) return '—';
  return new Date(dateString).toLocaleDateString('es-AR', {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
  });
};

const StatCard = ({ icon, label, value, color }) => (
  <div className="ocdp-stat-card">
    <div style={{ color }}>{icon}</div>
    <div className="ocdp-stat-value" style={color ? { color } : undefined}>
      {value ?? '—'}
    </div>
    <div className="ocdp-stat-label">
      {label}
    </div>
  </div>
);

const OwnerClientDetailPage = () => {
  const { clientId } = useParams();
  const navigate = useNavigate();
  const { currentCompany } = useAuth();
  const [detail, setDetail] = useState(null);
  const [loading, setLoading] = useState(true);

  const loadDetail = useCallback(async () => {
    if (!currentCompany?.companyId || !clientId) return;
    try {
      setLoading(true);
      const data = await ownerClientsAPI.getClientDetail(currentCompany.companyId, clientId);
      setDetail(data);
    } catch (error) {
      logger.error('Error loading client detail', error);
      showToast('No se pudo cargar el detalle del cliente', 'error');
      navigate('/dashboard/clients');
    } finally {
      setLoading(false);
    }
  }, [currentCompany?.companyId, clientId, navigate]);

  useEffect(() => {
    loadDetail();
  }, [loadDetail]);

  if (loading) {
    return <LoadingSpinnerBlock minHeight="300px" />;
  }

  if (!detail) return null;

  const initials = (detail.fullName || '?')
    .split(' ')
    .slice(0, 2)
    .map((w) => w.charAt(0).toUpperCase())
    .join('');

  return (
    <div className="ocdp-root">

      {/* ── Back button ── */}
      <button
        onClick={() => navigate('/dashboard/clients')}
        className="ocdp-back-btn"
      >
        <ArrowLeft size={16} />
        Volver a Mis Clientes
      </button>

      {/* ── Client header ── */}
      <Card className="ocdp-card">
        <div className="ocdp-header">
          <div className="ocdp-avatar">
            {initials}
          </div>

          <div className="ocdp-info">
            <div className="ocdp-name-row">
              <h1 className="ocdp-name">
                {detail.fullName}
              </h1>
              {detail.isBlocked && (
                <span className="ocdp-badge--blocked">
                  <ShieldOff size={12} />
                  Bloqueado
                </span>
              )}
              {detail.visitedOnly && (
                <span className="ocdp-badge--visited">
                  Sin cuenta VINDA
                </span>
              )}
            </div>

            <div className="ocdp-contact-row">
              {detail.email && (
                <span className="ocdp-contact-item">
                  <Mail size={14} />
                  {detail.email}
                </span>
              )}
              {detail.phone && (
                <span className="ocdp-contact-item">
                  <Phone size={14} />
                  {detail.phone}
                </span>
              )}
              {detail.registeredAt && (
                <span className="ocdp-contact-item ocdp-contact-item--muted">
                  <Calendar size={14} />
                  Primera visita: {formatDate(detail.registeredAt)}
                </span>
              )}
            </div>

            {detail.visitedOnly && (
              <p className="ocdp-visited-note">
                Este cliente visitó tu negocio pero no tiene cuenta en VINDA. Sus datos de contacto no están disponibles.
              </p>
            )}
          </div>
        </div>
      </Card>

      {/* ── Stats cards ── */}
      <div className="ocdp-stats">
        <StatCard
          icon={<Calendar size={20} />}
          label="Turnos totales"
          value={detail.totalAppointments}
          color="var(--color-accent)"
        />
        <StatCard
          icon={<CheckCircle size={20} />}
          label="Completados"
          value={detail.completedAppointments}
          color="var(--color-success)"
        />
        <StatCard
          icon={<XCircle size={20} />}
          label="Cancelados"
          value={detail.cancelledAppointments}
          color="var(--color-error)"
        />
        <StatCard
          icon={<Clock size={20} />}
          label="No asistió"
          value={detail.noShowCount}
          color="#ea580c"
        />
        <StatCard
          icon={<AlertTriangle size={20} />}
          label="Strikes"
          value={detail.strikeCount}
          color={detail.strikeCount > 0 ? 'var(--color-warning)' : 'var(--color-text-tertiary)'}
        />
      </div>

      {/* ── Active memberships ── */}
      {detail.activeMemberships && detail.activeMemberships.length > 0 && (
        <Card className="ocdp-card">
          <h2 className="ocdp-section-title">
            <Award size={18} className="ocdp-section-title-icon" />
            Membresías activas
          </h2>
          <div className="ocdp-item-list">
            {detail.activeMemberships.map((m) => (
              <div key={m.membershipId} className="ocdp-membership-row">
                <span className="ocdp-membership-name">{m.planName}</span>
                <span className="ocdp-membership-dates">
                  {formatDate(m.startDate)} → {formatDate(m.endDate)}
                </span>
              </div>
            ))}
          </div>
        </Card>
      )}

      {/* ── Credit packages ── */}
      {detail.creditPackages && detail.creditPackages.length > 0 && (
        <Card className="ocdp-card">
          <h2 className="ocdp-section-title">
            <CreditCard size={18} className="ocdp-section-title-icon" />
            Paquetes de créditos activos
          </h2>
          <div className="ocdp-item-list">
            {detail.creditPackages.map((p) => (
              <div key={p.packageId} className="ocdp-credit-row">
                <div>
                  <div className="ocdp-credit-name">{p.packageName}</div>
                  <div className="ocdp-credit-expiry">
                    Vence: {formatDate(p.expirationDate)}
                  </div>
                </div>
                <div className="ocdp-credit-count">
                  <div className="ocdp-credit-count-value">
                    {p.remainingCredits}/{p.totalCredits}
                  </div>
                  <div className="ocdp-credit-count-label">créditos restantes</div>
                </div>
              </div>
            ))}
          </div>
        </Card>
      )}

      {/* ── Appointment history ── */}
      <Card className="ocdp-card--no-mb">
        <h2 className="ocdp-section-title">
          <User size={18} className="ocdp-section-title-icon" />
          Historial de turnos
          <span className="ocdp-section-count">
            (últimos {detail.appointments?.length || 0})
          </span>
        </h2>

        {!detail.appointments || detail.appointments.length === 0 ? (
          <p className="ocdp-table-empty">
            No hay historial de turnos disponible.
          </p>
        ) : (
          <div className="ocdp-table-wrapper">
            <table className="ocdp-table">
              <thead>
                <tr className="ocdp-thead-row">
                  {['Fecha', 'Horario', 'Servicio', 'Profesional', 'Sucursal', 'Estado'].map((h) => (
                    <th key={h} className="ocdp-th">
                      {h}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {detail.appointments.map((appt, idx) => {
                  const statusStyle = STATUS_COLORS[appt.status] || STATUS_COLORS.AVAILABLE;
                  return (
                    <tr
                      key={appt.appointmentId}
                      className={`ocdp-tr ${idx % 2 !== 0 ? 'ocdp-tr--alt' : ''}`}
                    >
                      <td className="ocdp-td--nowrap">
                        {formatDate(appt.date)}
                      </td>
                      <td className="ocdp-td--nowrap">
                        {appt.startTime && appt.endTime
                          ? `${appt.startTime.substring(0, 5)} – ${appt.endTime.substring(0, 5)}`
                          : '—'}
                      </td>
                      <td className="ocdp-td">{appt.serviceName}</td>
                      <td className="ocdp-td">{appt.professionalName}</td>
                      <td className="ocdp-td">{appt.branchName}</td>
                      <td className="ocdp-td--nowrap">
                        <span
                          className="ocdp-status-badge"
                          style={{
                            background: statusStyle.bg,
                            color: statusStyle.color,
                          }}
                        >
                          {STATUS_LABELS[appt.status] || appt.status}
                        </span>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </Card>
    </div>
  );
};

export default OwnerClientDetailPage;
