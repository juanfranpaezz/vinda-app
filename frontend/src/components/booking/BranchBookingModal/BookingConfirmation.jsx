import React, { useState, useEffect } from 'react';
import { appointmentAPI } from '../../../services/api/appointmentAPI';
// RecurringBookingPanel eliminado del UI cliente (CEO 2026-05-29) — recurring booking no es V1.0 Laura.
// Backend RecurringBookingService + APIs (previewRecurringBooking, bookRecurringSeries) quedan disponibles
// como dead code para V1.1 cuando se reintroduzca el feature.
import { createPreference } from '../../../services/api/paymentAPI';
import { showToast } from '../../../utils/showToast';
import logger from '../../../utils/logger';
import { useFamilyContext } from '../../../state/FamilyContext';
import { useAuth } from '../../../state/AuthContext';
import { getPriceDisplay } from '../../../services/api/serviceAPI';
import { formatSlotDual } from '../../../utils/timezoneUtils';

/**
 * Paso de confirmación de turno (compartido por Professional y Branch booking).
 * Soporta reserva para familiares dependientes (gestión completa).
 * Opcional: badge y sobrecosto de última hora cuando isEmergencySlot es true.
 * Virtual session: muestra card con link Zoom/Meet cuando branch.isVirtual = true.
 */
const BookingConfirmation = ({
  service,
  company,
  branch,
  slot,
  professional,
  onConfirm,
  onBack,
  onSlotOccupied,
  isEmergencySlot = false,
  emergencySurcharge = null,
  emergencyAutoApprove = null,
}) => {
  const { isAuthenticated } = useAuth();
  const { familyMembers, loadFamilyMembers } = useFamilyContext();
  const [confirming, setConfirming] = useState(false);
  const [assignedData, setAssignedData] = useState(null); // { professional, room }
  const [bookedForFamilyMemberId, setBookedForFamilyMemberId] = useState(null);
  const [payingDeposit, setPayingDeposit] = useState(false);
  const [bookedAppointment, setBookedAppointment] = useState(null); // appointment after booking, before payment
  const [linkCopiado, setLinkCopiado] = useState(false); // feedback visual al copiar link

  // Cargar familiares si no están disponibles (puede pasar si el modal cargó antes que el contexto)
  useEffect(() => {
    if (isAuthenticated && familyMembers.length === 0) {
      loadFamilyMembers();
    }
  }, [isAuthenticated]); // eslint-disable-line react-hooks/exhaustive-deps

  // Familiares con permiso de gestión completa
  const dependents = familyMembers.filter(
    (m) => m.status === 'DIRECT' || (m.status === 'ACCEPTED' && m.isDependent)
  );

  const handleConfirm = async () => {
    try {
      setConfirming(true);

      const appointment = await appointmentAPI.bookBySlot({
        serviceId: service.id,
        branchId: branch.id,
        professionalId: professional?.id || null,
        date: slot.date,
        time: slot.time,
        bookedForFamilyMemberId: bookedForFamilyMemberId || null,
      });

      // Backend devuelve el appointment reservado
      setAssignedData({
        professional: appointment.professional || professional,
        room: appointment.room,
      });

      // D4: If service requires a deposit, show the payment button instead of closing immediately
      if (service.depositRequired) {
        setBookedAppointment(appointment);
        // Do not call onConfirm yet — wait for user to pay or skip
        return;
      }

      onConfirm(appointment);
    } catch (error) {
      logger.error('Error booking appointment', error);
      
      // Manejo específico de errores
      if (error.message && (error.message.includes('ya no está disponible') || error.message.includes('ya fue reservado') || error.message.includes('se superpone'))) {
        showToast('Este turno ya fue tomado por otro cliente. Por favor, seleccioná otro horario.', 'error');
        onSlotOccupied({ 
          message: 'Turno ocupado',
          alternatives: [] 
        });
        return;
      }
      
      if (error.message && error.message.includes('no se encontró')) {
        showToast('El turno seleccionado no está disponible. Por favor, refrescá la página.', 'error');
        return;
      }
      
      if (error.code === 'SLOT_OCCUPIED') {
        onSlotOccupied(error);
        return;
      }

      showToast(error.message || 'Error al confirmar el turno. Por favor, intentá nuevamente.', 'error');
    } finally {
      setConfirming(false);
    }
  };

  /**
   * Called when the user clicks "Pagar seña" after the appointment was created.
   * Calls the backend to create a MercadoPago Checkout Pro preference and redirects.
   */
  const handlePayDeposit = async () => {
    if (!bookedAppointment) return;
    try {
      setPayingDeposit(true);
      const preference = await createPreference(bookedAppointment.id, company.id);
      // Backend ya decide sandbox vs prod via checkoutUrl — usar sandboxInitPoint first impide pago real (audit T16)
      const payUrl = preference.checkoutUrl || preference.initPoint;
      if (!payUrl) {
        throw new Error('No se recibió la URL de pago de MercadoPago.');
      }
      // Redirect to MercadoPago — this leaves the SPA
      window.location.href = payUrl;
    } catch (error) {
      logger.error('[BookingConfirmation] Error creating MP preference', error);
      showToast(error.message || 'Error al iniciar el pago. Podés pagarlo desde "Mis turnos".', 'error');
      setPayingDeposit(false);
    }
  };

  /**
   * Called when the user explicitly skips the deposit payment.
   * The appointment is already confirmed — they just won't pay the deposit now.
   */
  const handleSkipDeposit = () => {
    if (bookedAppointment) {
      onConfirm(bookedAppointment);
    }
  };

  const formatDate = (dateStr) => {
    const date = new Date(dateStr);
    return date.toLocaleDateString('es-AR', {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
      year: 'numeric'
    });
  };

  /**
   * Copia el link de la sesión al portapapeles y muestra feedback visual temporario.
   * Usamos navigator.clipboard (API moderna, requiere HTTPS o localhost — ambos entornos soportados).
   */
  const copiarLink = async (url) => {
    try {
      await navigator.clipboard.writeText(url);
      setLinkCopiado(true);
      // Resetear el feedback después de 2.5 segundos para no inducir confusión
      setTimeout(() => setLinkCopiado(false), 2500);
    } catch {
      // Fallback: clipboard no disponible (caso raro en browser moderno con HTTPS)
      showToast('No se pudo copiar automáticamente. Copiá el link manualmente.', 'error');
    }
  };

  /**
   * Card que muestra el link de sesión virtual.
   * Se muestra cuando branch.isVirtual = true (pre-confirmación) o cuando
   * bookedAppointment.streamingUrl está presente (post-confirmación sin depósito).
   *
   * @param {string|null} url - URL de la sesión. Null = owner aún no la configuró.
   */
  const VirtualSessionCard = ({ url }) => {
    // URL acortada para mostrar en pantalla: solo el host + primeros 30 chars del path
    const urlMostrada = (() => {
      if (!url) return null;
      try {
        const parsed = new URL(url);
        const path = parsed.pathname + parsed.search;
        const pathCorto = path.length > 30 ? path.slice(0, 30) + '...' : path;
        return parsed.host + pathCorto;
      } catch {
        // URL malformada — mostrar los primeros 50 caracteres
        return url.length > 50 ? url.slice(0, 50) + '...' : url;
      }
    })();

    return (
      <div className="virtual-session-card" role="region" aria-label="Link de sesión virtual">
        <div className="virtual-session-card__header">
          {/* SVG de cámara de video — sin emoji literal para evitar diferencias entre SO */}
          <svg
            className="virtual-session-card__icon"
            xmlns="http://www.w3.org/2000/svg"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
            strokeLinejoin="round"
            aria-hidden="true"
            width="20"
            height="20"
          >
            <polygon points="23 7 16 12 23 17 23 7" />
            <rect x="1" y="5" width="15" height="14" rx="2" ry="2" />
          </svg>
          <span className="virtual-session-card__title">Link de la sesión virtual</span>
        </div>

        {url ? (
          <>
            <p className="virtual-session-card__description">
              El día de tu turno, hacé clic acá para conectarte:
            </p>
            <div className="virtual-session-card__link-row">
              <a
                href={url}
                target="_blank"
                rel="noopener noreferrer"
                className="virtual-session-card__link"
                aria-label={`Abrir sesión virtual en ${urlMostrada} (se abre en nueva pestaña)`}
              >
                {urlMostrada}
              </a>
              <button
                type="button"
                className="virtual-session-card__copy-btn"
                onClick={() => copiarLink(url)}
                aria-label="Copiar link de la sesión al portapapeles"
              >
                {linkCopiado ? '¡Copiado!' : 'Copiar link'}
              </button>
            </div>
          </>
        ) : (
          // Estado vacío: turno virtual pero owner aún no configuró el link
          <p className="virtual-session-card__pending">
            El profesional todavía no cargó el link de la sesión. Te lo enviaremos por mail cuando esté listo.
          </p>
        )}
      </div>
    );
  };

  // ── Deposit payment panel (shown after booking when depositRequired) ──
  if (bookedAppointment) {
    // Bug demo Laura LF-1 PERCENT depositMode mostraba precio total en vez de la seña calculada.
    // CEO directive 2026-05-08: calcular monto seña según depositMode antes de mostrar al cliente.
    // FIXED → PERCENT: Math.round(price * percent / 100) con HALF_UP (integer cents ARS).
    // FIXED → FIXED: usar depositAmount directamente.
    // FIXED → depositRequired=false o datos ausentes: no mostrar línea seña (depositAmount null → bloque oculto).
    let depositAmountRaw = null;
    if (service.depositMode === 'PERCENT') {
      // Extraer monto numérico ARS para calcular la seña — service.price eliminado en Bloque A backend.
      // Fallback a USD si no hay ARS (raro para seña, pero robusto). Si no hay prices, seña queda null → bloque oculto.
      const arsPrice = service.prices?.find(p => p.currency === 'ARS' && p.active !== false);
      const usdPrice = service.prices?.find(p => p.currency === 'USD' && p.active !== false);
      const price = arsPrice ? Number(arsPrice.amount) : (usdPrice ? Number(usdPrice.amount) : null);
      const pct   = service.depositPercent ? Number(service.depositPercent) : null;
      if (price !== null && pct !== null) {
        // HALF_UP en JS: Math.round es HALF_UP para valores .5 positivos — equivalente al BigDecimal HALF_UP del backend
        depositAmountRaw = Math.round((price * pct) / 100);
      }
      // si depositPercent es null → fallback null → bloque seña no se muestra ("Sin seña")
    } else {
      // FIXED mode (o null/undefined depositMode): leer depositAmount
      depositAmountRaw = service.depositAmount ? Number(service.depositAmount) : null;
    }
    const depositAmount = depositAmountRaw !== null
      ? depositAmountRaw.toLocaleString('es-AR', { minimumFractionDigits: 2 })
      : null;

    // F-01 fix (2026-05-29) — bug crítico Laura: el panel de seña mostraba "¡Turno confirmado!"
    // cuando en realidad el backend creó el appointment en status=PENDING+manualPendingConfirm=true
    // (flujo Laura). El cliente leía "confirmado" mientras Andy NO había confirmado nada — riesgo
    // de pagar seña a turno que el coordinador podría rechazar / mover. Doc: FLUJO_MANUAL_CONFIRM_VS_COBROS_2026-05-29.md.
    //
    // Detección dual: (1) appointment.manualPendingConfirm del response backend (autoritativo —
    // el backend decide si fue forzado a PENDING por flag empresa), (2) fallback company.manualConfirmationRequired
    // por si el response omite el flag (defensive — null/undefined trata como false). El doble check
    // evita falsos negativos en edge case donde backend no propaga el flag por bug futuro.
    const isManualPending = bookedAppointment?.manualPendingConfirm === true
      || company?.manualConfirmationRequired === true;
    // F-01 bug latente fix (2026-05-30) — coordinatorName/Whatsapp se leían de `company` (CompanyPublicDTO)
    // que NUNCA expone coordinatorWhatsapp por security R1 (ver CompanyPublicDTO.java:111 y
    // companySettingsAPI.js:49). Resultado: el bloque coordinador nunca se renderizaba en prod
    // aunque el booking sea PENDING con coordinador configurado.
    // Fix: leer del APPOINTMENT (AppointmentResponseDTO:211,233) que SÍ los puebla en flujo
    // PENDING manual (AppointmentServiceImpl los copia de Company al response). Patrón idéntico
    // al BookingSuccessTentative.jsx:51-52 y al hermano SelectAppointmentSlot.jsx:532-533 (M-14 §5.2).
    // NO hay fallback desde company — CompanyPublicDTO no expone coordinatorName (ver R1 arriba).
    // Si el appointment no trae el campo, el bloque coordinador simplemente no renderiza (guard abajo).
    const coordinatorName = bookedAppointment?.coordinatorName || null;
    const coordinatorWhatsapp = bookedAppointment?.coordinatorWhatsapp || null;

    return (
      <div
        className={`booking-confirmation booking-confirmation--deposit ${isManualPending ? 'booking-confirmation--pending' : ''}`}
        data-testid="deposit-step"
      >
        {/* Icono variant: check verde para CONFIRMED, reloj/clock para PENDING manual.
            Usamos clase CSS distinta — el ícono visual lo define styles.css por clase. */}
        <div className={isManualPending ? 'deposit-pending-icon' : 'deposit-success-icon'} aria-hidden="true"></div>

        {/* [UX-LOCK] Título y copy bifurcados por isManualPending — decisión PO 2026-05-29 (CEO F-01).
            PENDING: "Recibimos tu solicitud" (proceso humano en curso, NO rechazo connotativo —
            misma estrategia que BookingSuccessTentative). CONFIRMED: "¡Turno confirmado!" (legacy ok).
            Copy de la descripción explica: turno EN ESPERA + seña es ADELANTO opcional, no garantía,
            porque Andy puede mover/rechazar el turno y obligaría a reembolsar. */}
        <h3 className="confirmation-title">
          {isManualPending ? 'Recibimos tu solicitud de turno' : '¡Turno confirmado!'}
        </h3>
        <p className="deposit-description">
          {isManualPending
            ? 'Tu turno queda en espera mientras lo coordinamos. Si querés, podés adelantar la seña ahora — quedará como anticipo cuando confirmemos.'
            : 'Este servicio requiere el pago de una seña para garantizar tu reserva.'}
        </p>

        {/* Info coordinadora — solo visible en flujo PENDING manual. Texto INFORMATIVO sin botón wa.me
            (mismo criterio que BookingSuccessTentative: Andy inicia contacto, NO el cliente — CEO 2026-05-18).
            Renderiza solo si coordinatorName está configurado. coordinatorWhatsapp opcional como texto adicional. */}
        {isManualPending && coordinatorName && (
          <div className="deposit-coordinator" role="note" aria-label="Información del coordinador">
            <p className="deposit-coordinator__text">
              {coordinatorName} se va a poner en contacto con vos para confirmar el turno.
              {coordinatorWhatsapp && (
                <>
                  {' '}
                  <span className="deposit-coordinator__wa">WhatsApp: {coordinatorWhatsapp}</span>
                </>
              )}
            </p>
          </div>
        )}

        {depositAmount && (
          <div className="deposit-amount-box">
            <span className="deposit-amount-label">Seña a pagar</span>
            <span className="deposit-amount-value">
              {/* Moneda de la seña: ARS si hay precio ARS, USD si solo USD, default ARS */}
              ${depositAmount} {service.prices?.find(p => p.active !== false)?.currency || 'ARS'}
            </span>
          </div>
        )}

        {/* Link virtual: post-confirmación, usando streamingUrl del turno ya creado.
            bookedAppointment.streamingUrl viene del auto-copy branch.meetingUrl (AppointmentServiceImpl). */}
        {bookedAppointment.streamingUrl !== undefined && branch?.isVirtual && (
          <VirtualSessionCard url={bookedAppointment.streamingUrl || null} />
        )}

        <p className="deposit-hint">
          {isManualPending
            ? 'Al pagar serás redirigido a MercadoPago. El cobro queda como anticipo — si por algún motivo no podemos confirmar el turno, te lo devolvemos.'
            : 'Al hacer clic en "Pagar seña" serás redirigido a MercadoPago para completar el pago de forma segura.'}
        </p>

        <div className="confirmation-actions">
          {/* Botón secundario: copy bifurcado. PENDING usa "Pagar cuando confirmen" (coordinación pendiente),
              CONFIRMED legacy usa "Pagar después" (turno ya firme). Misma acción onClick = skip flow. */}
          <button
            className="btn-secondary"
            onClick={handleSkipDeposit}
            disabled={payingDeposit}
          >
            {isManualPending ? 'Pagar cuando confirmen' : 'Pagar después'}
          </button>
          <button
            className="btn-primary btn-pay-deposit"
            onClick={handlePayDeposit}
            disabled={payingDeposit}
            data-testid="btn-pagar-sena"
          >
            {payingDeposit
              ? 'Iniciando pago...'
              : isManualPending
                ? `Adelantar seña de $${depositAmount || '...'}`
                : `Pagar seña de $${depositAmount || '...'}`}
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className={`booking-confirmation ${isEmergencySlot ? 'booking-confirmation--emergency' : ''}`} data-testid="confirm-step">
      <h3 className="confirmation-title">
        {isEmergencySlot ? ' Confirmar reserva de última hora' : 'Confirmar turno'}
      </h3>
      {isEmergencySlot && (
        <div className="emergency-badge">
          Turno de última hora — dentro del plazo mínimo
          {emergencySurcharge != null && Number(emergencySurcharge) > 0 && (
            <span className="emergency-badge__surcharge">
              +${Number(emergencySurcharge).toLocaleString('es-AR', { minimumFractionDigits: 2 })}
            </span>
          )}
        </div>
      )}

      <div className="confirmation-summary">
        {/* Servicio */}
        <div className="confirmation-item">
          <div className="confirmation-icon"></div>
          <div className="confirmation-content">
            <div className="confirmation-label">Servicio</div>
            <div className="confirmation-value">{service.name}</div>
            <div className="confirmation-detail">
              {service.durationMinutes}min
              {/* Precio desde prices[] — campo service.price eliminado en Bloque A backend */}
              {getPriceDisplay(service.prices) !== 'Precio a consultar' && ` · ${getPriceDisplay(service.prices)}`}
            </div>
          </div>
        </div>

        {/* Empresa y Sucursal */}
        <div className="confirmation-item">
          <div className="confirmation-icon"></div>
          <div className="confirmation-content">
            <div className="confirmation-label">Empresa</div>
            <div className="confirmation-value">{company.name}</div>
            <div className="confirmation-detail">
              {branch.name} · {branch.address || branch.city}
            </div>
          </div>
        </div>

        {/* Fecha y hora — Multi-TZ V1.0: si el negocio está en TZ distinta al browser
            del cliente (típico: Laura en BA con cliente en NY/Madrid), mostramos AMBAS
            horas más etiqueta explícita para evitar no-shows por confusión de huso horario.
            En misma TZ → solo "15:00" (sin sufijo redundante).
            Fuente del branchTimezone: AvailableAppointmentDTO.branchTimezone (backend mapper). */}
        {(() => {
          const tzInfo = formatSlotDual(slot.date, slot.time, branch?.timezone);
          return (
            <div className="confirmation-item">
              <div className="confirmation-icon"></div>
              <div className="confirmation-content">
                <div className="confirmation-label">Fecha y hora</div>
                <div className="confirmation-value">
                  {formatDate(slot.date)} · {tzInfo.businessTime}
                  {tzInfo.isDual && (
                    <span className="confirmation-tz-business">
                      {' '}hora {tzInfo.businessLabel}
                    </span>
                  )}
                </div>
                {tzInfo.isDual && (
                  <div className="confirmation-detail confirmation-tz-client">
                    En tu hora local: <strong>{tzInfo.clientTime}</strong>
                    {tzInfo.dayDiff !== 0 && (
                      <span>
                        {' '}
                        {tzInfo.dayDiff > 0 ? '(día siguiente)' : '(día anterior)'}
                      </span>
                    )}
                  </div>
                )}
              </div>
            </div>
          );
        })()}

        {/* Profesional */}
        <div className="confirmation-item">
          <div className="confirmation-icon"></div>
          <div className="confirmation-content">
            <div className="confirmation-label">Profesional</div>
            <div className="confirmation-value">
              {professional 
                ? professional.fullName 
                : 'Asignación automática (optimiza disponibilidad)'}
            </div>
            {assignedData?.professional && !professional && (
              <div className="confirmation-detail">
                Asignado: {assignedData.professional.fullName}
              </div>
            )}
          </div>
        </div>

        {/* Sala (solo si ya fue asignada) */}
        {assignedData?.room && (
          <div className="confirmation-item">
            <div className="confirmation-icon"></div>
            <div className="confirmation-content">
              <div className="confirmation-label">Sala</div>
              <div className="confirmation-value">{assignedData.room.name}</div>
              <div className="confirmation-detail text-muted">
                Asignada por el sistema
              </div>
            </div>
          </div>
        )}
      </div>

      {/* ── Selector de familiar (solo si el usuario tiene dependientes activos) ── */}
      {isAuthenticated && dependents.length > 0 && (
        <div className="booking-for-selector">
          <label className="booking-for-selector__label">
             ¿Para quién es el turno?
          </label>
          <select
            className="booking-for-selector__select"
            value={bookedForFamilyMemberId || ''}
            onChange={(e) =>
              setBookedForFamilyMemberId(e.target.value ? Number(e.target.value) : null)
            }
          >
            <option value="">Para mí</option>
            {dependents.map((m) => (
              <option key={m.id} value={m.id}>
                {m.fullName}{m.hasLinkedAccount ? ' (Familiar con cuenta VINDA)' : ' (Familiar sin cuenta VINDA)'}
              </option>
            ))}
          </select>
          {bookedForFamilyMemberId && (
            <small className="booking-for-selector__hint">
              Las penalizaciones por cancelaciones tardías se registrarán al familiar, no a vos.
            </small>
          )}
        </div>
      )}

      {/* Link de sesión virtual — solo visible cuando la sucursal es virtual.
          En este punto (pre-confirmación) el turno aún no fue creado, mostramos
          branch.meetingUrl como anticipación. Si el link no está cargado → empty state.
          [UX-LOCK] Posición: ANTES de botones para que el cliente vea el link antes de confirmar. */}
      {branch?.isVirtual && (
        <VirtualSessionCard url={branch.meetingUrl || null} />
      )}

      {/* Recurring booking panel ELIMINADO 2026-05-29 (CEO directive) — feature "Reservar una serie"
          no es V1.0 Laura. Si V1.1 lo reintroduce: re-importar RecurringBookingPanel y restaurar
          el bloque + el callback onConfirm que pasaba recurringBookingId/seriesAppointmentIds. */}

      {/* Políticas */}
      <div className="confirmation-policies">
        <div className="policy-icon">ℹ</div>
        <p className="policy-text">
          Consultá la política de cancelación del estudio.
        </p>
      </div>

      {/* Botones */}
      <div className="confirmation-actions">
        <button 
          className="btn-secondary"
          onClick={onBack}
          disabled={confirming}
        >
          Volver
        </button>
        <button 
          className="btn-primary"
          onClick={handleConfirm}
          disabled={confirming}
          data-testid="btn-confirmar"
        >
          {confirming ? 'Confirmando...' : 'Confirmar turno'}
        </button>
      </div>
    </div>
  );
};

export default BookingConfirmation;

