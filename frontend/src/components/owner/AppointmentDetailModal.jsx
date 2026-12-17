import React, { useState, useEffect } from 'react';
import { format } from 'date-fns';
import {
  User,
  Calendar,
  ClipboardList,
  Clock,
  Timer,
  Users,
  BarChart2,
  Building2,
  MapPin,
  Home,
  DoorOpen,
  UserCircle,
  CreditCard,
  CheckCircle,
  Wrench,
  Package,
  FileText,
  Info,
  Undo2,
  RefreshCw,
  XCircle,
  Download,
  Star,
} from 'lucide-react';
import { useNavigate } from 'react-router-dom';
import { generateWhatsAppDirectUrl, generateAppointmentReminderMessage } from '../../utils/shareUtils';
import { useAuth } from '../../state/AuthContext';
import {
  markNoShowProfessional,
  markAttendedProfessional,
  markNoShowOwner,
  markAttendedOwner,
  markPaymentOwner,
  markPaymentProfessional,
  downloadClientAppointmentIcal,
} from '../../services/api/appointmentAPI';
import { checkRating } from '../../services/api/ratingAPI';
import { showToast } from '../../utils/showToast';
import WalkInBookingModal from './WalkInBookingModal';
import VirtualSessionBadge from '../ui/VirtualSessionBadge';
import RatingModal from '../rating/RatingModal';
import './AppointmentDetailModal.css';

/**
 * Modal para mostrar detalles completos de un turno/appointment.
 * Incluye información del appointment, profesionales, capacidad, etc.
 *  V20: Muestra lista de clientes y capacidad ocupada
 */
/**
 * viewerRole: 'owner' | 'professional' | 'client'
 *  - 'owner' / 'professional' → muestra lista y datos identificatorios de clientes
 *  - 'client' → solo muestra contador de cupos (sin nombres ni emails de otros clientes)
 */
const PRIVILEGED_ROLES = ['OWNER', 'SUPERVISOR', 'PROFESSIONAL'];

/**
 * Desplegable de clientes con nombre y email.
 * Se reutiliza en el bloque isAvailable y en el bloque !isAvailable.
 */
const ClientsDropdown = ({ clientNames = [], clientEmails = [], open, onToggle }) => {
  if (!clientNames || clientNames.length === 0) return null;
  return (
    <div className="appointment-modal-clients-section">
      <button className="appointment-modal-clients-toggle" onClick={onToggle}>
        <span>
          {open ? '▼' : '▶'} Ver clientes ({clientNames.length})
        </span>
      </button>
      {open && (
        <div className="appointment-modal-clients-list">
          {clientNames.map((name, idx) => (
            <div key={idx} className="appointment-modal-client-item">
              <div className="appointment-modal-client-icon"><User className="vinda-icon" size={18} /></div>
              <div className="appointment-modal-client-info">
                <span className="appointment-modal-client-name">{name}</span>
                {clientEmails[idx] && (
                  <span className="appointment-modal-client-email">{clientEmails[idx]}</span>
                )}
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};

const AppointmentDetailModal = ({ appointment, onClose, onEdit, onCancel, onReschedule, onStatusChange }) => {
  const navigate = useNavigate();
  const [showClientsList, setShowClientsList] = useState(false);
  const [showNoShowForm, setShowNoShowForm] = useState(false);
  const [noShowJustified, setNoShowJustified] = useState(false);
  const [showWalkInModal, setShowWalkInModal] = useState(false);
  const [noShowNote, setNoShowNote] = useState('');
  const [actionLoading, setActionLoading] = useState(false);
  const [showPaymentForm, setShowPaymentForm] = useState(false);
  const [paymentMethodSelect, setPaymentMethodSelect] = useState('CASH');
  const [paymentAmount, setPaymentAmount] = useState('');
  // QW-1: Rating state
  const [showRatingModal, setShowRatingModal] = useState(false);
  const [alreadyRated, setAlreadyRated] = useState(false);
  const [ratingCheckDone, setRatingCheckDone] = useState(false);

  // ── Permiso para ver lista de clientes ──────────────────────────────────────
  // Condición: el viewer tiene rol OWNER / SUPERVISOR / PROFESSIONAL
  // en la MISMA empresa a la que pertenece este turno.
  // Si el appointment no trae companyId (datos de fallback), se usa el rol activo.
  const { userRoles, currentRole } = useAuth();
  const appointmentCompanyId = appointment?.companyId;
  const canViewClients = (() => {
    const companies = userRoles?.companies || [];
    if (companies.length === 0) return false;

    if (appointmentCompanyId != null) {
      // Verificar coincidencia exacta de empresa + rol privilegiado
      return companies.some(
        (c) =>
          PRIVILEGED_ROLES.includes(c.role) &&
          c.companyId?.toString() === appointmentCompanyId?.toString()
      );
    }

    // Sin companyId en el appointment: usar el rol activo como aproximación
    return PRIVILEGED_ROLES.includes(currentRole);
  })();
  // ────────────────────────────────────────────────────────────────────────────

  // Close on ESC key
  useEffect(() => {
    const handleEscape = (e) => {
      if (e.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', handleEscape);
    return () => document.removeEventListener('keydown', handleEscape);
  }, [onClose]);

  // QW-1: Check if client has already rated this completed appointment
  useEffect(() => {
    if (!appointment?.id || appointment.status !== 'COMPLETED' || canViewClients) {
      setRatingCheckDone(true);
      return;
    }
    checkRating(appointment.id)
      .then((result) => {
        setAlreadyRated(result?.exists === true || result === true);
      })
      .catch(() => {
        setAlreadyRated(false);
      })
      .finally(() => setRatingCheckDone(true));
  }, [appointment?.id, appointment?.status, canViewClients]);

  const isPastAppointment = (() => {
    if (!appointment) return false;
    const dateStr = appointment.date || appointment.startAt;
    const timeStr = appointment.endTime || appointment.end;
    if (!dateStr) return false;
    const endDateTime = timeStr 
      ? new Date(`${dateStr}T${timeStr}`) 
      : new Date(dateStr);
    return endDateTime < new Date();
  })();

  const canMarkAttendance = canViewClients && isPastAppointment && 
    ['CONFIRMED', 'NO_SHOW', 'COMPLETED'].includes(appointment?.status);

  const isOwner = (() => {
    const companies = userRoles?.companies || [];
    return companies.some(c => ['OWNER', 'SUPERVISOR'].includes(c.role));
  })();

  const handleMarkAttended = async () => {
    if (!appointment?.id) return;
    try {
      setActionLoading(true);
      if (isOwner) {
        await markAttendedOwner(appointment.id);
      } else {
        await markAttendedProfessional(appointment.id);
      }
      showToast('Turno marcado como asistido', 'success');
      onStatusChange?.({ ...appointment, status: 'COMPLETED', noShowJustified: null, noShowNote: null });
      onClose();
    } catch (err) {
      showToast(err?.response?.data?.message || 'Error al marcar asistencia', 'error');
    } finally {
      setActionLoading(false);
    }
  };

  const handleMarkNoShow = async () => {
    if (!appointment?.id) return;
    try {
      setActionLoading(true);
      if (isOwner) {
        await markNoShowOwner(appointment.id, { justified: noShowJustified, note: noShowNote || null });
      } else {
        await markNoShowProfessional(appointment.id, { justified: noShowJustified, note: noShowNote || null });
      }
      showToast(noShowJustified ? 'Turno marcado como inasistencia justificada' : 'Turno marcado como no asistió', 'success');
      onStatusChange?.({ ...appointment, status: 'NO_SHOW', noShowJustified, noShowNote });
      onClose();
    } catch (err) {
      showToast(err?.response?.data?.message || 'Error al marcar inasistencia', 'error');
    } finally {
      setActionLoading(false);
      setShowNoShowForm(false);
    }
  };

  const MANUAL_PAYMENT_LABELS = {
    CASH: 'Efectivo',
    CARD: 'Tarjeta',
    TRANSFER: 'Transferencia',
    MERCADO_PAGO: 'Mercado Pago',
    INSURANCE: 'Seguro',
    OBRA_SOCIAL: 'Obra Social',
    OTHER: 'Otro',
  };

  const handleUpdatePayment = async (paid, paymentMethod, amount) => {
    if (!appointment?.id) return;
    try {
      setActionLoading(true);
      const body = { paid, paymentMethod: paid ? paymentMethod : undefined, amount: paid && amount != null && amount !== '' ? Number(amount) : undefined };
      const response = isOwner
        ? await markPaymentOwner(appointment.id, body)
        : await markPaymentProfessional(appointment.id, body);
      const updated = response?.data ?? { ...appointment, isPaid: paid, manualPaymentMethod: paid ? paymentMethod : null, paidAmount: body.amount ?? null, paidAt: paid ? new Date().toISOString() : null };
      onStatusChange?.(updated);
      showToast(paid ? 'Pago registrado' : 'Pago desmarcado', 'success');
      setShowPaymentForm(false);
      setPaymentAmount('');
    } catch (err) {
      showToast(err?.response?.data?.message || 'Error al actualizar pago', 'error');
    } finally {
      setActionLoading(false);
    }
  };

  const handleSavePaymentForm = () => {
    if (!paymentMethodSelect) {
      showToast('Elegí un método de pago', 'error');
      return;
    }
    handleUpdatePayment(true, paymentMethodSelect, paymentAmount || null);
  };

  if (!appointment) return null;

  //  FIX ERROR #16: Considerar capacidad grupal
  const isAvailable = appointment.status === 'AVAILABLE' || 
                     (appointment.status === 'CONFIRMED' && 
                      appointment.currentParticipants < appointment.maxCapacity);
  const isBooked = ['CONFIRMED', 'PENDING', 'IN_PROGRESS'].includes(appointment.status);
  /** Solo vista “cliente” (no privilegiada en esta empresa): el .ics usa API cliente y exige ser participante. */
  const canExportIcs =
    appointment.id != null &&
    (appointment.currentParticipants || 0) > 0 &&
    !canViewClients;

  const handleDownloadIcal = async () => {
    if (!appointment?.id) return;
    try {
      setActionLoading(true);
      await downloadClientAppointmentIcal(appointment.id);
      showToast('Archivo .ics descargado', 'success');
    } catch (err) {
      showToast(err?.message || 'No se pudo descargar el calendario', 'error');
    } finally {
      setActionLoading(false);
    }
  };
  
  // Calcular duración
  const timeToMinutes = (time) => {
    if (!time) return 0;
    const [hours, minutes] = time.split(':').map(Number);
    return hours * 60 + minutes;
  };
  
  const startTime = appointment.start || appointment.startTime;
  const endTime = appointment.end || appointment.endTime;
  
  const startMinutes = timeToMinutes(startTime);
  const endMinutes = timeToMinutes(endTime);
  const duration = endMinutes - startMinutes;

  // Determinar nombres de profesionales
  let professionalsList = [];
  if (appointment.assignedProfessionalNames && appointment.assignedProfessionalNames.length > 0) {
    professionalsList = appointment.assignedProfessionalNames;
  } else if (appointment.professionalName) {
    professionalsList = [appointment.professionalName];
  } else if (appointment.professionals && appointment.professionals.length > 0) {
    professionalsList = appointment.professionals;
  }

  // Status display
  const statusLabels = {
    'AVAILABLE': 'Disponible',
    'PENDING': 'Pendiente',
    'CONFIRMED': 'Confirmado',
    'IN_PROGRESS': 'En Progreso',
    'COMPLETED': 'Completado',
    'CANCELLED': 'Cancelado',
    'NO_SHOW': 'No Asistió'
  };

  // WAVE-C2 fix CAT05-V020 (audit 2026-04-25): status colors usan tokens semánticos
  // (--color-primary, --color-warning, --color-success, --color-error, --color-text-tertiary).
  // IN_PROGRESS conserva un púrpura específico ya que no hay token semántico para "en curso".
  const statusColors = {
    'AVAILABLE': 'var(--color-primary)',
    'PENDING': 'var(--color-warning)',
    'CONFIRMED': 'var(--color-success)',
    'IN_PROGRESS': '#8b5cf6',
    'COMPLETED': 'var(--color-text-tertiary)',
    'CANCELLED': 'var(--color-error)',
    'NO_SHOW': 'var(--color-error)'
  };

  const getNoShowStatusLabel = () => {
    if (appointment.status !== 'NO_SHOW') return null;
    if (appointment.noShowJustified) return 'No asistió (justificado)';
    return 'No asistió';
  };

  const statusLabel = getNoShowStatusLabel() || statusLabels[appointment.status] || appointment.status;
  const statusColor = appointment.status === 'NO_SHOW'
    ? (appointment.noShowJustified ? 'var(--color-warning)' : 'var(--color-error)')
    : (statusColors[appointment.status] || 'var(--color-text-tertiary)');

  return (
    <div className="appointment-modal-overlay" onClick={onClose}>
      <div className="appointment-modal" onClick={(e) => e.stopPropagation()}>
        {/* Header */}
        <div className="appointment-modal-header">
          <div className="appointment-modal-header-content">
            <h2 className="appointment-modal-title">
              {isAvailable ? <><Calendar className="vinda-icon" size={20} /> Turno Disponible</> : <><ClipboardList className="vinda-icon" size={20} /> Detalles del Turno</>}
            </h2>
            <div 
              className="appointment-modal-status-badge" 
              style={{ backgroundColor: statusColor }}
            >
              {statusLabel}
            </div>
            {appointment.isWalkInBooking && (
              <div
                className="appointment-modal-status-badge appointment-modal-status-badge--walkin"
              >
                Presencial
              </div>
            )}
          </div>
          <button className="appointment-modal-close" onClick={onClose}>×</button>
        </div>

        {/* Body */}
        <div className="appointment-modal-body">
          {/* Date & Time */}
          <div className="appointment-modal-section">
            <div className="appointment-modal-section-title"><Calendar className="vinda-icon" size={18} /> Fecha y Hora</div>
            <div className="appointment-modal-row">
              <div className="appointment-modal-icon"><Calendar className="vinda-icon" size={18} /></div>
              <div className="appointment-modal-content">
                <span className="appointment-modal-label">Fecha</span>
                <span className="appointment-modal-value">
                  {format(new Date(appointment.date || appointment.startAt), 'dd/MM/yyyy')}
                </span>
              </div>
            </div>
            <div className="appointment-modal-row">
              <div className="appointment-modal-icon"><Clock className="vinda-icon" size={18} /></div>
              <div className="appointment-modal-content">
                <span className="appointment-modal-label">Horario</span>
                <span className="appointment-modal-value">
                  {appointment.start || appointment.startTime} - {appointment.end || appointment.endTime}
                </span>
              </div>
            </div>
            <div className="appointment-modal-row">
              <div className="appointment-modal-icon"><Timer className="vinda-icon" size={18} /></div>
              <div className="appointment-modal-content">
                <span className="appointment-modal-label">Duración</span>
                <span className="appointment-modal-value">{duration} minutos</span>
              </div>
            </div>
            {/* .ics export hidden until fully polished — hackathon polish 2026-04-13 */}
          </div>

          <div className="appointment-modal-divider" />

          {/* Capacidad y Clientes — mismo contenido para TODOS los roles */}
          {!isAvailable && (
            <>
              <div className="appointment-modal-section">
                <div className="appointment-modal-section-title">
                  <Users className="vinda-icon" size={18} /> Capacidad y Clientes
                </div>

                {/* Contador de cupos */}
                <div className="appointment-modal-row">
                  <div className="appointment-modal-icon"><BarChart2 className="vinda-icon" size={18} /></div>
                  <div className="appointment-modal-content">
                    <span className="appointment-modal-label">Ocupación</span>
                    <span className="appointment-modal-value">
                      {appointment.currentParticipants || 0} / {appointment.maxCapacity || 1} cupos
                    </span>
                  </div>
                </div>

                {/* Barra de capacidad */}
                <div className="appointment-modal-capacity-bar">
                  <div
                    className="appointment-modal-capacity-fill"
                    style={{
                      width: `${((appointment.currentParticipants || 0) / (appointment.maxCapacity || 1)) * 100}%`,
                      backgroundColor:
                        appointment.currentParticipants === appointment.maxCapacity
                          ? '#dc2626'
                          : appointment.currentParticipants > (appointment.maxCapacity * 0.7)
                            ? '#f59e0b'
                            : '#16a34a',
                    }}
                  />
                </div>

                {/* Desplegable de clientes — solo para OWNER/SUPERVISOR/PROFESSIONAL de la misma empresa */}
                {canViewClients && (
                  <ClientsDropdown
                    clientNames={appointment.clientNames}
                    clientEmails={appointment.clientEmails}
                    open={showClientsList}
                    onToggle={() => setShowClientsList(!showClientsList)}
                  />
                )}

                {/* Botón Recordar por WhatsApp — solo para roles privilegiados con turno CONFIRMED */}
                {canViewClients && appointment.clientPhone && appointment.status === 'CONFIRMED' && (() => {
                  const dateDisplay = (() => {
                    const d = appointment.date || '';
                    if (/^\d{4}-\d{2}-\d{2}$/.test(d)) {
                      const [y, m, day] = d.split('-');
                      return `${day}/${m}/${y}`;
                    }
                    return d;
                  })();
                  const message = generateAppointmentReminderMessage({
                    clientName: appointment.clientNames?.[0] || appointment.clientName,
                    businessName: appointment.companyName,
                    appointmentDate: dateDisplay,
                    startTime: appointment.startTime || appointment.start,
                    serviceName: appointment.serviceName,
                  });
                  const url = generateWhatsAppDirectUrl(appointment.clientPhone, message);
                  if (!url) return null;
                  return (
                    <div className="appointment-modal-wa-row">
                      <a href={url} target="_blank" rel="noopener noreferrer" className="appointment-modal-wa-btn">
                        <svg width={15} height={15} viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                          <path d="M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51-.173-.008-.371-.01-.57-.01-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625.712.227 1.36.195 1.871.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 01-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 01-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 012.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815 11.815 0 0012.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 005.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 00-3.48-8.413z" />
                        </svg>
                        Recordar por WhatsApp
                      </a>
                    </div>
                  );
                })()}
              </div>
              <div className="appointment-modal-divider" />
            </>
          )}

          {/* Company/Branch/Room info */}
          <div className="appointment-modal-section">
            <div className="appointment-modal-section-title"><Building2 className="vinda-icon" size={18} /> Información de la Sede</div>
            {appointment.companyName && (
              <div className="appointment-modal-row">
                <div className="appointment-modal-icon"><Building2 className="vinda-icon" size={18} /></div>
                <div className="appointment-modal-content">
                  <span className="appointment-modal-label">Empresa</span>
                  <span className="appointment-modal-value">{appointment.companyName}</span>
                </div>
              </div>
            )}
            {appointment.branchName && (
              <div className="appointment-modal-row">
                <div className="appointment-modal-icon"><MapPin className="vinda-icon" size={18} /></div>
                <div className="appointment-modal-content">
                  <span className="appointment-modal-label">Sucursal</span>
                  <span className="appointment-modal-value">{appointment.branchName}</span>
                </div>
              </div>
            )}
            {appointment.branchAddress && (
              <div className="appointment-modal-row">
                <div className="appointment-modal-icon"><Home className="vinda-icon" size={18} /></div>
                <div className="appointment-modal-content">
                  <span className="appointment-modal-label">Dirección</span>
                  <span className="appointment-modal-value appointment-modal-value-small">
                    {appointment.branchAddress}
                  </span>
                </div>
              </div>
            )}
            {appointment.roomNumber && (
              <div className="appointment-modal-row">
                <div className="appointment-modal-icon"><DoorOpen className="vinda-icon" size={18} /></div>
                <div className="appointment-modal-content">
                  <span className="appointment-modal-label">Sala</span>
                  <span className="appointment-modal-value">Sala {appointment.roomNumber}</span>
                </div>
              </div>
            )}
          </div>

          <div className="appointment-modal-divider" />

          {/* Professionals */}
          <div className="appointment-modal-section">
            <div className="appointment-modal-section-title"><UserCircle className="vinda-icon" size={18} /> Profesionales</div>
            {professionalsList && professionalsList.length > 0 ? (
              professionalsList.map((prof, idx) => (
                <div key={idx} className="appointment-modal-row">
                  <div className="appointment-modal-icon"><UserCircle className="vinda-icon" size={18} /></div>
                  <div className="appointment-modal-content">
                    <span className="appointment-modal-value">{prof}</span>
                  </div>
                </div>
              ))
            ) : (
              <div className="appointment-modal-row">
                <div className="appointment-modal-icon"><UserCircle className="vinda-icon" size={18} /></div>
                <div className="appointment-modal-content">
                  <span className="appointment-modal-value">Reserva de espacio</span>
                </div>
              </div>
            )}
          </div>

          {/* PAGO-01: Registro de pago manual — solo owner/profesional, turnos reservados */}
          {canViewClients && !isAvailable && (
            <>
              <div className="appointment-modal-divider" />
              <div className="appointment-modal-section">
                <div className="appointment-modal-section-title"><CreditCard className="vinda-icon" size={18} /> Pago</div>
                {appointment.isPaid ? (
                  <div className="appointment-modal-row">
                    <div className="appointment-modal-icon"><CheckCircle className="vinda-icon" size={18} /></div>
                    <div className="appointment-modal-content">
                      <span className="appointment-modal-label">Estado</span>
                      <span className="appointment-modal-value">
                        Pagado
                        {appointment.manualPaymentMethod && ` — ${MANUAL_PAYMENT_LABELS[appointment.manualPaymentMethod] || appointment.manualPaymentMethod}`}
                        {appointment.paidAmount != null && Number(appointment.paidAmount) > 0 && ` — $${Number(appointment.paidAmount).toLocaleString('es-AR', { minimumFractionDigits: 2 })}`}
                      </span>
                    </div>
                  </div>
                ) : (
                  <div className="appointment-modal-row">
                    <div className="appointment-modal-icon"><Clock className="vinda-icon" size={18} /></div>
                    <div className="appointment-modal-content">
                      <span className="appointment-modal-label">Estado</span>
                      <span className="appointment-modal-value">Sin registrar</span>
                    </div>
                  </div>
                )}
                {!showPaymentForm && (
                  <div className="appointment-modal-payment-actions">
                    {appointment.isPaid ? (
                      <>
                        <button
                          type="button"
                          className="appointment-modal-btn appointment-modal-btn-secondary"
                          onClick={() => { setShowPaymentForm(true); setPaymentMethodSelect(appointment.manualPaymentMethod || 'CASH'); setPaymentAmount(appointment.paidAmount != null ? String(appointment.paidAmount) : ''); }}
                          disabled={actionLoading}
                        >
                          Editar pago
                        </button>
                        <button
                          type="button"
                          className="appointment-modal-btn appointment-modal-btn-secondary"
                          onClick={() => window.confirm('¿Desmarcar el pago de este turno?') && handleUpdatePayment(false)}
                          disabled={actionLoading}
                        >
                          Desmarcar pago
                        </button>
                      </>
                    ) : (
                      <button
                        type="button"
                        className="appointment-modal-btn appointment-modal-btn-success"
                        onClick={() => setShowPaymentForm(true)}
                        disabled={actionLoading}
                      >
                        Registrar pago
                      </button>
                    )}
                  </div>
                )}
                {showPaymentForm && (
                  <div className="appointment-modal-noshow-form appointment-modal-payment-form">
                    <label className="appointment-modal-label appointment-modal-payment-label">Método de pago</label>
                    <select
                      value={paymentMethodSelect}
                      onChange={(e) => setPaymentMethodSelect(e.target.value)}
                      className="appointment-modal-textarea appointment-modal-payment-field"
                    >
                      {Object.entries(MANUAL_PAYMENT_LABELS).map(([value, label]) => (
                        <option key={value} value={value}>{label}</option>
                      ))}
                    </select>
                    <label className="appointment-modal-label appointment-modal-payment-label">Monto (opcional)</label>
                    <input
                      type="number"
                      min="0"
                      step="0.01"
                      placeholder="Ej: 5000"
                      value={paymentAmount}
                      onChange={(e) => setPaymentAmount(e.target.value)}
                      className="appointment-modal-textarea appointment-modal-payment-amount"
                    />
                    <div className="appointment-modal-noshow-actions">
                      <button
                        type="button"
                        className="appointment-modal-btn appointment-modal-btn-secondary"
                        onClick={() => { setShowPaymentForm(false); setPaymentAmount(''); }}
                        disabled={actionLoading}
                      >
                        Cancelar
                      </button>
                      <button
                        type="button"
                        className="appointment-modal-btn appointment-modal-btn-success"
                        onClick={handleSavePaymentForm}
                        disabled={actionLoading}
                      >
                        {actionLoading ? 'Guardando...' : 'Guardar'}
                      </button>
                    </div>
                  </div>
                )}
              </div>
            </>
          )}

          <div className="appointment-modal-divider" />

          {/*  V20: Capacidad para turnos AVAILABLE (con reservas parciales en clases grupales) */}
          {isAvailable && (appointment.maxCapacity > 1) && (
            <>
              <div className="appointment-modal-section">
                <div className="appointment-modal-section-title"><Users className="vinda-icon" size={18} /> Capacidad Máxima</div>
                <div className="appointment-modal-row">
                  <div className="appointment-modal-icon"><Users className="vinda-icon" size={18} /></div>
                  <div className="appointment-modal-content">
                    <span className="appointment-modal-label">Cupos Disponibles</span>
                    <span className="appointment-modal-value">
                      {appointment.maxCapacity || 1} personas
                    </span>
                  </div>
                </div>
                {appointment.currentParticipants > 0 && (
                  <>
                    <div className="appointment-modal-capacity-bar">
                      <div 
                        className="appointment-modal-capacity-fill"
                        style={{ 
                          width: `${((appointment.currentParticipants || 0) / (appointment.maxCapacity || 1)) * 100}%`,
                          backgroundColor: '#16a34a'
                        }}
                      />
                    </div>
                    <p className="appointment-modal-capacity-note">
                      <Info className="vinda-icon" size={14} />
                      {appointment.maxCapacity - (appointment.currentParticipants || 0)} cupos aún disponibles
                    </p>

                    {/* Desplegable de clientes ya anotados — solo roles privilegiados */}
                    {canViewClients && (
                      <ClientsDropdown
                        clientNames={appointment.clientNames}
                        clientEmails={appointment.clientEmails}
                        open={showClientsList}
                        onToggle={() => setShowClientsList(!showClientsList)}
                      />
                    )}
                  </>
                )}
              </div>
              <div className="appointment-modal-divider" />
            </>
          )}

          {/* Service/Notes */}
          {(appointment.service || appointment.notes) && (
            <div className="appointment-modal-section">
              <div className="appointment-modal-section-title"><Wrench className="vinda-icon" size={18} /> Servicio / Notas</div>
              <div className="appointment-modal-row">
                <div className="appointment-modal-content">
                  <span className="appointment-modal-value">
                    {appointment.service || appointment.notes}
                  </span>
                </div>
              </div>
            </div>
          )}

          {/* N-42: Virtual session link — mostrar cuando el turno es virtual.
              streamingUrl es auto-copiado desde branch.meetingUrl en AppointmentServiceImpl.
              Se muestra aunque streamingUrl sea vacío (empty state explica que el dueño
              aún no lo cargó) — condición: branch.isVirtual O modality=VIRTUAL.
              VirtualSessionBadge: maneja internamente ambos estados (url presente / ausente). */}
          {(appointment.streamingUrl || appointment.modality === 'VIRTUAL' || appointment.isVirtual) && (
            <div className="appointment-modal-section">
              <VirtualSessionBadge url={appointment.streamingUrl || null} />
            </div>
          )}

          {/* Batch info (if available) */}
          {appointment.batchName && (
            <>
              <div className="appointment-modal-divider" />
              <div className="appointment-modal-section">
                <div className="appointment-modal-section-title"><Package className="vinda-icon" size={18} /> Información del Conjunto</div>
                {appointment.batchName && (
                  <div className="appointment-modal-row">
                    <div className="appointment-modal-icon"><ClipboardList className="vinda-icon" size={18} /></div>
                    <div className="appointment-modal-content">
                      <span className="appointment-modal-label">Nombre</span>
                      <span className="appointment-modal-value">{appointment.batchName}</span>
                    </div>
                  </div>
                )}
              </div>
            </>
          )}
        </div>

        {/* No-Show form (inline) */}
        {showNoShowForm && (
          <div className="appointment-modal-noshow-form">
            <div className="appointment-modal-divider" />
            <div className="appointment-modal-section">
              <div className="appointment-modal-section-title">Registrar inasistencia</div>
              <label className="appointment-modal-checkbox-label">
                <input 
                  type="checkbox" 
                  checked={noShowJustified} 
                  onChange={(e) => setNoShowJustified(e.target.checked)} 
                />
                <span>Justificado (no suma penalización)</span>
              </label>
              <textarea
                className="appointment-modal-textarea"
                placeholder="Nota (opcional) — ej: emergencia familiar"
                value={noShowNote}
                onChange={(e) => setNoShowNote(e.target.value)}
                rows={2}
              />
              <div className="appointment-modal-noshow-actions">
                <button
                  className="appointment-modal-btn appointment-modal-btn-secondary"
                  onClick={() => setShowNoShowForm(false)}
                  disabled={actionLoading}
                >
                  Cancelar
                </button>
                <button
                  className="appointment-modal-btn appointment-modal-btn-danger"
                  onClick={handleMarkNoShow}
                  disabled={actionLoading}
                >
                  {actionLoading ? 'Guardando...' : 'Confirmar inasistencia'}
                </button>
              </div>
            </div>
          </div>
        )}

        {/* No-Show note display */}
        {appointment.status === 'NO_SHOW' && appointment.noShowNote && (
          <>
            <div className="appointment-modal-divider" />
            <div className="appointment-modal-section appointment-modal-noshow-note-section">
              <div className="appointment-modal-section-title"><FileText className="vinda-icon" size={18} /> Nota de inasistencia</div>
              <p className="appointment-modal-noshow-note-text">{appointment.noShowNote}</p>
            </div>
          </>
        )}

        {/* Footer */}
        <div className="appointment-modal-footer">
          <button 
            className="appointment-modal-btn appointment-modal-btn-secondary" 
            onClick={onClose}
          >
            Cerrar
          </button>
          
          {canMarkAttendance && !showNoShowForm && (
            <>
              {appointment.status !== 'COMPLETED' && (
                <button
                  className="appointment-modal-btn appointment-modal-btn-success"
                  onClick={handleMarkAttended}
                  disabled={actionLoading}
                >
                  <CheckCircle className="vinda-icon" size={16} /> Asistió
                </button>
              )}
              {appointment.status !== 'NO_SHOW' && (
                <button
                  className="appointment-modal-btn appointment-modal-btn-danger"
                  onClick={() => setShowNoShowForm(true)}
                  disabled={actionLoading}
                >
                  <XCircle className="vinda-icon" size={16} /> No asistió
                </button>
              )}
              {appointment.status === 'NO_SHOW' && (
                <button
                  className="appointment-modal-btn appointment-modal-btn-success"
                  onClick={handleMarkAttended}
                  disabled={actionLoading}
                >
                  <Undo2 className="vinda-icon" size={16} /> Corregir: sí asistió
                </button>
              )}
              {appointment.status === 'COMPLETED' && (
                <button
                  className="appointment-modal-btn appointment-modal-btn-danger"
                  onClick={() => setShowNoShowForm(true)}
                  disabled={actionLoading}
                >
                  <Undo2 className="vinda-icon" size={16} /> Corregir: no asistió
                </button>
              )}
            </>
          )}

          {isOwner && isAvailable && (
            <button
              type="button"
              className="appointment-modal-btn appointment-modal-btn-success"
              onClick={() => setShowWalkInModal(true)}
            >
              <User className="vinda-icon" size={16} /> Agendar presencial
            </button>
          )}

          {onReschedule && !isAvailable && !isPastAppointment && (
            <button
              type="button"
              className="appointment-modal-btn appointment-modal-btn-secondary"
              onClick={() => onReschedule(appointment)}
            >
              <RefreshCw className="vinda-icon" size={16} /> Reprogramar
            </button>
          )}
          {/* Cancel button hidden until functionality is ready — hackathon polish 2026-04-13 */}

          {/* QW-2: Rebook button — only for clients on COMPLETED or CANCELLED appointments */}
          {!canViewClients && ['COMPLETED', 'CANCELLED'].includes(appointment.status) &&
            appointment.companyId && appointment.branchId && appointment.roomId && (
              <button
                type="button"
                className="appointment-modal-btn appointment-modal-btn-secondary"
                onClick={() => {
                  onClose();
                  navigate(
                    `/booking/${appointment.companyId}/${appointment.branchId}/${appointment.roomId}`,
                    {
                      state: {
                        rebookFrom: {
                          serviceId: appointment.serviceId,
                          serviceName: appointment.service || appointment.serviceName,
                          professionalId: appointment.professionalId,
                          professionalName: professionalsList[0] || null,
                        },
                      },
                    }
                  );
                }}
              >
                <RefreshCw className="vinda-icon" size={16} /> Volver a reservar
              </button>
            )
          }

          {/* QW-1: Rate button — only for clients on COMPLETED appointments */}
          {!canViewClients && appointment.status === 'COMPLETED' && ratingCheckDone && (
            alreadyRated ? (
              <span className="appointment-modal-rating-done">
                <Star size={14} fill="#f59e0b" color="#f59e0b" /> Ya calificaste este turno
              </span>
            ) : (
              <button
                type="button"
                className="appointment-modal-btn appointment-modal-btn-success"
                onClick={() => setShowRatingModal(true)}
              >
                <Star className="vinda-icon" size={16} /> Calificar turno
              </button>
            )
          )}
        </div>
      </div>

      {showWalkInModal && (
        <WalkInBookingModal
          isOpen={showWalkInModal}
          onClose={() => setShowWalkInModal(false)}
          onSuccess={(updatedAppointment) => {
            onStatusChange?.(updatedAppointment);
            setShowWalkInModal(false);
            onClose();
          }}
          preselectedProfessionalId={appointment.professionalId}
        />
      )}

      {/* QW-1: Rating modal for completed appointments */}
      {showRatingModal && (
        <RatingModal
          appointment={{
            id: appointment.id,
            professionalName: professionalsList[0] || null,
            serviceName: appointment.service || appointment.serviceName || null,
            appointmentDate: appointment.date || appointment.startAt,
          }}
          onClose={() => setShowRatingModal(false)}
          onSuccess={() => {
            setAlreadyRated(true);
            setShowRatingModal(false);
          }}
        />
      )}
    </div>
  );
};

export default AppointmentDetailModal;

