import React, { useState, useEffect, useRef, useCallback, useMemo } from 'react';
import { useAuth } from '../../../state/AuthContext';
import { showToast } from '../../../utils/showToast';
import ServiceSelector from './ServiceSelector';
import AvailabilityView from './AvailabilityView';
import BookingConfirmation from './BookingConfirmation';
import ConflictModal from './ConflictModal';
import SlotOccupiedModal from './SlotOccupiedModal';
import ProfessionalStep from './ProfessionalStep';
import JoinWaitlistModal from '../../waitlist/JoinWaitlistModal';
import BookingFormStep from '../BookingFormStep';
import BookingWelcome from '../BookingWelcome/BookingWelcome';
import BookingSuccessTentative from '../BookingSuccessTentative/BookingSuccessTentative';
import './styles.css';

/**
 * Modal para sacar turno desde una tarjeta de Sucursal.
 *
 * BIFURCACIÓN STATE MACHINE (V1.0 Laura — 2026-05-22 D3):
 *
 * Si company.manualConfirmationRequired === false (default — empresas existentes):
 *   STEPS_NORMAL = [
 *     'SERVICE_SELECTOR',     // 0
 *     'BOOKING_FORM',         // 1 (LF-8 conditional — skips itself si no hay form)
 *     'AVAILABILITY',         // 2
 *     'EMERGENCY_CONFIRM',    // 3 (conditional — solo si isEmergencySlot)
 *     'BOOKING_CONFIRMATION', // 4
 *     'BOOKING_SUCCESS',      // 5 (status=CONFIRMED)
 *   ]
 *
 * Si company.manualConfirmationRequired === true (Laura y similares):
 *   STEPS_MANUAL = [
 *     'BOOKING_FORM',                // 0 — form PRIMERO (rutea servicios + profesionales)
 *     'BOOKING_WELCOME',             // 1 — speech del owner + lista de servicios
 *     'SERVICE_SELECTOR',            // 2 — filtrado por filteredServiceIds del routing
 *     'PROFESSIONAL_STEP',           // 3 — elegir prof o "cualquiera"
 *     'AVAILABILITY',                // 4
 *     'BOOKING_CONFIRMATION',        // 5
 *     'BOOKING_SUCCESS_TENTATIVE',   // 6 — status=PENDING + speech configurable + info Andy
 *   ]
 *
 * [UX-LOCK] La bifurcación es per-empresa por el flag manualConfirmationRequired
 *   (no hay opt-in cliente-side). Esto preserva el flujo actual de TODAS las empresas
 *   existentes sin tocar (backward compat invariant). Cambiar esto rompe los tests
 *   y la experiencia de las empresas con flujo automático. Ver M-14 contract-change-completeness
 *   — este IMPL ADICIONA flujo paralelo, NO reemplaza modelo viejo.
 *
 * R-46: uso STRING-based step types en lugar de numeric setStep(0-5). Razones:
 *   1. Debug — console.log(currentStepType) es legible vs "step=3".
 *   2. Extensibilidad — agregar/remover steps no rompe off-by-one en handlers.
 *   3. Bifurcación — dos arrays de tipos diferentes pueden coexistir sin colisión.
 *   Helper goToStep(stepType) busca el índice en ACTIVE_STEPS y avanza atómicamente.
 *
 * @param {Object} props
 * @param {boolean} props.isOpen
 * @param {Function} props.onClose
 * @param {Object} props.branch
 * @param {Object} props.company - Debe incluir .username + .manualConfirmationRequired + .bookingWelcomeMessage
 * @param {Function} props.onBookingComplete
 */
const BranchBookingModal = ({ isOpen, onClose, branch, company, onBookingComplete }) => {
  const { isAuthenticated, user } = useAuth();

  // V1.0 Laura: detectar bifurcación. company.manualConfirmationRequired viene del CompanyPublicDTO
  // (campo expuesto públicamente — EJE 19 backend). Defensive read: si el flag falta o no es
  // boolean estricto true, usamos flujo normal (fail-safe — nunca activar flujo Laura por error).
  const isManualConfirmFlow = company?.manualConfirmationRequired === true;

  // R-46: arrays de tipos de paso por flujo. Definidos como constantes dentro del componente
  // para que React no los considere "nuevos" en cada render (useMemo asegura referencia estable).
  const ACTIVE_STEPS = useMemo(() => {
    if (isManualConfirmFlow) {
      return [
        'BOOKING_FORM',                // 0 — form primero
        'BOOKING_WELCOME',             // 1 — bienvenida del owner
        'SERVICE_SELECTOR',            // 2 — filtrado por routing
        'PROFESSIONAL_STEP',           // 3 — elegir prof o "cualquiera"
        'AVAILABILITY',                // 4
        'BOOKING_CONFIRMATION',        // 5
        'BOOKING_SUCCESS_TENTATIVE',   // 6
      ];
    }
    return [
      'SERVICE_SELECTOR',     // 0
      'BOOKING_FORM',         // 1
      'AVAILABILITY',         // 2
      'EMERGENCY_CONFIRM',    // 3
      'BOOKING_CONFIRMATION', // 4
      'BOOKING_SUCCESS',      // 5
    ];
  }, [isManualConfirmFlow]);

  // Index numérico interno. currentStepType se deriva via ACTIVE_STEPS[stepIndex].
  // Mantiene compatibilidad con handlers legacy (handleSlotSelect llama setStep(3)) sin reescribir todo.
  const [stepIndex, setStepIndex] = useState(0);
  const currentStepType = ACTIVE_STEPS[stepIndex] || ACTIVE_STEPS[0];

  // R-46: helper para navegar por tipo de paso (debug-friendly). Si el step type no existe
  // en el array activo (caso: PROFESSIONAL_STEP en flujo normal), no avanza — fail-safe.
  const goToStepType = useCallback((stepType) => {
    const idx = ACTIVE_STEPS.indexOf(stepType);
    if (idx === -1) {
      // Caso defensivo: alguien pidió un step type que no existe en el flujo activo.
      // No avanzamos (mejor quedar en step actual que crashear). Log para debug.
      // eslint-disable-next-line no-console
      console.warn(`[BranchBookingModal] Step type "${stepType}" not in ACTIVE_STEPS`, ACTIVE_STEPS);
      return;
    }
    setStepIndex(idx);
  }, [ACTIVE_STEPS]);

  // Legacy setStep(N) — wraps setStepIndex para no romper handlers existentes.
  // En flujo normal, setStep(3) sigue siendo EMERGENCY_CONFIRM (mismo orden).
  // En flujo manual, los handlers que usan números directos NO se llaman (sus paths están bypassed).
  const setStep = setStepIndex;

  const [isEmergencySlot, setIsEmergencySlot] = useState(false);

  // Datos de selección
  const [selectedService, setSelectedService] = useState(null);
  const [selectedProfessionalId, setSelectedProfessionalId] = useState(null); // null = auto
  const [selectedSlot, setSelectedSlot] = useState(null);
  const [assignedRoom, setAssignedRoom] = useState(null);
  const [assignedProfessional, setAssignedProfessional] = useState(null);

  // Configuración de vista
  const [viewMode, setViewMode] = useState('list'); // 'list' | 'calendar'
  const [showMyAgenda, setShowMyAgenda] = useState(false);
  const [hideConflicts, setHideConflicts] = useState(true);

  // Estado de conflicto
  const [conflictData, setConflictData] = useState(null);
  const [showConflictModal, setShowConflictModal] = useState(false);

  // Estado de slot ocupado
  const [slotOccupiedData, setSlotOccupiedData] = useState(null);
  const [showSlotOccupiedModal, setShowSlotOccupiedModal] = useState(false);

  // LF-8: routing result from BookingFormStep — pre-filters slot picker + service + professional.
  // V1.0 Laura: ahora también lleva filteredServiceIds + filteredProfessionalIds (RoutingResultDTO extendido).
  const [formRoutingResult, setFormRoutingResult] = useState(null);
  const [confirmedAppointment, setConfirmedAppointment] = useState(null);

  // Focus trap ref
  const modalContentRef = useRef(null);
  const titleId = 'branch-booking-modal-title';

  // Focus trap: when modal opens, focus first interactive element
  useEffect(() => {
    if (isOpen && modalContentRef.current) {
      const focusable = modalContentRef.current.querySelectorAll(
        'button, [href], input, select, textarea, [tabindex]:not([tabindex="-1"])'
      );
      if (focusable.length > 0) focusable[0].focus();
    }
  }, [isOpen]);

  // Escape key + focus trap keydown handler
  const handleModalKeyDown = useCallback((e) => {
    if (e.key === 'Escape') {
      onClose();
      return;
    }
    if (e.key === 'Tab' && modalContentRef.current) {
      const focusable = Array.from(modalContentRef.current.querySelectorAll(
        'button:not([disabled]), [href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'
      ));
      if (focusable.length === 0) return;
      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      if (e.shiftKey) {
        if (document.activeElement === first) {
          e.preventDefault();
          last.focus();
        }
      } else {
        if (document.activeElement === last) {
          e.preventDefault();
          first.focus();
        }
      }
    }
  }, [onClose]);

  // Lista de espera (Fase 6A)
  const [showJoinWaitlistModal, setShowJoinWaitlistModal] = useState(false);
  const [waitlistPayload, setWaitlistPayload] = useState(null);

  // Reset al abrir/cerrar
  useEffect(() => {
    if (isOpen) {
      setStep(0);
      setIsEmergencySlot(false);
      setSelectedService(null);
      setSelectedProfessionalId(null);
      setSelectedSlot(null);
      setAssignedRoom(null);
      setAssignedProfessional(null);
      setViewMode('list');
      setShowMyAgenda(false);
      setHideConflicts(true);
      setFormRoutingResult(null);
      setConfirmedAppointment(null);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isOpen]);

  // ── Handlers normales (flujo backward-compat) ───────────────────────────────

  // Flujo normal: SERVICE → FORM → AVAILABILITY → ...
  const handleServiceSelect = (service) => {
    setSelectedService(service);
    if (isManualConfirmFlow) {
      // En flujo Laura, después del service viene PROFESSIONAL_STEP — PERO con auto-skips:
      // R-46: auto-skip a AVAILABILITY si NO tiene sentido mostrar el PROFESSIONAL_STEP
      // (caso 1: filteredProfessionalIds=null — no hay routing data, cliente puede elegir
      // profesional desde AvailabilityView via onProfessionalChange; mostrar pantalla intermedia
      // con solo "Primer turno disponible" = fricción innecesaria).
      // (caso 2: filteredProfessionalIds.length === 1 — única opción = sin elección real,
      // pre-seleccionamos silenciosamente).
      const filteredIds = formRoutingResult?.filteredProfessionalIds || null;
      if (filteredIds == null) {
        // Caso 1: no hay filtro → "primer turno disponible" implícito (selectedProfessionalId=null)
        setSelectedProfessionalId(null);
        goToStepType('AVAILABILITY');
        return;
      }
      if (filteredIds.length === 1) {
        // Caso 2: única opción → auto-select y skip
        setSelectedProfessionalId(filteredIds[0]);
        goToStepType('AVAILABILITY');
        return;
      }
      // Caso 3: 0 o ≥2 opciones → mostrar PROFESSIONAL_STEP (incluye empty state si 0).
      goToStepType('PROFESSIONAL_STEP');
    } else {
      // Flujo normal: form post-service (LF-8 puede auto-skip si no hay form)
      goToStepType('BOOKING_FORM');
    }
  };

  const handleChangeService = () => {
    if (isManualConfirmFlow) {
      // En flujo Laura, volver a SERVICE_SELECTOR (no a BOOKING_FORM, ya completado)
      goToStepType('SERVICE_SELECTOR');
    } else {
      goToStepType('SERVICE_SELECTOR');
    }
    setSelectedService(null);
    setSelectedProfessionalId(null);
    setSelectedSlot(null);
    // Solo reseteamos formRoutingResult en flujo normal — en flujo Laura el form ya pasó.
    if (!isManualConfirmFlow) setFormRoutingResult(null);
  };

  // LF-8: form completado — guarda routing result. Comportamiento bifurca según el flujo:
  // - Flujo normal: form fue post-service → siguiente paso es AVAILABILITY.
  // - Flujo Laura: form fue pre-service → siguiente paso es BOOKING_WELCOME.
  const handleFormComplete = useCallback((routingResult) => {
    setFormRoutingResult(routingResult || null);

    // Pre-select professional si el routing dió uno singular (backward compat LF-8 legacy)
    if (routingResult?.matched && routingResult.resolvedProfessionalId) {
      setSelectedProfessionalId(routingResult.resolvedProfessionalId);
    }

    if (isManualConfirmFlow) {
      goToStepType('BOOKING_WELCOME');
    } else {
      goToStepType('AVAILABILITY');
    }
  }, [isManualConfirmFlow, goToStepType]);

  // LF-8: no hay formulario activo o skipIfHasHistory aplicó.
  // - Flujo normal: avanza a AVAILABILITY (comportamiento original).
  // - Flujo Laura: avanza a BOOKING_WELCOME (igual destino que onComplete pero sin routing data).
  const handleFormSkip = useCallback(() => {
    if (isManualConfirmFlow) {
      goToStepType('BOOKING_WELCOME');
    } else {
      goToStepType('AVAILABILITY');
    }
  }, [isManualConfirmFlow, goToStepType]);

  // LF-8 fallback edge case: en flujo NORMAL si step=BOOKING_FORM se monta sin selectedService
  // o sin company.username, auto-skip al availability. En flujo LAURA esto NO aplica porque
  // BOOKING_FORM es el primer step (no requiere selectedService precondición).
  useEffect(() => {
    if (!isManualConfirmFlow && currentStepType === 'BOOKING_FORM' && selectedService && !company?.username) {
      handleFormSkip();
    }
    if (isManualConfirmFlow && currentStepType === 'BOOKING_FORM' && !company?.username) {
      // En flujo Laura, si no hay username, no podemos cargar el form → skip directo a welcome.
      handleFormSkip();
    }
  }, [currentStepType, selectedService, company?.username, handleFormSkip, isManualConfirmFlow]);

  const handleProfessionalChange = (professionalId) => {
    setSelectedProfessionalId(professionalId);
  };

  /** Determina si el slot es de última hora usando config de la empresa (slot tiene date/time, no startAt) */
  const checkEmergency = (slotArg, companyConfig) => {
    if (!companyConfig?.allowEmergencyBooking || companyConfig.minHoursBeforeCancel == null) return false;
    if (!slotArg?.date || !slotArg?.time) return false;
    const startAt = `${slotArg.date}T${slotArg.time}:00`;
    const now = new Date();
    const start = new Date(startAt);
    const diffHours = (start - now) / (1000 * 60 * 60);
    return diffHours < companyConfig.minHoursBeforeCancel;
  };

  const handleSlotSelect = (slot, hasConflict, conflictingEvent) => {
    if (hasConflict && !hideConflicts) {
      setConflictData({ slot, conflictingEvent });
      setShowConflictModal(true);
      return;
    }

    if (selectedProfessionalId === null && slot.availableProfessionals?.length > 0) {
      setAssignedProfessional(slot.availableProfessionals[0]);
    } else if (selectedProfessionalId != null) {
      const selectedProf = slot.availableProfessionals?.find(p => p.id === selectedProfessionalId);
      if (selectedProf) setAssignedProfessional(selectedProf);
    }

    setSelectedSlot(slot);
    const emergency = checkEmergency(slot, company);

    // R-46: en flujo Laura NO existe EMERGENCY_CONFIRM en ACTIVE_STEPS. Si hubiera
    // emergencySurcharge configurado en una empresa con manualConfirmFlow, lo ignoramos
    // (Andy resuelve manualmente). Para V1.0 Laura no aplica emergency booking — su flujo
    // es siempre "tentativo" hasta confirmación humana. Importante: setIsEmergencySlot(false)
    // explícito en flujo Laura para evitar que BookingConfirmation muestre el badge
    // "última hora" + sobrecargo (decisiones de empresas físicas, no aplican a Laura).
    if (isManualConfirmFlow) {
      setIsEmergencySlot(false);
      goToStepType('BOOKING_CONFIRMATION');
      return;
    }

    setIsEmergencySlot(emergency);
    if (emergency) {
      if (!company?.allowEmergencyBooking) {
        showToast('Esta empresa no acepta reservas de última hora (muy poco tiempo de anticipación)', 'error');
        return;
      }
      goToStepType('EMERGENCY_CONFIRM');
    } else {
      goToStepType('BOOKING_CONFIRMATION');
    }
  };

  const handleAcceptEmergency = () => {
    goToStepType('BOOKING_CONFIRMATION');
  };

  const handleConflictConfirm = () => {
    if (!conflictData?.slot) return; // guard: conflictData puede ser null por race condition
    const slot = conflictData.slot;
    if (selectedProfessionalId === null && slot.availableProfessionals?.length > 0) {
      setAssignedProfessional(slot.availableProfessionals[0]);
    } else if (selectedProfessionalId != null) {
      const selectedProf = slot.availableProfessionals?.find(p => p.id === selectedProfessionalId);
      if (selectedProf) setAssignedProfessional(selectedProf);
    }
    setSelectedSlot(slot);
    setShowConflictModal(false);
    setConflictData(null);
    const emergency = checkEmergency(slot, company);

    // R-46: mismo principio que handleSlotSelect — en flujo Laura, ignoramos
    // emergency booking (Andy resuelve manualmente). isEmergencySlot=false explícito
    // para evitar UI residual de empresas físicas.
    if (isManualConfirmFlow) {
      setIsEmergencySlot(false);
      goToStepType('BOOKING_CONFIRMATION');
      return;
    }

    setIsEmergencySlot(emergency);
    if (emergency && company?.allowEmergencyBooking) {
      goToStepType('EMERGENCY_CONFIRM');
    } else if (emergency && !company?.allowEmergencyBooking) {
      showToast('Esta empresa no acepta reservas de última hora (muy poco tiempo de anticipación)', 'error');
    } else {
      goToStepType('BOOKING_CONFIRMATION');
    }
  };

  const handleConflictCancel = () => {
    setShowConflictModal(false);
    setConflictData(null);
  };

  const handleBackToAvailability = () => {
    goToStepType('AVAILABILITY');
    setSelectedSlot(null);
  };

  const handleBookingComplete = (appointment) => {
    setAssignedRoom(appointment?.room);
    setAssignedProfessional(appointment?.professional);

    if (appointment?.status === 'EMERGENCY_PENDING') {
      showToast(' Solicitud de última hora enviada. El dueño debe aprobarla.', 'info');
      if (onBookingComplete) onBookingComplete(appointment);
      onClose();
      return;
    }

    // Non-MP: show success screen before closing.
    // V1.0 Laura: si manualPendingConfirm=true en el response, mostramos pantalla TENTATIVA.
    // Defensive: aunque el flujo sea manual, si el backend devuelve manualPendingConfirm=false
    // (caso edge: empresa cambió el flag mid-flight), mostramos success normal.
    setConfirmedAppointment(appointment);
    if (isManualConfirmFlow || appointment?.manualPendingConfirm === true) {
      goToStepType('BOOKING_SUCCESS_TENTATIVE');
    } else {
      goToStepType('BOOKING_SUCCESS');
    }
    if (onBookingComplete) onBookingComplete(appointment);
  };

  const handleSlotOccupied = (error) => {
    setSlotOccupiedData({
      message: error.message || 'Ese horario se ocupó recién.',
      alternatives: error.alternatives || []
    });
    setShowSlotOccupiedModal(true);
  };

  const handleAlternativeSelect = (alternativeSlot) => {
    setSelectedSlot(alternativeSlot);
    setShowSlotOccupiedModal(false);
    setSlotOccupiedData(null);
  };

  const handleBackFromSlotOccupied = () => {
    setShowSlotOccupiedModal(false);
    setSlotOccupiedData(null);
    goToStepType('AVAILABILITY');
  };

  // V1.0 Laura: handler para back desde ProfessionalStep al ServiceSelector
  const handleBackToServiceSelector = () => {
    goToStepType('SERVICE_SELECTOR');
    setSelectedProfessionalId(null);
  };

  // V1.0 Laura: handler para continue desde BookingWelcome al ServiceSelector
  const handleWelcomeContinue = () => {
    goToStepType('SERVICE_SELECTOR');
  };

  // V1.0 Laura: handler para selección en ProfessionalStep — avanza a AVAILABILITY
  const handleProfessionalStepSelect = (professionalId) => {
    setSelectedProfessionalId(professionalId);
    goToStepType('AVAILABILITY');
  };

  const handleClose = () => {
    onClose();
  };

  if (!isOpen) return null;

  // R-46: extraer filteredServiceIds y filteredProfessionalIds del routing result.
  // Solo aplican en flujo Laura — en flujo normal pasamos null (backward compat).
  const filteredServiceIds = isManualConfirmFlow
    ? (formRoutingResult?.filteredServiceIds ?? null)
    : null;
  const filteredProfessionalIds = isManualConfirmFlow
    ? (formRoutingResult?.filteredProfessionalIds ?? null)
    : null;

  return (
    <>
      <div className="branch-booking-modal-overlay" onClick={handleClose}>
        <div
          ref={modalContentRef}
          className="branch-booking-modal-content"
          role="dialog"
          aria-modal="true"
          aria-labelledby={titleId}
          onClick={(e) => e.stopPropagation()}
          onKeyDown={handleModalKeyDown}
        >
          {/* Header fijo */}
          <div className="branch-booking-modal-header">
            <div className="branch-booking-modal-header-text">
              <h2 id={titleId} className="branch-booking-modal-title">
                Sacar turno en {branch?.name || 'Sucursal'}
              </h2>
              <p className="branch-booking-modal-subtitle">
                {company?.name || 'Empresa'} · {branch?.address || branch?.city || 'Dirección'}
              </p>
            </div>
            <button
              className="branch-booking-modal-close"
              onClick={handleClose}
              aria-label="Cerrar"
            >

            </button>
          </div>

          {/* Body dinámico — render por currentStepType (string) en lugar de step (number).
              R-46: cada bloque tiene guard explícito de su step type — previene render
              accidental en transición de flujos (ej: SERVICE_SELECTOR en flujo Laura
              está en step 2, no step 0 — pero el conditional check por string es invariant). */}
          <div className="branch-booking-modal-body">
            {currentStepType === 'SERVICE_SELECTOR' && (
              // FIX-F-1 (CR-1 María 2026-05-22): ServiceSelector necesita company para
              // construir CTA wa.me en empty state cuando filteredServiceIds resulta en 0.
              // coordinatorWhatsapp NO está en CompanyPublicDTO (R1 SECURITY) — el wa.me
              // abre con el companyPhone público o se omite si no hay.
              <ServiceSelector
                branchId={branch?.id}
                onServiceSelect={handleServiceSelect}
                filteredServiceIds={filteredServiceIds}
                company={company}
              />
            )}

            {/* LF-8: Formulario condicional. En flujo NORMAL aparece como Step 1 (post-service);
                en flujo LAURA aparece como Step 0 (pre-service). El componente BookingFormStep
                es agnóstico al servicio seleccionado (recibe solo companyUsername). */}
            {currentStepType === 'BOOKING_FORM' && company?.username && (
              <BookingFormStep
                companyUsername={company.username}
                onComplete={handleFormComplete}
                onSkip={handleFormSkip}
              />
            )}

            {/* V1.0 Laura — pantalla de bienvenida con speech del owner.
                Aparece DESPUÉS del form filtro y ANTES del ServiceSelector. */}
            {currentStepType === 'BOOKING_WELCOME' && (
              <BookingWelcome
                company={company}
                onContinue={handleWelcomeContinue}
              />
            )}

            {/* V1.0 Laura — elegir profesional o "cualquiera".
                R-46: pasamos slot.availableProfessionals? NO — todavía no tenemos slot.
                En V1.0 mostramos solo "Primer turno disponible" si no hay datos de
                profesionales (degraded gracefully). En V1.1 podemos fetchear professionals
                desde branchAPI para enriquecer la UI con nombres reales filtrados. */}
            {currentStepType === 'PROFESSIONAL_STEP' && (
              // FIX-F-2 (CR-1 María 2026-05-22): company para CTA wa.me cuando
              // hasFilteredEmpty (routing devolvió IDs pero ninguno disponible).
              <ProfessionalStep
                filteredProfessionalIds={filteredProfessionalIds}
                professionals={[]}
                selectedProfessionalId={selectedProfessionalId}
                onSelect={handleProfessionalStepSelect}
                onBack={handleBackToServiceSelector}
                company={company}
              />
            )}

            {currentStepType === 'AVAILABILITY' && selectedService && (
              <AvailabilityView
                service={selectedService}
                branchId={branch?.id}
                companyId={company?.id}
                professionalId={selectedProfessionalId}
                viewMode={viewMode}
                showMyAgenda={showMyAgenda}
                hideConflicts={hideConflicts}
                onSlotSelect={handleSlotSelect}
                onChangeService={handleChangeService}
                onProfessionalChange={handleProfessionalChange}
                onViewModeChange={setViewMode}
                onShowMyAgendaChange={setShowMyAgenda}
                onHideConflictsChange={setHideConflicts}
                onOpenWaitlist={(svc, profs) => {
                  setWaitlistPayload({ service: svc, professionals: profs || [] });
                  setShowJoinWaitlistModal(true);
                }}
                emergencyConfig={company ? {
                  allowEmergencyBooking: company.allowEmergencyBooking,
                  minHoursBeforeCancel: company.minHoursBeforeCancel,
                  emergencySurcharge: company.emergencySurcharge,
                  emergencyAutoApprove: company.emergencyAutoApprove,
                } : null}
              />
            )}

            {currentStepType === 'EMERGENCY_CONFIRM' && selectedSlot && isEmergencySlot && company && (
              <div className="emergency-confirm-container">
                <div className="emergency-icon"></div>
                <h3 className="emergency-title">Turno de última hora</h3>
                <p className="emergency-description">
                  Este turno comienza en <strong>menos de {company.minHoursBeforeCancel}hs</strong>,
                  por lo que se considera una <strong>reserva de última hora</strong>.
                </p>
                {company.emergencySurcharge != null && Number(company.emergencySurcharge) > 0 && (
                  <div className="emergency-surcharge-box">
                    <span className="surcharge-label"> Sobrecosto de última hora:</span>
                    <span className="surcharge-value">
                      +${Number(company.emergencySurcharge).toLocaleString('es-AR', { minimumFractionDigits: 2 })}
                    </span>
                  </div>
                )}
                {!company.emergencyAutoApprove && (
                  <p className="emergency-pending-notice">
                     Tu reserva quedará en estado <strong>pendiente de aprobación</strong> hasta que el responsable la confirme.
                  </p>
                )}
                <div className="confirmation-actions">
                  <button type="button" className="btn-secondary" onClick={handleBackToAvailability}>
                    ← Elegir otro horario
                  </button>
                  <button type="button" className="btn-primary btn-confirm--emergency" onClick={handleAcceptEmergency}>
                     Entendido, continuar
                  </button>
                </div>
              </div>
            )}

            {currentStepType === 'BOOKING_CONFIRMATION' && selectedService && selectedSlot && (
              <BookingConfirmation
                service={selectedService}
                company={company}
                branch={branch}
                slot={selectedSlot}
                professional={assignedProfessional}
                onConfirm={handleBookingComplete}
                onBack={handleBackToAvailability}
                onSlotOccupied={handleSlotOccupied}
                isEmergencySlot={isEmergencySlot}
                emergencySurcharge={company?.emergencySurcharge ?? null}
                emergencyAutoApprove={company?.emergencyAutoApprove ?? null}
              />
            )}

            {/* Flujo NORMAL: success screen estándar (status=CONFIRMED) */}
            {currentStepType === 'BOOKING_SUCCESS' && confirmedAppointment && selectedService && selectedSlot && (
              <div className="bbm-success">
                <div className="bbm-success__emoji" aria-hidden="true"></div>
                <h3 className="bbm-success__title">¡Turno confirmado!</h3>
                <div className="bbm-success__detail-box">
                  <div className="bbm-success__detail-row">
                    <span className="bbm-success__detail-label">Servicio</span>
                    <span className="bbm-success__detail-value">{selectedService.name}</span>
                  </div>
                  <div className="bbm-success__detail-row">
                    <span className="bbm-success__detail-label">Fecha</span>
                    <span className="bbm-success__detail-value">
                      {new Date(selectedSlot.date).toLocaleDateString('es-AR', { weekday: 'long', day: 'numeric', month: 'long' })}
                    </span>
                  </div>
                  <div className="bbm-success__detail-row">
                    <span className="bbm-success__detail-label">Hora</span>
                    <span className="bbm-success__detail-value">{selectedSlot.time}</span>
                  </div>
                </div>
                <a href="/client/agenda" onClick={onClose} className="bbm-success__cta">
                  Ver mis turnos
                </a>
              </div>
            )}

            {/* V1.0 Laura: pantalla tentativa (status=PENDING + speech + info Andy).
                R-46: la decisión de mostrar TENTATIVA vs SUCCESS se hizo en handleBookingComplete
                arriba (chequea manualPendingConfirm del response O isManualConfirmFlow flag).
                Defensive: si confirmedAppointment es null pero llegamos acá, no rendereamos
                — BookingSuccessTentative tiene return null si !appointment, doble guard. */}
            {currentStepType === 'BOOKING_SUCCESS_TENTATIVE' && confirmedAppointment && (
              <BookingSuccessTentative
                appointment={{
                  // Enriquecemos el appointment con datos del servicio/slot por si el response del
                  // backend no los incluye textualmente (defensive — algunos endpoints solo devuelven IDs).
                  ...confirmedAppointment,
                  serviceName: confirmedAppointment.serviceName || selectedService?.name,
                  date: confirmedAppointment.date || selectedSlot?.date,
                  time: confirmedAppointment.time || selectedSlot?.time,
                  professionalName: confirmedAppointment.professionalName || assignedProfessional?.fullName,
                }}
              />
            )}
          </div>
        </div>
      </div>

      {/* Modales auxiliares */}
      {showConflictModal && conflictData && (
        <ConflictModal
          conflictingEvent={conflictData.conflictingEvent}
          onConfirm={handleConflictConfirm}
          onCancel={handleConflictCancel}
        />
      )}

      {showSlotOccupiedModal && slotOccupiedData && (
        <SlotOccupiedModal
          message={slotOccupiedData.message}
          alternatives={slotOccupiedData.alternatives}
          onAlternativeSelect={handleAlternativeSelect}
          onBack={handleBackFromSlotOccupied}
        />
      )}

      {showJoinWaitlistModal && waitlistPayload?.service && (
        <JoinWaitlistModal
          service={waitlistPayload.service}
          professionals={waitlistPayload.professionals || []}
          currentAppointmentId={null}
          onClose={() => { setShowJoinWaitlistModal(false); setWaitlistPayload(null); }}
          onSuccess={() => { setShowJoinWaitlistModal(false); setWaitlistPayload(null); }}
        />
      )}
    </>
  );
};

export default BranchBookingModal;
