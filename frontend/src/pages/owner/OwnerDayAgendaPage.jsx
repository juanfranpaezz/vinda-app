import React, { useState, useCallback, useEffect } from 'react';
import { useSearchParams } from 'react-router-dom';
import { useAuth } from '../../state/AuthContext';
import { ownerAPI } from '../../services/api/ownerAPI';
// EJE 16 (V1.0 Laura — 2026-05-22): manualConfirmAPI para detectar si la empresa tiene
// el modo activo (decide si renderizar la sección Andy).
import { manualConfirmAPI } from '../../services/api/companySettingsAPI';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import ErrorMessage from '../../components/ui/ErrorMessage';
// EJE 16: Modal + ConfirmDialog del design system para modal pago + confirmación cancel.
import Modal from '../../components/ui/Modal';
import Button from '../../components/ui/Button';
import { generateWhatsAppDirectUrl, generateAppointmentReminderMessage } from '../../utils/shareUtils';
import { showToast } from '../../utils/showToast';
import WalkInBookingModal from '../../components/owner/WalkInBookingModal';
import './OwnerDayAgendaPage.css';

// ==================== helpers ====================

function toISODate(d) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

function formatDateHeader(isoStr) {
  if (!isoStr) return '';
  const d = new Date(isoStr + 'T12:00:00');
  const days = ['Domingo', 'Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado'];
  const months = [
    'enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio',
    'julio', 'agosto', 'septiembre', 'octubre', 'noviembre', 'diciembre',
  ];
  const isToday = isoStr === toISODate(new Date());
  const label = isToday ? 'Hoy — ' : '';
  return `${label}${days[d.getDay()]} ${d.getDate()} de ${months[d.getMonth()]}`;
}

function formatTime(t) {
  if (!t) return '';
  const parts = t.split(':');
  return `${parts[0]}:${parts[1]}`;
}

function addDays(isoStr, n) {
  const d = new Date(isoStr + 'T12:00:00');
  d.setDate(d.getDate() + n);
  return toISODate(d);
}

// ==================== status badge ====================

const STATUS_LABELS = {
  CONFIRMED: { label: 'Confirmado', color: '#15803d', bg: '#f0fdf4' },
  PENDING: { label: 'Pendiente', color: '#92400e', bg: '#fffbeb' },
  PENDING_APPROVAL: { label: 'Aprobación pendiente', color: '#b45309', bg: '#fef3c7' },
  EMERGENCY_PENDING: { label: 'Emergencia pendiente', color: '#b45309', bg: '#fef3c7' },
  COMPLETED: { label: 'Completado', color: '#6b7280', bg: '#f9fafb' },
  NO_SHOW: { label: 'No se presentó', color: '#b91c1c', bg: '#fef2f2' },
  CANCELLED: { label: 'Cancelado', color: '#6b7280', bg: '#f5f5f5' },
};

const StatusBadge = ({ status }) => {
  const cfg = STATUS_LABELS[status] || { label: status, color: '#374151', bg: '#f3f4f6' };
  return (
    <span className="odap-status-badge" style={{ background: cfg.bg, color: cfg.color }}>
      {cfg.label}
    </span>
  );
};

const TipoBadge = ({ tipo }) => {
  if (tipo !== 'CLASE_FIJA') return null;
  return <span className="odap-tipo-clase">Clase fija</span>;
};

// ==================== WhatsApp reminder button ====================

const WhatsAppReminderButton = ({ apt, businessName, selectedDate }) => {

  if (!apt.clientPhone || apt.status !== 'CONFIRMED') return null;

  const handleClick = () => {
    // Format date for display: convert YYYY-MM-DD to DD/MM/YYYY
    let dateDisplay = selectedDate || '';
    if (/^\d{4}-\d{2}-\d{2}$/.test(dateDisplay)) {
      const [y, m, d] = dateDisplay.split('-');
      dateDisplay = `${d}/${m}/${y}`;
    }
    const message = generateAppointmentReminderMessage({
      clientName: apt.clientName,
      businessName,
      appointmentDate: dateDisplay,
      startTime: formatTime(apt.startTime),
      serviceName: apt.serviceName,
    });
    const url = generateWhatsAppDirectUrl(apt.clientPhone, message);
    if (url) window.open(url, '_blank', 'noopener,noreferrer');
  };

  return (
    <button
      type="button"
      title="Recordar por WhatsApp"
      aria-label="Recordar al cliente por WhatsApp"
      onClick={handleClick}
      className="odap-wa-btn"
    >
      <svg width={13} height={13} viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
        <path d="M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51-.173-.008-.371-.01-.57-.01-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625.712.227 1.36.195 1.871.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 01-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 01-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 012.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815 11.815 0 0012.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 005.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 00-3.48-8.413z" />
      </svg>
      Recordar
    </button>
  );
};

// ==================== attendance action buttons (PV-05) ====================

const AttendanceButtons = ({ apt, onMarkAttended, onMarkNoShow }) => {
  const [loading, setLoading] = useState(false);
  // Show buttons only for CONFIRMED appointments
  if (apt.status !== 'CONFIRMED') return null;

  const handle = async (action) => {
    setLoading(true);
    try {
      if (action === 'attended') {
        await onMarkAttended(apt.appointmentId);
      } else {
        await onMarkNoShow(apt.appointmentId);
      }
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="odap-attendance-row">
      <button type="button" disabled={loading} onClick={() => handle('attended')} className="odap-attended-btn" title="Marcar como asistió">
        Asistió
      </button>
      <button type="button" disabled={loading} onClick={() => handle('noshow')} className="odap-noshow-btn" title="Marcar como no se presentó">
        No vino
      </button>
    </div>
  );
};

// ==================== mark as paid button (PV-14) ====================

const MarkPaidButton = ({ apt, onMarkPaid }) => {
  const [loading, setLoading] = useState(false);

  // Show only for COMPLETED appointments that are not yet paid
  if (apt.status !== 'COMPLETED' || apt.isPaid) return null;

  const handle = async () => {
    setLoading(true);
    try {
      await onMarkPaid(apt.appointmentId);
    } finally {
      setLoading(false);
    }
  };

  return (
    <button type="button" disabled={loading} onClick={handle} className="odap-paid-btn" title="Marcar como cobrado">
      Cobrado
    </button>
  );
};

const PaidBadge = ({ apt }) => {
  if (!apt.isPaid) return null;
  return <span className="odap-paid-badge">Cobrado</span>;
};

// ==================== agenda appointment row ====================

const AgendaRow = ({ apt, businessName, selectedDate, onMarkAttended, onMarkNoShow, onMarkPaid }) => (
  <div className="odap-row">
    <div className="odap-time-col">
      <span className="odap-time">{formatTime(apt.startTime)} - {formatTime(apt.endTime)}</span>
    </div>
    <div className="odap-info-col">
      <div className="odap-client-name-row">
        <span className="odap-client-name">{apt.clientName || 'Sin cliente'}</span>
        <TipoBadge tipo={apt.tipo} />
        {apt.needsReassignment && (
          <span className="odap-reassign-badge">Sin profesional</span>
        )}
      </div>
      <span className="odap-service-name">{apt.serviceName || ''}</span>
      {(apt.roomName || apt.branchName) && (
        <span className="odap-location">
          {[apt.roomName, apt.branchName].filter(Boolean).join(' — ')}
        </span>
      )}
    </div>
    <div className="odap-status-col">
      <StatusBadge status={apt.status} />
      <PaidBadge apt={apt} />
      <WhatsAppReminderButton apt={apt} businessName={businessName} selectedDate={selectedDate} />
      <AttendanceButtons apt={apt} onMarkAttended={onMarkAttended} onMarkNoShow={onMarkNoShow} />
      <MarkPaidButton apt={apt} onMarkPaid={onMarkPaid} />
    </div>
  </div>
);

// ==================== professional group section ====================

const ProfessionalGroup = ({ group, businessName, selectedDate, onMarkAttended, onMarkNoShow, onMarkPaid }) => {
  const [collapsed, setCollapsed] = useState(false);
  const name = group.professionalName || 'Sin profesional asignado';

  return (
    <div className="odap-group">
      <button
        className="odap-group-header"
        onClick={() => setCollapsed((c) => !c)}
        aria-expanded={!collapsed}
      >
        <span className="odap-prof-name">{name}</span>
        <span className="odap-prof-count">
          {group.appointmentsCount} turno{group.appointmentsCount !== 1 ? 's' : ''}
        </span>
        <span className="odap-chevron" aria-hidden="true">{collapsed ? '▶' : '▼'}</span>
      </button>
      {!collapsed && (
        <div className="odap-group-body">
          {group.appointments.map((apt) => (
            <AgendaRow
              key={apt.appointmentId}
              apt={apt}
              businessName={businessName}
              selectedDate={selectedDate}
              onMarkAttended={onMarkAttended}
              onMarkNoShow={onMarkNoShow}
              onMarkPaid={onMarkPaid}
            />
          ))}
        </div>
      )}
    </div>
  );
};

// ==================== EJE 16 (V1.0 Laura — 2026-05-22): Manual pending section + payment modal ====================
//
// UX deliberada — psicología Andy (coordinator, uso diario):
// - Velocidad > belleza. Lista clara, botones grandes (≥44px), acción 1-click.
// - Confirmar = acción frecuente → SIN confirm dialog (1-click).
// - Cancelar = acción destructiva → CON window.confirm criollo (defensa básica).
// - Modal pago: amount defaultValue=totalAmount (UX speed). Method dropdown defaultValue=último
//   usado por Andy via localStorage (ahorra clicks en use-case diario).
// - Auto-focus en amount input al abrir modal (Andy escribe sin tab inicial).
// - Empty state OPERATIVO-CALMO ("Tu agenda está al día") NO promocional.

// ManualPaymentMethod enum (backend ManualPaymentMethod.java líneas 7-17).
// Lista cerrada — Select nativo OK (no requiere A02Select per feedback_a02select_pattern.md).
const PAYMENT_METHOD_OPTIONS = [
  { value: 'CASH',         label: 'Efectivo' },
  { value: 'TRANSFER',     label: 'Transferencia' },
  { value: 'MERCADO_PAGO', label: 'Mercado Pago' },
  { value: 'PAYPAL',       label: 'PayPal' },
  { value: 'CARD',         label: 'Tarjeta' },
  { value: 'OTHER',        label: 'Otro' },
];

const LAST_METHOD_STORAGE_KEY = 'vinda_andy_last_payment_method';

// FIX-UX1 (F1 ANDY-MEDIUM-12 2026-05-22): porcentaje default de seña sobre el total.
// R-46: SAFETY NET contra cobranza accidental al 100% — Andy cobra ~100 turnos/mes, sin
// este default Andy puede aceptar el modal con $50000 (total) cuando quiso cobrar $25000
// (seña 50%). Cliente reclama, audit roto, Laura pierde tiempo + dinero + confianza.
// 50% es el patrón de seña típico en peluquerías/psicología/estética (no es jurisdiccional
// ni regulado — es convención de la industria). Configurable a nivel empresa en V1.1.
const DEFAULT_DEPOSIT_PERCENT = 0.5;

const ManualPaymentModal = ({ isOpen, onClose, appointment, paymentType, onSave }) => {
  // FIX-UX1: amount default depende del paymentType + priceAtBooking (snapshot LF-1 inmutable).
  //   - DEPOSIT: priceAtBooking * DEFAULT_DEPOSIT_PERCENT (50% del total — safety net).
  //   - REMAINING: priceAtBooking - manualDepositAmount (lo que falta cobrar).
  //   - Sin priceAtBooking (turnos legacy/AVAILABLE): vacío → Andy escribe a mano.
  // R-46: Math.round para que el monto sea entero y consistente con la UX del input numérico.
  // El owner SIEMPRE puede sobrescribir manualmente el input — esto es solo el seed inicial.
  const computeDefaultAmount = () => {
    if (!appointment?.priceAtBooking) return '';
    const total = Number(appointment.priceAtBooking);
    if (!Number.isFinite(total) || total <= 0) return '';
    if (paymentType === 'DEPOSIT') {
      return String(Math.round(total * DEFAULT_DEPOSIT_PERCENT));
    }
    if (paymentType === 'REMAINING') {
      const alreadyPaid = Number(appointment?.manualDepositAmount || 0);
      const remaining = total - (Number.isFinite(alreadyPaid) ? alreadyPaid : 0);
      // Si por algún motivo seña ≥ total, mostramos 0 (caso edge: cobraron de más).
      return String(Math.max(0, Math.round(remaining)));
    }
    return String(total);
  };
  const defaultAmount = computeDefaultAmount();

  // method default: último usado por Andy (localStorage), fallback CASH.
  const [method, setMethod] = useState(() => {
    try {
      return localStorage.getItem(LAST_METHOD_STORAGE_KEY) || 'CASH';
    } catch {
      return 'CASH';
    }
  });
  const [amount, setAmount] = useState(defaultAmount);
  const [saving, setSaving] = useState(false);

  // Reset amount cuando cambia el appointment + auto-focus el input.
  // Doble useEffect para evitar deps loop con appointment ref.
  useEffect(() => {
    if (isOpen) {
      setAmount(defaultAmount);
    }
  }, [isOpen, defaultAmount]);

  const handleSave = async () => {
    const parsedAmount = parseFloat(amount);
    if (!amount || isNaN(parsedAmount) || parsedAmount <= 0) {
      showToast('Ingresá un monto válido mayor a 0', 'error');
      return;
    }
    setSaving(true);
    try {
      await onSave({
        paid: true,
        paymentType, // 'DEPOSIT' | 'REMAINING'
        paymentMethod: method,
        amount: parsedAmount,
      });
      // Persistir el último método usado solo si el save fue exitoso (no si falló).
      try {
        localStorage.setItem(LAST_METHOD_STORAGE_KEY, method);
      } catch {
        // localStorage puede fallar en incognito — no es crítico (UX speed-only).
      }
      onClose();
    } catch (err) {
      showToast(err?.message || 'No pudimos registrar el pago', 'error');
    } finally {
      setSaving(false);
    }
  };

  if (!isOpen || !appointment) return null;

  const title = paymentType === 'DEPOSIT' ? 'Registrar seña' : 'Registrar resto';
  const subtitle = paymentType === 'DEPOSIT'
    ? `Seña para ${appointment.clientName || 'el cliente'}`
    : `Saldo restante para ${appointment.clientName || 'el cliente'}`;

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={title}
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={saving}>
            Cancelar
          </Button>
          <Button variant="primary" onClick={handleSave} disabled={saving}>
            {saving ? 'Guardando…' : 'Guardar pago'}
          </Button>
        </>
      }
    >
      <div style={{ display: 'flex', flexDirection: 'column', gap: '1rem' }}>
        <p style={{ margin: 0, color: 'var(--color-text-secondary)', fontSize: '0.875rem' }}>
          {subtitle}
        </p>

        {/* FIX-UX1 (F1 ANDY-MEDIUM-12 2026-05-22): "Precio total del turno: $X" visible ANTES
            del input Monto. Sin esta línea Andy no tiene referencia inmediata del total y
            puede aceptar el modal con un monto incorrecto (especialmente con default seña 50%
            — sin ver el total no sabe si el 50% calculado es el correcto). Trust signal +
            anti-error. NO mostrar si priceAtBooking es null (turno legacy/AVAILABLE). */}
        {appointment?.priceAtBooking && (
          <div
            style={{
              background: 'var(--color-surface-2, #f9fafb)',
              border: '1px solid var(--color-border)',
              borderRadius: 'var(--radius-sm)',
              padding: '0.75rem 1rem',
              fontSize: 'var(--text-sm)',
            }}
          >
            <span style={{ color: 'var(--color-text-secondary)' }}>Precio total del turno:</span>
            <strong style={{ marginLeft: '0.5rem', color: 'var(--color-text)' }}>
              ${appointment.priceAtBooking}
            </strong>
            {paymentType === 'DEPOSIT' && (
              <span style={{ display: 'block', marginTop: '0.25rem', color: 'var(--color-text-secondary)', fontSize: 'var(--text-xs)' }}>
                Sugerencia: seña del 50% (${Math.round(Number(appointment.priceAtBooking) * DEFAULT_DEPOSIT_PERCENT)}). Editalo si necesitás otro monto.
              </span>
            )}
            {paymentType === 'REMAINING' && appointment?.manualDepositAmount && (
              <span style={{ display: 'block', marginTop: '0.25rem', color: 'var(--color-text-secondary)', fontSize: 'var(--text-xs)' }}>
                Seña ya cobrada: ${appointment.manualDepositAmount}. Saldo restante por defecto: ${Math.max(0, Math.round(Number(appointment.priceAtBooking) - Number(appointment.manualDepositAmount || 0)))}.
              </span>
            )}
          </div>
        )}

        <div>
          <label
            htmlFor="manual-payment-amount"
            style={{
              display: 'block',
              fontSize: 'var(--text-xs)',
              fontWeight: 'var(--font-bold)',
              color: 'var(--color-text-secondary)',
              marginBottom: '0.5rem',
              textTransform: 'uppercase',
              letterSpacing: '0.5px',
            }}
          >
            Monto
          </label>
          <input
            id="manual-payment-amount"
            type="number"
            min="0.01"
            step="0.01"
            // R-46: autoFocus en modal de uso frecuente para Andy (use-case diario, ahorra tab).
            autoFocus
            value={amount}
            onChange={(e) => setAmount(e.target.value)}
            placeholder="0.00"
            style={{
              width: '100%',
              padding: '0.75rem 1rem',
              border: '1px solid var(--color-border)',
              borderRadius: 'var(--radius-sm)',
              fontSize: 'var(--text-base)',
              background: 'var(--color-surface)',
              color: 'var(--color-text)',
              boxSizing: 'border-box',
              minHeight: 'var(--min-touch-target)',
            }}
          />
        </div>

        <div>
          <label
            htmlFor="manual-payment-method"
            style={{
              display: 'block',
              fontSize: 'var(--text-xs)',
              fontWeight: 'var(--font-bold)',
              color: 'var(--color-text-secondary)',
              marginBottom: '0.5rem',
              textTransform: 'uppercase',
              letterSpacing: '0.5px',
            }}
          >
            Método de pago
          </label>
          <select
            id="manual-payment-method"
            value={method}
            onChange={(e) => setMethod(e.target.value)}
            style={{
              width: '100%',
              padding: '0.75rem 1rem',
              border: '1px solid var(--color-border)',
              borderRadius: 'var(--radius-sm)',
              fontSize: 'var(--text-base)',
              background: 'var(--color-surface)',
              color: 'var(--color-text)',
              boxSizing: 'border-box',
              minHeight: 'var(--min-touch-target)',
              cursor: 'pointer',
            }}
          >
            {PAYMENT_METHOD_OPTIONS.map((opt) => (
              <option key={opt.value} value={opt.value}>
                {opt.label}
              </option>
            ))}
          </select>
        </div>
      </div>
    </Modal>
  );
};

const ManualPendingItem = ({ apt, onConfirm, onCancel, onOpenPaymentModal }) => {
  // priceAtBooking puede ser null en turnos legacy/AVAILABLE — guard
  const hasPrice = apt.priceAtBooking != null;

  return (
    <div className="odap-manual-pending__item">
      <div className="odap-manual-pending__info">
        <div className="odap-manual-pending__client">
          <strong>{apt.clientName || 'Cliente sin nombre'}</strong>
          {apt.clientPhone && (
            <span className="odap-manual-pending__phone"> · {apt.clientPhone}</span>
          )}
        </div>
        <div className="odap-manual-pending__detail">
          {apt.serviceName || 'Servicio sin nombre'}
          {apt.date && apt.startTime && (
            <> · {apt.date} {formatTime(apt.startTime)}</>
          )}
        </div>
        {apt.professionalName && (
          <div className="odap-manual-pending__prof">Profesional: {apt.professionalName}</div>
        )}
        {hasPrice && (
          <div className="odap-manual-pending__price">Precio: ${apt.priceAtBooking}</div>
        )}
      </div>

      <div className="odap-manual-pending__actions">
        {/* Botón WhatsApp Andy → cliente. Backend ya provee prefilledWhatsAppUrl listo (AppointmentResponseDTO líneas 248-258).
            Si no hay URL prefilled (cliente sin teléfono o viewer no es owner), no se muestra el botón. */}
        {apt.prefilledWhatsAppUrl && (
          <a
            href={apt.prefilledWhatsAppUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="odap-manual-pending__btn odap-manual-pending__btn--wa"
            aria-label={`Contactar a ${apt.clientName || 'cliente'} por WhatsApp`}
            title="Abrir WhatsApp con mensaje pre-rellenado"
          >
            WhatsApp
          </a>
        )}

        <button
          type="button"
          onClick={() => onConfirm(apt.id, apt.clientName)}
          className="odap-manual-pending__btn odap-manual-pending__btn--confirm"
          aria-label={`Confirmar reserva de ${apt.clientName || 'cliente'}`}
        >
          Confirmar reserva
        </button>

        <button
          type="button"
          onClick={() => onCancel(apt.id, apt.clientName)}
          className="odap-manual-pending__btn odap-manual-pending__btn--cancel"
          aria-label={`Cancelar reserva de ${apt.clientName || 'cliente'}`}
        >
          Cancelar reserva
        </button>

        <button
          type="button"
          onClick={() => onOpenPaymentModal(apt, 'DEPOSIT')}
          className="odap-manual-pending__btn odap-manual-pending__btn--payment"
        >
          {apt.manualDepositPaidAt ? 'Editar seña' : 'Registrar seña'}
        </button>

        <button
          type="button"
          onClick={() => onOpenPaymentModal(apt, 'REMAINING')}
          className="odap-manual-pending__btn odap-manual-pending__btn--payment"
        >
          {apt.manualRemainingPaidAt ? 'Editar resto' : 'Registrar resto'}
        </button>
      </div>
    </div>
  );
};

// FIX-UX2 (F2 ANDY-HIGH-02 2026-05-22): banner inline Undo post-confirm.
// Mostrado por 5s post-confirm con botón "Deshacer" que llama unconfirmManualAppointment.
// Pasada la ventana 5s, el banner desaparece silencioso (backend rechaza undos > 5min).
// R-46: NO usé el Toast del design system porque (a) no soporta action button, (b) modificarlo
// rompe otros usos en el repo. Inline banner es self-contained + accesible (aria-live).
const ManualUndoBanner = ({ appointmentId, clientName, onUndo, onDismiss }) => {
  const [secondsLeft, setSecondsLeft] = useState(5);
  const [undoing, setUndoing] = useState(false);

  useEffect(() => {
    if (secondsLeft <= 0) {
      onDismiss();
      return;
    }
    const t = setTimeout(() => setSecondsLeft((s) => s - 1), 1000);
    return () => clearTimeout(t);
  }, [secondsLeft, onDismiss]);

  const handleUndo = async () => {
    setUndoing(true);
    try {
      await onUndo(appointmentId);
    } finally {
      setUndoing(false);
      onDismiss();
    }
  };

  return (
    <div
      role="status"
      aria-live="polite"
      style={{
        position: 'fixed',
        bottom: '1rem',
        left: '50%',
        transform: 'translateX(-50%)',
        background: 'var(--color-success, #15803d)',
        color: 'var(--color-text-inverse, #ffffff)',
        padding: '0.75rem 1rem',
        borderRadius: 'var(--radius-md)',
        boxShadow: 'var(--shadow-lg)',
        zIndex: 'var(--z-toast, 500)',
        display: 'flex',
        alignItems: 'center',
        gap: '1rem',
        maxWidth: '95%',
        fontSize: 'var(--text-sm)',
        fontWeight: 'var(--font-medium, 500)',
      }}
    >
      <span>
        Reserva confirmada{clientName ? ` para ${clientName}` : ''}.{' '}
        <span style={{ opacity: 0.85, fontWeight: 400 }}>({secondsLeft}s)</span>
      </span>
      <button
        type="button"
        onClick={handleUndo}
        disabled={undoing}
        style={{
          background: 'transparent',
          border: '1px solid currentColor',
          color: 'currentColor',
          padding: '0.25rem 0.75rem',
          borderRadius: 'var(--radius-sm)',
          cursor: undoing ? 'wait' : 'pointer',
          fontWeight: 'var(--font-bold, 600)',
          fontSize: 'var(--text-sm)',
          minHeight: '32px',
        }}
        aria-label="Deshacer confirmación de la reserva"
      >
        {undoing ? 'Deshaciendo…' : 'Deshacer'}
      </button>
    </div>
  );
};

const ManualPendingSection = ({ companyId }) => {
  const [manualConfirmActive, setManualConfirmActive] = useState(null); // null = loading
  const [pendingList, setPendingList] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  // Modal state
  const [paymentModalState, setPaymentModalState] = useState({
    isOpen: false,
    appointment: null,
    paymentType: null, // 'DEPOSIT' | 'REMAINING'
  });

  // FIX-UX2: banner Undo state — single banner activo a la vez (el último confirm).
  const [undoBanner, setUndoBanner] = useState(null); // { appointmentId, clientName } | null

  // Fetch config + lista pendientes. Fail-soft en el config check para no romper
  // la página entera si el endpoint falla.
  const loadAll = useCallback(async () => {
    if (!companyId) return;
    setError(null);
    setLoading(true);
    try {
      const config = await manualConfirmAPI.get(companyId);
      const isActive = config?.manualConfirmationRequired === true;
      setManualConfirmActive(isActive);

      if (isActive) {
        const list = await ownerAPI.getManualPendingAppointments();
        setPendingList(Array.isArray(list) ? list : []);
      } else {
        setPendingList([]);
      }
    } catch (err) {
      setError(err?.message || 'No pudimos cargar las reservas pendientes');
      // Importante: en caso de error, asumimos NO activo para no bloquear el resto de la agenda.
      // Si el owner espera ver la sección y no aparece, el ErrorMessage les informa.
      setManualConfirmActive(false);
    } finally {
      setLoading(false);
    }
  }, [companyId]);

  useEffect(() => {
    loadAll();
  }, [loadAll]);

  const handleConfirm = useCallback(async (appointmentId, clientName) => {
    try {
      await ownerAPI.confirmManualAppointment(appointmentId);
      // FIX-UX2: mostramos banner Undo en lugar del toast estándar — el banner tiene
      // botón "Deshacer" con timeout 5s para revertir click accidental.
      setUndoBanner({ appointmentId, clientName });
      // Refresh: turno desaparece de pending-manual (status pasa a CONFIRMED).
      loadAll();
    } catch (err) {
      showToast(err?.message || 'No pudimos confirmar la reserva. Intentá de nuevo.', 'error');
    }
  }, [loadAll]);

  // FIX-UX2 (F2 ANDY-HIGH-02 2026-05-22): handler del botón Deshacer del banner.
  // Llama unconfirmManualAppointment; el backend rechaza si pasó la ventana de 5min.
  const handleUndo = useCallback(async (appointmentId) => {
    try {
      await ownerAPI.unconfirmManualAppointment(appointmentId);
      showToast('Confirmación deshecha. El turno volvió a pendiente.', 'success');
      // Refresh: turno reaparece en pending-manual con status=PENDING.
      loadAll();
    } catch (err) {
      // Backend devuelve 422 si pasó la ventana 5min — copy criollo defensive.
      showToast(
        err?.message || 'No pudimos deshacer la confirmación. Cancelá el turno manualmente si fue por error.',
        'error'
      );
    }
  }, [loadAll]);

  const handleCancel = useCallback(async (appointmentId, clientName) => {
    // Confirmación criolla para acción destructiva. window.confirm es nativo + accesible.
    // R-46: NO uso confirm para Confirmar (acción frecuente), SÍ uso confirm para Cancelar (destructiva).
    const ok = window.confirm(
      `¿Cancelar la reserva de ${clientName || 'este cliente'}? El horario se libera y el cliente recibe un email.`
    );
    if (!ok) return;
    try {
      await ownerAPI.cancelManualAppointment(appointmentId, 'Cancelada por el coordinador/a');
      showToast('Reserva cancelada', 'success');
      loadAll();
    } catch (err) {
      showToast(err?.message || 'No pudimos cancelar la reserva. Intentá de nuevo.', 'error');
    }
  }, [loadAll]);

  const handleOpenPaymentModal = useCallback((appointment, paymentType) => {
    setPaymentModalState({ isOpen: true, appointment, paymentType });
  }, []);

  const handleClosePaymentModal = useCallback(() => {
    setPaymentModalState({ isOpen: false, appointment: null, paymentType: null });
  }, []);

  const handleSavePayment = useCallback(async (body) => {
    if (!paymentModalState.appointment) return;
    await ownerAPI.markManualPayment(paymentModalState.appointment.id, body);
    showToast('Pago registrado', 'success');
    loadAll();
  }, [paymentModalState.appointment, loadAll]);

  // No renderizar la sección si la empresa no tiene el modo activo
  // (sin loading state visible para el caso común — la mayoría de empresas NO usan el modo).
  if (manualConfirmActive === false && !error) return null;

  // Loading: skeleton solo durante el primer fetch (no oculta el resto de la agenda).
  if (loading && manualConfirmActive === null) {
    return (
      <section className="odap-manual-pending">
        <h2 className="odap-manual-pending__title">Reservas pendientes de confirmar</h2>
        <LoadingSpinnerBlock size="sm" minHeight="80px" padding="0.5rem" />
      </section>
    );
  }

  // Error state — fail-soft retry, no oculta el resto de la agenda.
  if (error) {
    return (
      <section className="odap-manual-pending">
        <h2 className="odap-manual-pending__title">Reservas pendientes de confirmar</h2>
        <ErrorMessage message={error} onRetry={loadAll} />
      </section>
    );
  }

  return (
    <>
      <section className="odap-manual-pending">
        <h2 className="odap-manual-pending__title">Reservas pendientes de confirmar</h2>

        {pendingList.length === 0 ? (
          <div className="odap-manual-pending__empty">
            <p className="odap-manual-pending__empty-title">Tu agenda está al día</p>
            <p className="odap-manual-pending__empty-sub">
              Cuando llegue una reserva nueva, vas a verla acá para que la confirmes.
            </p>
          </div>
        ) : (
          <ul className="odap-manual-pending__list">
            {pendingList.map((apt) => (
              <ManualPendingItem
                key={apt.id}
                apt={apt}
                onConfirm={handleConfirm}
                onCancel={handleCancel}
                onOpenPaymentModal={handleOpenPaymentModal}
              />
            ))}
          </ul>
        )}
      </section>

      <ManualPaymentModal
        isOpen={paymentModalState.isOpen}
        onClose={handleClosePaymentModal}
        appointment={paymentModalState.appointment}
        paymentType={paymentModalState.paymentType}
        onSave={handleSavePayment}
      />

      {/* FIX-UX2 (F2 ANDY-HIGH-02 2026-05-22): banner Undo post-confirm. Solo render si hay
          undoBanner activo. El banner se auto-dismisses tras 5s (matcheando la ventana backend). */}
      {undoBanner && (
        <ManualUndoBanner
          appointmentId={undoBanner.appointmentId}
          clientName={undoBanner.clientName}
          onUndo={handleUndo}
          onDismiss={() => setUndoBanner(null)}
        />
      )}
    </>
  );
};

// ==================== main page ====================

const OwnerDayAgendaPage = () => {
  const { currentCompany } = useAuth();
  const companyId = currentCompany?.companyId;

  const [searchParams, setSearchParams] = useSearchParams();

  // Derive selectedDate from URL query param; fall back to today
  const todayISO = toISODate(new Date());
  const urlDate = searchParams.get('date');
  const selectedDate = (urlDate && /^\d{4}-\d{2}-\d{2}$/.test(urlDate)) ? urlDate : todayISO;

  const [agenda, setAgenda] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  const loadAgenda = useCallback(async (date) => {
    if (!companyId) return;
    try {
      setLoading(true);
      setError(null);
      const data = await ownerAPI.getDayAgenda(companyId, date);
      setAgenda(data);
    } catch (err) {
      setError(err.message || 'Error al cargar la agenda');
    } finally {
      setLoading(false);
    }
  }, [companyId]);

  useEffect(() => {
    loadAgenda(selectedDate);
  }, [loadAgenda, selectedDate]);

  // Navigate: update URL param (replaces history entry for prev/next, pushes for explicit picker selection)
  const goToDate = useCallback((isoDate, replace = false) => {
    setSearchParams({ date: isoDate }, { replace });
  }, [setSearchParams]);

  // Keyboard navigation: left = prev day, right = next day
  useEffect(() => {
    const handleKeyDown = (e) => {
      // Ignore when focus is inside an input/textarea/select
      if (['INPUT', 'TEXTAREA', 'SELECT'].includes(e.target.tagName)) return;
      if (e.key === 'ArrowLeft') {
        e.preventDefault();
        goToDate(addDays(selectedDate, -1), true);
      } else if (e.key === 'ArrowRight') {
        e.preventDefault();
        goToDate(addDays(selectedDate, 1), true);
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [selectedDate, goToDate]);

  // PV-05: Attendance actions
  const handleMarkAttended = useCallback(async (appointmentId) => {
    try {
      await ownerAPI.markAttended(appointmentId);
      showToast('Turno marcado como asistido', 'success');
      loadAgenda(selectedDate); // Reload to reflect updated status
    } catch (err) {
      showToast(err.message || 'Error al marcar asistencia', 'error');
    }
  }, [selectedDate, loadAgenda]);

  const handleMarkNoShow = useCallback(async (appointmentId) => {
    try {
      await ownerAPI.markNoShow(appointmentId, false);
      showToast('Turno marcado como no se presentó', 'success');
      loadAgenda(selectedDate);
    } catch (err) {
      showToast(err.message || 'Error al marcar inasistencia', 'error');
    }
  }, [selectedDate, loadAgenda]);

  // PV-14: Mark as paid
  const handleMarkPaid = useCallback(async (appointmentId) => {
    try {
      await ownerAPI.markAsPaid(appointmentId);
      showToast('Turno marcado como cobrado', 'success');
      loadAgenda(selectedDate);
    } catch (err) {
      showToast(err.message || 'Error al registrar pago', 'error');
    }
  }, [selectedDate, loadAgenda]);

  // PV-07: Walk-in booking modal
  const [walkInOpen, setWalkInOpen] = useState(false);

  const handleWalkInSuccess = useCallback(() => {
    loadAgenda(selectedDate);
  }, [selectedDate, loadAgenda]);

  const isToday = selectedDate === todayISO;

  if (!companyId) {
    return (
      <div className="odap-empty">
        <p>Seleccioná una empresa para ver la agenda del día.</p>
      </div>
    );
  }

  return (
    <div className="odap-container">

      {/* EJE 16 (V1.0 Laura — 2026-05-22): sección Andy "Reservas pendientes de confirmar".
          Solo renderiza si la empresa tiene manualConfirmationRequired=true (el subcomponente
          decide internamente fail-soft). Posicionada arriba de la agenda del día — es el
          use-case más urgente para Andy (necesita confirmar antes de que expire). */}
      <ManualPendingSection companyId={companyId} />

      {/* PV-07: Quick walk-in button */}
      <div className="odap-walkin-bar">
        <button
          type="button"
          onClick={() => setWalkInOpen(true)}
          className="odap-walkin-btn"
        >
          + Nuevo turno
        </button>
      </div>

      {/* Navigation header */}
      <div className="odap-navbar">
        <button
          className="odap-nav-btn"
          onClick={() => goToDate(addDays(selectedDate, -1), true)}
          title="Día anterior (←)"
        >
          ◀ Anterior
        </button>
        <div className="odap-date-center">
          <h2 className="odap-date-title">{formatDateHeader(selectedDate)}</h2>
          <input
            type="date"
            value={selectedDate}
            onChange={(e) => e.target.value && goToDate(e.target.value, false)}
            className="odap-date-picker"
            title="Ir a fecha específica"
          />
        </div>
        <button
          className="odap-nav-btn"
          onClick={() => goToDate(addDays(selectedDate, 1), true)}
          title="Día siguiente (→)"
        >
          Siguiente ▶
        </button>
      </div>

      {!isToday && (
        <button
          className="odap-today-link"
          onClick={() => goToDate(todayISO, false)}
        >
          Volver a hoy
        </button>
      )}

      {/* Content */}
      {loading && <LoadingSpinnerBlock minHeight="180px" />}

      {!loading && error && (
        <ErrorMessage message={error} onRetry={() => loadAgenda(selectedDate)} />
      )}

      {!loading && !error && agenda && (
        <>
          <p className="odap-summary">
            {agenda.totalAppointments === 0
              ? 'No hay turnos para este día'
              : `${agenda.totalAppointments} turno${agenda.totalAppointments !== 1 ? 's' : ''} en total`}
          </p>

          {agenda.totalAppointments === 0 ? (
            <div className="odap-empty-state">
              <p className="odap-empty-state__emoji"></p>
              <p className="odap-empty-state__title">No hay turnos para este día</p>
              <p className="odap-empty-state__sub">
                {isToday
                  ? 'Podés agendar un turno para un cliente con el botón "Nuevo turno".'
                  : 'Cuando se reserve un turno para esta fecha, aparecerá acá.'}
              </p>
              {isToday && (
                <button
                  type="button"
                  onClick={() => setWalkInOpen(true)}
                  className="odap-empty-state__btn"
                >
                  + Nuevo turno
                </button>
              )}
            </div>
          ) : (
            <div className="odap-group-list">
              {agenda.groups.map((group, idx) => (
                <ProfessionalGroup
                  key={group.professionalId != null ? group.professionalId : `orphan-${idx}`}
                  group={group}
                  businessName={currentCompany?.companyName || ''}
                  selectedDate={selectedDate}
                  onMarkAttended={handleMarkAttended}
                  onMarkNoShow={handleMarkNoShow}
                  onMarkPaid={handleMarkPaid}
                />
              ))}
            </div>
          )}
        </>
      )}

      {/* PV-07: Walk-in booking modal */}
      <WalkInBookingModal
        isOpen={walkInOpen}
        onClose={() => setWalkInOpen(false)}
        onSuccess={handleWalkInSuccess}
      />
    </div>
  );
};

export default OwnerDayAgendaPage;
