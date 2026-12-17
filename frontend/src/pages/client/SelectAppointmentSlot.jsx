import React, { useState, useEffect, useMemo, useCallback } from 'react';
import { format, addDays } from 'date-fns';
import { useParams, useNavigate, useLocation } from 'react-router-dom';
import { ClientAPI } from '../../services/api/clientAPI';
import { publicCompaniesAPI } from '../../services/api/publicCompaniesAPI';
import { canPayWithCredits, getMyPackagesByCompany } from '../../services/api/clientCreditAPI';
import Calendar from '../../components/calendar/Calendar';
import Button from '../../components/ui/Button';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import { parseToUTC } from '../../utils/dateUtils';
import { handleAppointmentError } from '../../utils/errors/AppointmentErrors';
import { useFamilyContext } from '../../state/FamilyContext';
import { useAuth } from '../../state/AuthContext';
import { getOrCreateChatRoom } from '../../services/api/chatAPI';
import JoinWaitlistModal from '../../components/waitlist/JoinWaitlistModal';
import { enroll as enrollFixedClass } from '../../services/api/clientFixedClassAPI';
import { createPreference } from '../../services/api/paymentAPI';
import { Calendar as CalendarIcon, ClipboardList, MessageSquare, Zap, CheckCircle } from 'lucide-react';
import { formatLocalDateKey } from '../../components/calendar/utils/dateHelpers';
import logger from '../../utils/logger';
import './SelectAppointmentSlot.css';

const SelectAppointmentSlot = () => {
  const { companyId, branchId, roomId } = useParams();
  const navigate = useNavigate();
  const location = useLocation();
  const { isAuthenticated } = useAuth();
  const { familyMembers, loadFamilyMembers } = useFamilyContext();
  const rebookFrom = location.state?.rebookFrom || null; // I-15 Repetir turno
  const [company, setCompany] = useState(location.state?.company || null);
  const [room, setRoom] = useState(location.state?.room || null);
  const [branch, setBranch] = useState(location.state?.branch || null);
  const [availableSlots, setAvailableSlots] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadingSlots, setLoadingSlots] = useState(false);
  const [selectedSlot, setSelectedSlot] = useState(null);
  const [selectedDate, setSelectedDate] = useState(new Date().toISOString().split('T')[0]);
  const [selectedProfessional, setSelectedProfessional] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [bookedForFamilyMemberId, setBookedForFamilyMemberId] = useState(null);
  const [showWaitlistModal, setShowWaitlistModal] = useState(false);
  const [waitlistService, setWaitlistService] = useState(null);
  const [waitlistServiceId, setWaitlistServiceId] = useState('');
  const [paymentMethod, setPaymentMethod] = useState('STANDARD');
  const [canUseCredits, setCanUseCredits] = useState(false);
  const [loadingCreditsCheck, setLoadingCreditsCheck] = useState(false);
  const [enrollingFixedClass, setEnrollingFixedClass] = useState(false);
  /** Duración real de slot en minutos (leída de la primera respuesta del API, fallback 45). */
  const [resolvedSlotMinutes, setResolvedSlotMinutes] = useState(null);
  /** Config de turno de última hora (desde room availability). */
  const [roomEmergencyConfig, setRoomEmergencyConfig] = useState(null);
  const [isEmergencySlot, setIsEmergencySlot] = useState(false);
  /** Si es true, el usuario debe ver el aviso de última hora y pulsar "Entendido, continuar" antes de confirmar. */
  const [showEmergencyConfirm, setShowEmergencyConfirm] = useState(false);
  /** yyyy-MM-dd → { type, name } feriados / cierres empresa (calendar-info público) */
  const [blockedCalendarInfo, setBlockedCalendarInfo] = useState(null);
  /** Turno recién reservado que requiere pago de seña — muestra panel de pago */
  const [bookedAppointmentForDeposit, setBookedAppointmentForDeposit] = useState(null);
  const [payingDeposit, setPayingDeposit] = useState(false);
  // QW-5: booking success screen with loyalty/credits widget
  const [bookingSuccess, setBookingSuccess] = useState(null); // { appointmentId, serviceName }
  const [myCreditsPackages, setMyCreditsPackages] = useState([]);

  const loadBlockedCalendarInfo = useCallback(async () => {
    if (!companyId) return;
    try {
      const startStr = format(new Date(), 'yyyy-MM-dd');
      const endStr = format(addDays(new Date(), 180), 'yyyy-MM-dd');
      const data = await publicCompaniesAPI.getCalendarInfo(companyId, startStr, endStr);
      setBlockedCalendarInfo(data && typeof data === 'object' ? data : null);
    } catch {
      setBlockedCalendarInfo(null);
    }
  }, [companyId]);

  useEffect(() => {
    loadCompanyData();
    if (isAuthenticated) loadFamilyMembers();
  }, [companyId, branchId, roomId]);

  useEffect(() => {
    loadBlockedCalendarInfo();
  }, [loadBlockedCalendarInfo]);

  useEffect(() => {
    if (companyId && branchId && roomId && selectedDate) {
      loadAvailableSlots();
    }
  }, [companyId, branchId, roomId, selectedDate]);

  const loadCompanyData = async () => {
    try {
      setLoading(true);
      if (!company) {
        const data = await publicCompaniesAPI.getById(companyId);
        setCompany(data);
        
        // Encontrar la sucursal y sala específica
        const foundBranch = data.branches?.find(b => b.id === parseInt(branchId));
        if (foundBranch) {
          setBranch(foundBranch);
          const foundRoom = foundBranch.rooms?.find(r => r.id === parseInt(roomId));
          if (foundRoom) {
            setRoom(foundRoom);
          }
        }
      }
    } catch (err) {
      logger.error('Error cargando datos de empresa', err);
      showToast('Error al cargar información de la empresa', 'error');
      navigate('/companies');
    } finally {
      setLoading(false);
    }
  };

  const loadAvailableSlots = async () => {
    if (!companyId || !branchId || !roomId || !selectedDate) return;
    
    try {
      setLoadingSlots(true);
      // BOOK-01: Use resolved slot minutes from previous API response, or fall back to 45.
      // The API returns the actual slotMinutes used — we capture it for subsequent calls.
      const slotMinutes = resolvedSlotMinutes || 45;
      const data = await publicCompaniesAPI.getRoomAvailability(
        companyId,
        branchId,
        roomId,
        selectedDate,
        slotMinutes
      );
      // Capture actual slotMinutes returned by the API for future calls (non-45 minute businesses)
      if (data.slotMinutes && data.slotMinutes !== resolvedSlotMinutes) {
        setResolvedSlotMinutes(data.slotMinutes);
      }
      setAvailableSlots(data.slots || []);
      setRoomEmergencyConfig({
        allowEmergencyBooking: data.allowEmergencyBooking ?? false,
        emergencySurcharge: data.emergencySurcharge ?? null,
        emergencyAutoApprove: data.emergencyAutoApprove ?? false,
        minHoursBeforeCancel: data.minHoursBeforeCancel ?? null,
      });
    } catch (error) {
      logger.error('Error cargando horarios disponibles', error);
      setAvailableSlots([]);
      showToast('Error al cargar horarios disponibles', 'error');
    } finally {
      setLoadingSlots(false);
    }
  };

  // En modo rebook, filtrar slots por el mismo servicio (I-15)
  const slotsForCalendar = useMemo(() => {
    if (!Array.isArray(availableSlots) || availableSlots.length === 0) return [];
    if (rebookFrom?.serviceId) {
      return availableSlots.filter((s) => Number(s.serviceId) === Number(rebookFrom.serviceId));
    }
    return availableSlots;
  }, [availableSlots, rebookFrom?.serviceId]);

  // Convertir slots disponibles a availability para el calendario
  const availability = useMemo(() => {
    if (!selectedDate || slotsForCalendar.length === 0) return [];

    const date = new Date(selectedDate);
    const weekday = date.getDay() === 0 ? 7 : date.getDay();

    return slotsForCalendar.map((slot) => {
      const startTime = new Date(slot.startAt).toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit', hour12: false });
      const endTime = new Date(slot.endAt).toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit', hour12: false });
      
      return {
        weekday: weekday,
        startTime: startTime,
        endTime: endTime,
      };
    });
  }, [slotsForCalendar, selectedDate]);

  /** Determina si el slot es de última hora según config de la empresa. */
  const checkEmergency = (slot, config) => {
    if (!config?.allowEmergencyBooking || config.minHoursBeforeCancel == null) return false;
    if (!slot?.date || !slot?.startTime) return false;
    const startAt = new Date(slot.date + 'T' + slot.startTime + ':00');
    const now = new Date();
    const diffHours = (startAt - now) / (1000 * 60 * 60);
    return diffHours < config.minHoursBeforeCancel;
  };

  // Manejar creación de evento (selección de slot)
  const handleEventCreate = (startAt, endAt) => {
    const dateStr = formatLocalDateKey(startAt);
    const dayBlock = dateStr && blockedCalendarInfo ? blockedCalendarInfo[dateStr] : null;
    if (dayBlock?.type === 'holiday') {
      showToast(
        `Esta empresa no atiende este día (feriado)${dayBlock.name ? `: ${dayBlock.name}` : ''}`,
        'warning'
      );
      return;
    }
    if (dayBlock?.type === 'company_closure') {
      showToast('Esta empresa no atiende este día', 'warning');
      return;
    }
    const startTime = startAt.toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit', hour12: false });
    const endTime = endAt.toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit', hour12: false });
    
    // Buscar el slot: en rebook priorizar mismo servicio (I-15)
    const slot = availableSlots.find((s) => {
      const slotStart = new Date(s.startAt).toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit', hour12: false });
      const slotEnd = new Date(s.endAt).toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit', hour12: false });
      const timeMatch = slotStart === startTime && slotEnd === endTime;
      if (rebookFrom?.serviceId) return timeMatch && Number(s.serviceId) === Number(rebookFrom.serviceId);
      return timeMatch;
    });
    
    const slotSummary = {
      date: dateStr,
      startTime: startTime,
      endTime: endTime,
      serviceId: slot?.serviceId || null,
      serviceName: slot?.serviceName || null,
      professionals: slot?.availableProfessionals || [],
    };
    setSelectedDate(dateStr);
    setSelectedSlot(slotSummary);

    const emergency = checkEmergency(slotSummary, roomEmergencyConfig);
    setIsEmergencySlot(emergency);
    if (emergency) {
      if (!roomEmergencyConfig?.allowEmergencyBooking) {
        showToast('Esta empresa no acepta reservas de última hora (muy poco tiempo de anticipación)', 'error');
        setSelectedSlot(null);
        setSelectedProfessional(null);
        return;
      }
      setShowEmergencyConfirm(true);
    } else {
      setShowEmergencyConfirm(false);
    }
    
    const reqProf = (company?.minProfessionalsRequired ?? 1) > 0;
    // I-15: en rebook pre-seleccionar el mismo profesional si está en el slot
    if (reqProf && slot?.availableProfessionals?.length) {
      const preferredId = rebookFrom?.professionalId ? Number(rebookFrom.professionalId) : null;
      const hasPreferred = preferredId && slot.availableProfessionals.some((p) => Number(p.id) === preferredId);
      setSelectedProfessional(hasPreferred ? preferredId : (slot.availableProfessionals.length === 1 ? slot.availableProfessionals[0].id : null));
    } else {
      setSelectedProfessional(null);
    }
  };

  // Manejar cambio de fecha
  const handleDateChange = (startDate) => {
    const dateStr = formatLocalDateKey(startDate);
    if (dateStr && dateStr !== selectedDate) {
      setSelectedDate(dateStr);
    }
  };

  // ¿La empresa requiere profesional? (0 = alquiler de espacios)
  const requiresProfessional = useMemo(
    () => (company?.minProfessionalsRequired ?? 1) > 0,
    [company?.minProfessionalsRequired]
  );

  // Modos de reserva permitidos para el slot/profesional seleccionado (ScheduleSet del backend)
  const allowedBookingModes = useMemo(() => {
    const profs = selectedSlot?.professionals || [];
    if (profs.length === 0) return { allowNormal: true, allowMembership: false, allowFixedClass: false, fixedClassOffer: null };
    const selected = selectedProfessional != null
      ? profs.find((p) => Number(p.id) === Number(selectedProfessional))
      : profs.length === 1 ? profs[0] : null;
    if (selected) {
      const allowFixedClass = selected.allowFixedClass === true && selected.scheduleSetId != null;
      return {
        allowNormal: selected.allowNormalBooking !== false,
        allowMembership: selected.allowMembership === true,
        allowFixedClass,
        fixedClassOffer: allowFixedClass ? {
          scheduleSetId: selected.scheduleSetId,
          fixedClassMonthlyPrice: selected.fixedClassMonthlyPrice,
          fixedClassCurrency: selected.fixedClassCurrency || 'ARS',
        } : null,
      };
    }
    const anyFixed = profs.find((p) => p.allowFixedClass === true && p.scheduleSetId != null);
    return {
      allowNormal: profs.some((p) => p.allowNormalBooking !== false),
      allowMembership: profs.some((p) => p.allowMembership === true),
      allowFixedClass: !!anyFixed,
      fixedClassOffer: anyFixed ? {
        scheduleSetId: anyFixed.scheduleSetId,
        fixedClassMonthlyPrice: anyFixed.fixedClassMonthlyPrice,
        fixedClassCurrency: anyFixed.fixedClassCurrency || 'ARS',
      } : null,
    };
  }, [selectedSlot?.professionals, selectedProfessional]);

  // Si hay slot y empresa, verificar si el cliente puede pagar con créditos
  useEffect(() => {
    if (!selectedSlot?.serviceId || !companyId || !isAuthenticated) {
      setCanUseCredits(false);
      setPaymentMethod('STANDARD');
      return;
    }
    let cancelled = false;
    setLoadingCreditsCheck(true);
    canPayWithCredits(companyId, selectedSlot.serviceId)
      .then((data) => {
        if (!cancelled) setCanUseCredits(data === true);
        if (!cancelled && data !== true) setPaymentMethod('STANDARD');
      })
      .catch(() => { if (!cancelled) setCanUseCredits(false); })
      .finally(() => { if (!cancelled) setLoadingCreditsCheck(false); });
    return () => { cancelled = true; };
  }, [selectedSlot?.serviceId, companyId, isAuthenticated]);

  // Si elegiste créditos pero este horario no acepta membresía, volver a pago normal
  useEffect(() => {
    if (paymentMethod === 'CREDIT' && !allowedBookingModes.allowMembership) setPaymentMethod('STANDARD');
  }, [allowedBookingModes.allowMembership]);

  // Inscribirse a la clase fija (desde este slot)
  const handleEnrollFixedClass = async () => {
    const offer = allowedBookingModes.fixedClassOffer;
    if (!offer?.scheduleSetId || !isAuthenticated) {
      showToast('Seleccioná un horario e iniciá sesión para inscribirte a la clase fija', 'error');
      return;
    }
    setEnrollingFixedClass(true);
    try {
      await enrollFixedClass({ scheduleSetId: offer.scheduleSetId, autoRenew: false, isTrial: false });
      showToast('Te inscribiste a la clase fija. Revisá "Mis Clases" para ver el detalle.', 'success');
      navigate('/client/fixed-classes');
    } catch (err) {
      const msg = err?.response?.data?.message || err?.message || 'No se pudo completar la inscripción';
      showToast(msg, 'error');
    } finally {
      setEnrollingFixedClass(false);
    }
  };

  // Confirmar reserva de turno
  const handleConfirmAppointment = async () => {
    if (!selectedSlot) return;
    
    if (requiresProfessional && !selectedProfessional) {
      showToast('Por favor, seleccioná un profesional', 'error');
      return;
    }

    try {
      setSubmitting(true);

      const [hours, minutes] = selectedSlot.startTime.split(':');
      const timeFormatted = `${hours.padStart(2, '0')}:${minutes.padStart(2, '0')}`;

      const appointment = await ClientAPI.bookAppointmentBySlot({
        serviceId: selectedSlot.serviceId,
        branchId: parseInt(branchId),
        professionalId: requiresProfessional ? selectedProfessional : null,
        date: selectedSlot.date,
        time: timeFormatted,
        ...(bookedForFamilyMemberId && { bookedForFamilyMemberId }),
        paymentMethod: canUseCredits && paymentMethod === 'CREDIT' ? 'CREDIT' : 'STANDARD',
      });

      // Si el servicio requiere seña, mostrar panel de pago en lugar de navegar
      const bookedService = company?.services?.find(
        (s) => Number(s.id) === Number(selectedSlot.serviceId)
      );
      if (bookedService?.depositRequired) {
        setBookedAppointmentForDeposit({ appointment, service: bookedService });
        return;
      }

      // QW-5: show success screen with loyalty widget before navigating
      const serviceName = company?.services?.find(
        (s) => Number(s.id) === Number(selectedSlot.serviceId)
      )?.name || selectedSlot?.serviceName || 'tu servicio';
      setBookingSuccess({ appointmentId: appointment.id, serviceName });
      // Load credits in background to show in widget
      if (isAuthenticated && companyId) {
        getMyPackagesByCompany(companyId)
          .then((pkgs) => setMyCreditsPackages(Array.isArray(pkgs) ? pkgs : []))
          .catch(() => setMyCreditsPackages([]));
      }
    } catch (error) {
      handleAppointmentError(error, showToast, {
        logError: true,
        showToastOnError: true,
      });
    } finally {
      setSubmitting(false);
    }
  };

  const handlePayDeposit = async () => {
    if (!bookedAppointmentForDeposit?.appointment) return;
    try {
      setPayingDeposit(true);
      const preference = await createPreference(
        bookedAppointmentForDeposit.appointment.id,
        parseInt(companyId)
      );
      // MP M-04: Backend resolves sandbox vs prod in checkoutUrl — never pick sandboxInitPoint on the client
      // (audit T16). Using sandboxInitPoint first would force sandbox even in production.
      const payUrl = preference.checkoutUrl || preference.initPoint;
      if (!payUrl) throw new Error('No se recibió la URL de pago de MercadoPago.');
      window.location.href = payUrl;
    } catch (error) {
      logger.error('[SelectAppointmentSlot] Error creating MP preference', error);
      showToast(error.message || 'Error al iniciar el pago. Podés pagarlo desde "Mis turnos".', 'error');
      setPayingDeposit(false);
    }
  };

  const handleSkipDeposit = () => {
    showToast('Turno reservado. Podés pagar la seña desde "Mis turnos".', 'success');
    navigate('/client/appointments');
  };

  // QW-5: Booking success screen
  if (bookingSuccess) {
    const totalCredits = myCreditsPackages.reduce((sum, pkg) => sum + (pkg.remainingCredits || 0), 0);
    return (
      <div className="sas-page sas-page--narrow">
        <div className="sas-success-icon">
          <CheckCircle size={40} color="var(--color-success)" />
        </div>

        <h1 className="sas-success__title">Turno confirmado</h1>
        <p className="sas-success__subtitle">
          <strong className="sas-success__strong">{bookingSuccess.serviceName}</strong> reservado exitosamente.
          Revisá tu email para los detalles.
        </p>

        {/* QW-5: Loyalty/credits widget */}
        {myCreditsPackages.length > 0 && (
          <div className="sas-credits-widget">
            <div className="sas-credits-widget__title">Tus créditos en este negocio</div>
            {myCreditsPackages.map((pkg) => (
              <div key={pkg.id} className="sas-credits-widget__row">
                <span>{pkg.packageName || 'Paquete'}</span>
                <span><strong>{pkg.remainingCredits ?? '—'} créditos</strong></span>
              </div>
            ))}
            {totalCredits > 0 && (
              <div className="sas-credits-widget__total">
                Total disponible: {totalCredits} crédito{totalCredits !== 1 ? 's' : ''}
              </div>
            )}
          </div>
        )}

        <div className="sas-success__actions">
          <Button variant="secondary" onClick={() => navigate(`/companies/${companyId}`)}>
            Ver más turnos
          </Button>
          <Button variant="primary" onClick={() => navigate('/client/agenda')}>
            Ver mi agenda
          </Button>
        </div>
      </div>
    );
  }

  if (loading) {
    return (
      <div className="sas-page">
        <LoadingSpinnerBlock minHeight="280px" />
      </div>
    );
  }

  if (!company || !room) {
    return (
      <div className="sas-page">
        <Button variant="secondary" onClick={() => navigate('/companies')}>
          ← Volver a Empresas
        </Button>
      </div>
    );
  }

  // Panel de pago de seña (post-booking, cuando el servicio requiere depósito)
  if (bookedAppointmentForDeposit) {
    const { appointment: bookedAppointment, service: depositService } = bookedAppointmentForDeposit;
    // R-46 / LF-1 PERCENT: misma lógica que BookingConfirmation.jsx.
    // depositMode=PERCENT → calcular Math.round(price * pct / 100); NO caer al precio total.
    // depositMode=FIXED (o undefined) → leer depositAmount directamente.
    // Si faltan datos → null → bloque seña oculto (nunca mostrar precio total como seña).
    let depositAmountRaw = null;
    if (depositService.depositMode === 'PERCENT') {
      const price = depositService.price ? Number(depositService.price) : null;
      const pct   = depositService.depositPercent ? Number(depositService.depositPercent) : null;
      if (price !== null && pct !== null) {
        // HALF_UP en JS: Math.round es HALF_UP para .5 positivos — equivalente a BigDecimal HALF_UP del backend
        depositAmountRaw = Math.round((price * pct) / 100);
      }
    } else {
      // FIXED mode (o null/undefined depositMode): leer depositAmount directamente
      depositAmountRaw = depositService.depositAmount ? Number(depositService.depositAmount) : null;
    }
    const depositAmount = depositAmountRaw !== null
      ? depositAmountRaw.toLocaleString('es-AR', { minimumFractionDigits: 2 })
      : null;

    // F-01 hermano fix (2026-05-30) — Bug pattern análogo al F-01 BookingConfirmation v0.0.9
    // commit 34cd3c36. Este path se llega cuando el cliente reserva por flujo
    // /companies/:companyId/branches/:branchId/rooms/:roomId (sala directa) en lugar de
    // BranchBookingModal. Antes mostraba "¡Turno confirmado!" hardcoded aunque el backend
    // hubiera creado el appointment en status=PENDING+manualPendingConfirm=true (flujo Laura).
    // Riesgo: cliente paga seña convencido de turno firme, Andy podría rechazar/mover → reembolso.
    // M-14 §5.2 cross-file siblings fix.
    //
    // Detección dual: (1) appointment.manualPendingConfirm del response backend (autoritativo —
    // proviene de AppointmentResponseDTO con @JsonProperty), (2) fallback company.manualConfirmationRequired
    // por si el response omite el flag (defensive — null/undefined trata como false). Doble check
    // robusto contra edge cases donde el backend no propaga el flag.
    const isManualPending = bookedAppointment?.manualPendingConfirm === true
      || company?.manualConfirmationRequired === true;
    // R-46 hidden coupling: leer coordinatorName/Whatsapp del APPOINTMENT, no del company.
    // CompanyPublicDTO (security R1, ver CompanyPublicDTO.java:111) NO expone coordinatorWhatsapp
    // — el campo está reservado en backend como dato interno operativo. AppointmentResponseDTO SÍ
    // los populated en el flujo PENDING manual (AppointmentServiceImpl.java:667 line comment).
    // Esto es MEJOR fuente que la del hermano BookingConfirmation.jsx (que lee de company y nunca
    // renderiza el bloque coordinador en prod). Si en V1.1 alguien expande CompanyPublicDTO con
    // coordinatorName, este código sigue funcionando — appointment es preferido por ser per-booking.
    const coordinatorName = bookedAppointment?.coordinatorName || null;
    const coordinatorWhatsapp = bookedAppointment?.coordinatorWhatsapp || null;

    return (
      <div className="sas-page">
        <div
          className={`sas-deposit ${isManualPending ? 'sas-deposit--pending' : ''}`}
          data-testid="deposit-step"
        >
          {/* Icono variant: reloj/clock warning para PENDING manual, emoji genérico para CONFIRMED.
              Class CSS bifurca el visual sin alterar el espacio reservado al ícono. */}
          <div
            className={isManualPending ? 'sas-deposit-pending-icon' : 'sas-deposit__emoji'}
            aria-hidden="true"
          ></div>

          {/* [UX-LOCK] Título y descripción bifurcados por isManualPending — decisión PO 2026-05-29
              (CEO F-01 original) extendida a este hermano 2026-05-30 vía M-14 §5.2.
              PENDING: "Recibimos tu solicitud" (proceso humano en curso, NO rechazo connotativo).
              CONFIRMED: "¡Turno confirmado!" (legacy ok, backward compat para empresas existentes).
              Copy explica: turno EN ESPERA + seña es ADELANTO opcional, no garantía. */}
          <h2 className="sas-deposit__title">
            {isManualPending ? 'Recibimos tu solicitud de turno' : '¡Turno confirmado!'}
          </h2>
          <p className="sas-deposit__desc">
            {isManualPending
              ? 'Tu turno queda en espera mientras lo coordinamos. Si querés, podés adelantar la seña ahora — quedará como anticipo cuando confirmemos.'
              : 'Este servicio requiere el pago de una seña para garantizar tu reserva.'}
          </p>

          {/* Info coordinador — solo en flujo PENDING manual con coordinatorName configurado.
              Texto INFORMATIVO sin botón wa.me (mismo criterio que BookingSuccessTentative + el
              hermano BookingConfirmation: Andy inicia contacto, NO el cliente — CEO 2026-05-18).
              coordinatorWhatsapp opcional, se renderiza inline si está. */}
          {isManualPending && coordinatorName && (
            <div className="sas-deposit-coordinator" role="note" aria-label="Información del coordinador">
              <p className="sas-deposit-coordinator__text">
                {coordinatorName} se va a poner en contacto con vos para confirmar el turno.
                {coordinatorWhatsapp && (
                  <>
                    {' '}
                    <span className="sas-deposit-coordinator__wa">WhatsApp: {coordinatorWhatsapp}</span>
                  </>
                )}
              </p>
            </div>
          )}

          {depositAmount && (
            <div className="sas-deposit__amount-row">
              <span className="sas-deposit__amount-label">Seña a pagar</span>
              <span className="sas-deposit__amount-value">
                ${depositAmount} {depositService.currency || 'ARS'}
              </span>
            </div>
          )}
          <p className="sas-deposit__hint">
            {isManualPending
              ? 'Al pagar serás redirigido a MercadoPago. El cobro queda como anticipo — si por algún motivo no podemos confirmar el turno, te lo devolvemos.'
              : 'Al hacer clic en "Pagar seña" serás redirigido a MercadoPago para completar el pago de forma segura.'}
          </p>
          <div className="sas-deposit__actions">
            {/* Botón secundario: copy bifurcado. PENDING usa "Pagar cuando confirmen" (coordinación
                pendiente), CONFIRMED legacy usa "Pagar después". Misma acción onClick = skip flow. */}
            <Button variant="secondary" onClick={handleSkipDeposit} disabled={payingDeposit}>
              {isManualPending ? 'Pagar cuando confirmen' : 'Pagar después'}
            </Button>
            <Button onClick={handlePayDeposit} disabled={payingDeposit} data-testid="btn-pagar-sena">
              {payingDeposit
                ? 'Iniciando pago...'
                : isManualPending
                  ? `Adelantar seña${depositAmount ? ` de $${depositAmount}` : ''}`
                  : `Pagar seña${depositAmount ? ` de $${depositAmount}` : ''}`}
            </Button>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="sas-page">
      <Button
        variant="secondary"
        onClick={() => navigate(`/companies/${companyId}`)}
        className="sas-back-btn"
      >
        ← Volver a {company.name}
      </Button>

      <div className="sas-header">
        <h1 className="sas-title">Reservar Turno en {room.name}</h1>
        <p className="sas-subtitle">
          {company.name} - {branch?.name || 'Sucursal'}
        </p>
        {rebookFrom ? (
          <p className="sas-rebook-badge">
             Repetir turno: {rebookFrom.serviceName}
            {rebookFrom.professionalName ? ` con ${rebookFrom.professionalName}` : ''}
          </p>
        ) : (
          <p className="sas-subtitle">
            Seleccioná un horario disponible para reservar tu turno
          </p>
        )}
        {blockedCalendarInfo?.[selectedDate]?.type === 'holiday' && (
          <p role="status" className="sas-holiday-notice sas-holiday-notice--holiday">
            Esta empresa no atiende este día (feriado)
            {blockedCalendarInfo[selectedDate].name ? `: ${blockedCalendarInfo[selectedDate].name}` : ''}
          </p>
        )}
        {blockedCalendarInfo?.[selectedDate]?.type === 'company_closure' && (
          <p role="status" className="sas-holiday-notice sas-holiday-notice--closure">
            Esta empresa no atiende este día
          </p>
        )}
      </div>

      {/* Scarcity cue */}
      {!loadingSlots && slotsForCalendar.length > 0 && (() => {
        const slotsToday = slotsForCalendar.filter(s => s.date === selectedDate);
        if (slotsToday.length > 0 && slotsToday.length <= 5) {
          return (
            <div className="sas-scarcity">
              <span></span>
              Solo {slotsToday.length} {slotsToday.length === 1 ? 'horario disponible' : 'horarios disponibles'} hoy
            </div>
          );
        }
        return null;
      })()}

      {loadingSlots ? (
        <div className="sas-loading-slots">
          <LoadingSpinnerBlock minHeight="220px" />
        </div>
      ) : slotsForCalendar.length === 0 ? (
        <div className="sas-empty">
          <div className="sas-empty__icon"><CalendarIcon className="vinda-icon" size={40} /></div>
          <h3 className="sas-empty__title">Sin turnos disponibles</h3>
          <p className="sas-empty__text">
            {rebookFrom
              ? `No hay horarios para ${rebookFrom.serviceName} en esta fecha. Probá otra semana.`
              : 'No encontramos horarios disponibles para esta semana. La empresa puede no haber configurado su agenda todavía.'}
          </p>
          <p className="sas-empty__hint">Intentá con otra semana o contactá a la empresa directamente.</p>
          {isAuthenticated && company?.services?.length > 0 && (
            <p className="sas-waitlist-hint">
              ¿Querés que te avisemos cuando haya turno?
            </p>
          )}
          {isAuthenticated && (
            <div className="sas-empty__actions">
              {company?.services?.length > 0 && (
                <>
                  {company.services.length > 1 && (
                    <div className="sas-waitlist-select-wrapper">
                      <label className="sas-empty__waitlist-label">Quiero esperar por</label>
                      <select
                        value={waitlistServiceId || company.services[0]?.id}
                        onChange={(e) => setWaitlistServiceId(e.target.value)}
                        className="sas-empty__waitlist-select"
                      >
                        {company.services.map((s) => (
                          <option key={s.id} value={s.id}>{s.name}</option>
                        ))}
                      </select>
                    </div>
                  )}
                  <button
                    onClick={() => {
                      const sid = waitlistServiceId || company.services[0]?.id;
                      const svc = company.services.find((s) => Number(s.id) === Number(sid));
                      if (svc) {
                        setWaitlistService({ id: svc.id, name: svc.name });
                        setShowWaitlistModal(true);
                      } else {
                        showToast('Elegí un servicio', 'warning');
                      }
                    }}
                    className="sas-btn-waitlist"
                  >
                    <ClipboardList className="vinda-icon" size={14} /> Anotarme en lista de espera
                  </button>
                </>
              )}
              {branchId && company?.chatEnabled !== false && (
                <button
                  onClick={async () => {
                    try {
                      const room = await getOrCreateChatRoom(branchId);
                      navigate('/chat', { state: { openRoomId: room.id } });
                    } catch (err) {
                      const status = err?.response?.status ?? err?.status;
                      if (status === 400) {
                        showToast('El chat no está disponible en esta empresa.', 'error');
                      } else {
                        showToast('No se pudo abrir el chat.', 'error');
                      }
                    }
                  }}
                  className="sas-btn-contact"
                >
                  <MessageSquare className="vinda-icon" size={14} /> Contactar empresa
                </button>
              )}
            </div>
          )}
        </div>
      ) : (
        <div className="sas-calendar-container">
          <Calendar
            events={[]}
            availability={availability}
            defaultView="week"
            containerHeight="100%"
            canCreate={true}
            canEdit={false}
            canDelete={false}
            canDragDrop={false}
            onEventCreate={handleEventCreate}
            onDateChange={handleDateChange}
            startDate={new Date(`${selectedDate}T12:00:00`)}
            blockedCalendarInfo={blockedCalendarInfo}
          />
        </div>
      )}

      {selectedSlot && (
        <div className="sas-slot-panel" data-testid="selected-slot-panel">
          <h3 className="sas-slot-panel__title">Turno Seleccionado</h3>
          <p className="sas-slot-info"><strong>Empresa:</strong> {company.name}</p>
          <p className="sas-slot-info"><strong>Sucursal:</strong> {branch?.name || 'N/A'}</p>
          <p className="sas-slot-info"><strong>Sala:</strong> {room.name}</p>
          <p className="sas-slot-info">
            <strong>Fecha:</strong> {new Date(selectedSlot.date).toLocaleDateString('es-AR', {
              weekday: 'long', year: 'numeric', month: 'long', day: 'numeric'
            })}
          </p>
          <p className="sas-slot-info">
            <strong>Horario:</strong> {selectedSlot.startTime} - {selectedSlot.endTime}
          </p>

          {isEmergencySlot && roomEmergencyConfig && (
            <div className="sas-emergency" data-testid="emergency-slot-notice">
              <div className="sas-emergency__title">
                <Zap className="vinda-icon" size={14} /> Turno de última hora
              </div>
              <p className="sas-emergency__text">
                Este horario está dentro del plazo mínimo de anticipación. Se aplicará la política de la empresa.
              </p>
              {roomEmergencyConfig.emergencySurcharge != null && Number(roomEmergencyConfig.emergencySurcharge) > 0 && (
                <p className="sas-emergency__text sas-emergency__text--bold">
                  Sobrecosto: +${Number(roomEmergencyConfig.emergencySurcharge).toLocaleString('es-AR', { minimumFractionDigits: 2 })}
                </p>
              )}
              {!roomEmergencyConfig.emergencyAutoApprove && (
                <p className="sas-emergency__text">
                  El turno quedará pendiente de aprobación por la empresa.
                </p>
              )}
              {showEmergencyConfirm ? (
                <Button onClick={() => setShowEmergencyConfirm(false)} data-testid="btn-entendido-ultima-hora">
                  Entendido, continuar
                </Button>
              ) : null}
            </div>
          )}

          {requiresProfessional ? (
            selectedSlot.professionals && selectedSlot.professionals.length > 0 ? (
              <div className="sas-prof-list">
                <p className="sas-prof-list__label">Seleccioná un profesional:</p>
                {selectedSlot.professionals.map((prof) => (
                  <div
                    key={prof.id}
                    data-testid={`professional-card-${prof.id}`}
                    className={`sas-prof-card ${selectedProfessional === prof.id ? 'sas-prof-card--selected' : ''}`}
                    onClick={() => setSelectedProfessional(prof.id)}
                  >
                    <div>
                      <p className="sas-prof-card__name">{prof.fullName}</p>
                      {prof.bio && <p className="sas-prof-card__bio">{prof.bio}</p>}
                    </div>
                  </div>
                ))}
              </div>
            ) : null
          ) : (
            <div className="sas-space-notice">
              <CheckCircle className="vinda-icon" size={14} /> Reserva de espacio — no se requiere profesional asignado.
            </div>
          )}

          {isAuthenticated && familyMembers.filter(
            (m) => m.status === 'DIRECT' || (m.status === 'ACCEPTED' && m.isDependent)
          ).length > 0 && (
            <div className="sas-family-section">
              <label className="sas-family-section__label">¿Para quién es el turno?</label>
              <select
                value={bookedForFamilyMemberId || ''}
                onChange={(e) => setBookedForFamilyMemberId(e.target.value ? Number(e.target.value) : null)}
                className="sas-select"
              >
                <option value="">Para mí</option>
                {familyMembers
                  .filter((m) => m.status === 'DIRECT' || (m.status === 'ACCEPTED' && m.isDependent))
                  .map((m) => (
                    <option key={m.id} value={m.id}>
                      {m.fullName}{m.hasLinkedAccount ? ' (Familiar con cuenta VINDA)' : ' (Familiar sin cuenta VINDA)'}
                    </option>
                  ))}
              </select>
              {bookedForFamilyMemberId && (
                <small className="sas-family-hint">
                  Los strikes por cancelaciones tardías se registrarán al familiar.
                </small>
              )}
            </div>
          )}

          {isAuthenticated && (allowedBookingModes.allowNormal || allowedBookingModes.allowMembership || loadingCreditsCheck) && (
            <div className="sas-payment-section" data-testid="payment-method-section">
              <label className="sas-payment-section__label">Forma de pago</label>
              {loadingCreditsCheck ? (
                <p className="sas-credits-loading">Verificando créditos...</p>
              ) : (
                <div className="sas-payment-options">
                  {allowedBookingModes.allowNormal && (
                    <label className="sas-radio-label">
                      <input type="radio" name="paymentMethod" value="STANDARD" checked={paymentMethod === 'STANDARD'} onChange={() => setPaymentMethod('STANDARD')} />
                      <span>Pago normal</span>
                    </label>
                  )}
                  {allowedBookingModes.allowMembership && canUseCredits && (
                    <label className="sas-radio-label">
                      <input type="radio" name="paymentMethod" value="CREDIT" checked={paymentMethod === 'CREDIT'} onChange={() => setPaymentMethod('CREDIT')} />
                      <span>Usar mis créditos</span>
                    </label>
                  )}
                </div>
              )}
            </div>
          )}

          {isAuthenticated && allowedBookingModes.allowFixedClass && allowedBookingModes.fixedClassOffer && (
            <div className="sas-fixed-class">
              <div className="sas-fixed-class__title">Clase fija</div>
              <p className="sas-fixed-class__desc">
                Inscribite a esta clase de forma mensual y asegurate el lugar en todas las sesiones.
              </p>
              <button
                type="button"
                onClick={handleEnrollFixedClass}
                disabled={enrollingFixedClass}
                className="sas-btn-enroll"
              >
                {enrollingFixedClass ? 'Inscribiendo...' : `Inscribirme a la clase fija (${allowedBookingModes.fixedClassOffer.fixedClassCurrency === 'ARS' ? '$' : ''}${Number(allowedBookingModes.fixedClassOffer.fixedClassMonthlyPrice ?? 0).toLocaleString('es-AR')}/mes)`}
              </button>
            </div>
          )}

          <div className="sas-slot-actions">
            <Button
              variant="secondary"
              onClick={() => {
                setSelectedSlot(null);
                setSelectedProfessional(null);
                setBookedForFamilyMemberId(null);
                setPaymentMethod('STANDARD');
                setShowEmergencyConfirm(false);
                setIsEmergencySlot(false);
              }}
              disabled={submitting}
            >
              Cancelar
            </Button>
            <Button
              onClick={handleConfirmAppointment}
              disabled={submitting || (requiresProfessional && !selectedProfessional) || showEmergencyConfirm}
              data-testid="btn-confirmar"
            >
              {submitting ? 'Reservando...' : 'Confirmar Reserva'}
            </Button>
          </div>
        </div>
      )}

      {showWaitlistModal && waitlistService && (
        <JoinWaitlistModal
          service={waitlistService}
          professionals={[]}
          currentAppointmentId={null}
          onClose={() => { setShowWaitlistModal(false); setWaitlistService(null); }}
          onSuccess={() => { setShowWaitlistModal(false); setWaitlistService(null); showToast('Podés ver tu lista de espera en "Listas de espera"', 'success'); }}
        />
      )}
    </div>
  );
};

export default SelectAppointmentSlot;
