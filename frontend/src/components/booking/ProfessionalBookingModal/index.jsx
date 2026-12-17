import React, { useState, useEffect } from 'react';
import { useAuth } from '../../../state/AuthContext';
import { showToast } from '../../../utils/showToast';
import { publicAvailabilityAPI } from '../../../services/api/publicAvailabilityAPI';
import logger from '../../../utils/logger';
import FilterSelector from './FilterSelector';
import ProfessionalAvailabilityView from './ProfessionalAvailabilityView';
import BookingConfirmation from '../BranchBookingModal/BookingConfirmation';
import ConflictModal from '../BranchBookingModal/ConflictModal';
import SlotOccupiedModal from '../BranchBookingModal/SlotOccupiedModal';
import JoinWaitlistModal from '../../waitlist/JoinWaitlistModal';
import { LoadingSpinnerBlock } from '../../ui/LoadingSpinner';
import './styles.css';

/**
 * Modal para sacar turno desde una tarjeta de Profesional.
 *
 * Flujo simplificado en un solo paso:
 * - Filtros arriba (servicio/sucursal) si hay más de 1 opción
 * - Disponibilidad directamente visible
 * - Confirmación en paso separado solo
 *
 * @param {Object}   props
 * @param {boolean}  props.isOpen              - Si el modal está abierto
 * @param {Function} props.onClose             - Callback para cerrar
 * @param {Object}   props.professional        - Datos del profesional { id, fullName, initialBranchId?, ... }
 * @param {Function} props.onBookingComplete   - Callback cuando se completa la reserva
 *
 * props.professional.initialBranchId: cuando viene de una tarjeta INDEPENDENT, pre-selecciona
 * la única sucursal del profesional y oculta el selector de sucursal para simplificar el flujo.
 */
const ProfessionalBookingModal = ({ isOpen, onClose, professional, onBookingComplete }) => {
  const { isAuthenticated, user } = useAuth();

  // Estado principal: 0=disponibilidad, 1=emergency confirm (opcional), 2=confirmación
  const [step, setStep] = useState(0);
  const [isEmergencySlot, setIsEmergencySlot] = useState(false);

  // Datos del profesional cargados
  const [professionalData, setProfessionalData] = useState(null);
  const [availableServices, setAvailableServices] = useState([]);
  const [availableBranches, setAvailableBranches] = useState([]);
  const [loading, setLoading] = useState(true);

  // Filtros seleccionados.
  // Si professional.initialBranchId está presente (modo INDEPENDENT), se pre-selecciona
  // la sucursal y el selector no se muestra.
  const [selectedServiceId, setSelectedServiceId] = useState(null); // null = todos
  const [selectedBranchId, setSelectedBranchId] = useState(
    professional?.initialBranchId ?? null
  ); // null = todas
  
  // Datos de selección de slot
  const [selectedSlot, setSelectedSlot] = useState(null);
  const [assignedRoom, setAssignedRoom] = useState(null);
  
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

  // Lista de espera (Fase 6A)
  const [showJoinWaitlistModal, setShowJoinWaitlistModal] = useState(false);

  // Reset paso/slot al abrir
  useEffect(() => {
    if (isOpen) {
      setStep(0);
      setSelectedSlot(null);
      setIsEmergencySlot(false);
    }
  }, [isOpen]);

  // Cargar datos del profesional al abrir.
  useEffect(() => {
    if (isOpen && professional?.id) {
      setSelectedBranchId(professional.initialBranchId ?? null);
      loadProfessionalData();
    }
  }, [isOpen, professional?.id, professional?.initialBranchId]);

  const loadProfessionalData = async () => {
    try {
      setLoading(true);
      
      // Calcular rango de fechas (próximos 30 días para detectar servicios y sucursales)
      const today = new Date();
      const startDate = today.toISOString().split('T')[0];
      const endDate = new Date(today);
      endDate.setDate(today.getDate() + 30);
      const endDateStr = endDate.toISOString().split('T')[0];
      
      // Cargar appointments disponibles del profesional
      const appointmentsData = await publicAvailabilityAPI.getProfessionalAvailability(
        professional.id,
        startDate,
        endDateStr
      );
      
      
      // Extraer servicios únicos de los appointments
      const servicesMap = new Map();
      const branchesMap = new Map();
      
      if (appointmentsData && Array.isArray(appointmentsData) && appointmentsData.length > 0) {
        appointmentsData.forEach((apt, index) => {
          if (!apt) {
            return;
          }
          
          // Extraer servicio
          if (apt.serviceId && apt.serviceName) {
            servicesMap.set(apt.serviceId, {
              id: apt.serviceId,
              name: apt.serviceName,
              durationMinutes: apt.serviceDuration || null,
            });
          } else if (apt.service && apt.service.id && apt.service.name) {
            // Formato alternativo: objeto service completo
            servicesMap.set(apt.service.id, {
              id: apt.service.id,
              name: apt.service.name,
              durationMinutes: apt.service.durationMinutes || apt.service.duration || null,
            });
          }
          
          // Extraer sucursal
          if (apt.branchId && apt.branchName) {
            branchesMap.set(apt.branchId, {
              id: apt.branchId,
              name: apt.branchName,
              address: apt.branchAddress || null,
              city: null, // No viene en el DTO
            });
          } else if (apt.branch && apt.branch.id) {
            // Formato alternativo: objeto branch completo
            branchesMap.set(apt.branch.id, {
              id: apt.branch.id,
              name: apt.branch.name,
              address: apt.branch.address || null,
              city: apt.branch.city || null,
            });
          }
        });
      }
      
      
      const services = Array.from(servicesMap.values());
      const branches = Array.from(branchesMap.values());
      
      setAvailableServices(services);
      setAvailableBranches(branches);
      
      // Auto-seleccionar si solo hay una opción
      if (services.length === 1) {
        setSelectedServiceId(services[0].id);
      }
      if (branches.length === 1) {
        setSelectedBranchId(branches[0].id);
      }
      
      // Siempre ir directo a disponibilidad (step=0)
      setStep(0);
      
    } catch (error) {
      logger.error('[ProfessionalBookingModal] Error loading data', error);
      showToast('Error al cargar información del profesional', 'error');
    } finally {
      setLoading(false);
    }
  };

  // Reset al abrir/cerrar.
  // Preservar initialBranchId si viene definido (modo INDEPENDENT).
  useEffect(() => {
    if (isOpen) {
      setSelectedServiceId(null);
      setSelectedBranchId(professional?.initialBranchId ?? null);
      setSelectedSlot(null);
      setAssignedRoom(null);
      setViewMode('list');
      setShowMyAgenda(false);
      setHideConflicts(true);
    }
  }, [isOpen, professional?.initialBranchId]);

  /** Determina si el slot es de última hora (emergencia) según config de la empresa en el slot */
  const checkEmergency = (slot) => {
    const { allowEmergencyBooking, minHoursBeforeCancel, startAt } = slot || {};
    if (!allowEmergencyBooking || minHoursBeforeCancel == null || !startAt) return false;
    const now = new Date();
    const start = new Date(startAt);
    const diffHours = (start - now) / (1000 * 60 * 60);
    return diffHours < minHoursBeforeCancel;
  };

  const handleSlotSelect = (slot, hasConflict, conflictingEvent) => {
    if (hasConflict && !hideConflicts) {
      setConflictData({ slot, conflictingEvent });
      setShowConflictModal(true);
      return;
    }

    setSelectedSlot(slot);
    const emergency = checkEmergency(slot);
    setIsEmergencySlot(emergency);

    if (emergency) {
      if (!slot.allowEmergencyBooking) {
        showToast('Esta empresa no acepta reservas de última hora (muy poco tiempo de anticipación)', 'error');
        return;
      }
      setStep(1); // Paso intermedio: aviso última hora
    } else {
      setStep(2); // Ir directo a confirmación
    }
  };

  const handleAcceptEmergency = () => {
    setStep(2); // De emergencia confirm → confirmación
  };

  const handleConflictConfirm = () => {
    if (!conflictData?.slot) return; // guard: conflictData puede ser null por race condition
    const slot = conflictData.slot;
    setSelectedSlot(slot);
    setShowConflictModal(false);
    setConflictData(null);
    const emergency = checkEmergency(slot);
    setIsEmergencySlot(emergency);
    if (emergency && slot.allowEmergencyBooking) {
      setStep(1);
    } else if (emergency && !slot.allowEmergencyBooking) {
      showToast('Esta empresa no acepta reservas de última hora (muy poco tiempo de anticipación)', 'error');
    } else {
      setStep(2);
    }
  };

  const handleConflictCancel = () => {
    setShowConflictModal(false);
    setConflictData(null);
  };

  const handleBackToAvailability = () => {
    setStep(0);
    setSelectedSlot(null);
  };

  const handleBookingComplete = (appointment) => {
    setAssignedRoom(appointment?.room);

    // F-01 hermano fix (2026-05-30) — bug pattern análogo al BookingConfirmation v0.0.9.
    // Antes: toast "¡Turno confirmado exitosamente!" hardcoded aunque el backend creó el appointment
    // en status=PENDING+manualPendingConfirm=true (flujo Laura). Riesgo: cliente leyendo "confirmado"
    // mientras Andy NO confirmó — induce a pagar seña / cerrar el modal sin entender que está pendiente.
    // M-14 §5.2 cross-file sibling fix. Doc: FLUJO_MANUAL_CONFIRM_VS_COBROS_2026-05-29.md + commit 34cd3c36.
    //
    // Detección single-source: este modal NO tiene `company.manualConfirmationRequired` en scope
    // (ver línea 478 — el `company` local solo expone {id:null, name}; no se hidrata el flag desde el
    // search response). El brief de SearchResults+ProfessionalBookingModal no carga CompanyPublicDTO
    // completo por costo de fetch. Usamos appointment.manualPendingConfirm que es autoritativo desde
    // el backend (AppointmentResponseDTO con @JsonProperty). Si en V1.1 se agrega company.flag al scope
    // de este modal, extender el OR aquí — pattern del hermano BookingConfirmation.jsx:286-287.
    const isManualPending = appointment?.manualPendingConfirm === true;

    if (appointment?.status === 'EMERGENCY_PENDING') {
      showToast(' Solicitud de última hora enviada. El dueño debe aprobarla.', 'info');
    } else if (isManualPending) {
      // Copy criollo coherente con BookingSuccessTentative: proceso humano en curso, no rechazo.
      showToast('Recibimos tu solicitud. Te confirmamos por WhatsApp en breve.', 'info');
    } else {
      showToast('¡Turno confirmado exitosamente!', 'success');
    }

    if (onBookingComplete) {
      onBookingComplete(appointment);
    }
    onClose();
  };

  const handleSlotOccupied = (error) => {
    // Backend devolvió que el slot se ocupó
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
    setStep(0); // Volver a disponibilidad
  };

  const handleClose = () => {
    onClose();
  };

  if (!isOpen) return null;

  return (
    <>
      <div className="professional-booking-modal-overlay" onClick={handleClose}>
        <div 
          className="professional-booking-modal-content" 
          onClick={(e) => e.stopPropagation()}
          data-testid="booking-modal"
        >
          {/* Header fijo */}
          <div className="professional-booking-modal-header">
            <div className="professional-booking-modal-header-text">
              <h2 className="professional-booking-modal-title">
                Sacar turno con {professional?.fullName || professional?.name || 'Profesional'}
              </h2>
              {professionalData?.bio && (
                <p className="professional-booking-modal-subtitle">
                  {professionalData.bio}
                </p>
              )}
            </div>
            <button 
              className="professional-booking-modal-close"
              onClick={handleClose}
              aria-label="Cerrar"
            >
              ×
            </button>
          </div>

          {/* Body */}
          <div className="professional-booking-modal-body">
            {loading ? (
              <div className="professional-booking-loading">
                <LoadingSpinnerBlock minHeight="220px" />
              </div>
            ) : (
              <>
                {/* Paso 0: Disponibilidad con filtros arriba */}
                {step === 0 && (
                  <div className="professional-booking-availability-container">
                    {/* Filtros arriba (solo si hay más de 1 opción) */}
                    {(availableServices.length > 1 || availableBranches.length > 1) && (
                      <div className="professional-booking-filters-inline">
                        <div className="filters-inline-content">
                          {availableServices.length > 1 && (
                            <div className="filter-group-inline">
                              <label htmlFor="service-filter">Servicio:</label>
                              <select
                                id="service-filter"
                                className="filter-select"
                                value={selectedServiceId || ''}
                                onChange={(e) => setSelectedServiceId(e.target.value ? Number(e.target.value) : null)}
                              >
                                <option value="">Todos los servicios</option>
                                {availableServices.map((service) => (
                                  <option key={service.id} value={service.id}>
                                    {service.name}
                                  </option>
                                ))}
                              </select>
                            </div>
                          )}
                          
                          {availableBranches.length > 1 && (
                            <div className="filter-group-inline">
                              <label htmlFor="branch-filter">Sucursal:</label>
                              <select
                                id="branch-filter"
                                className="filter-select"
                                value={selectedBranchId || ''}
                                onChange={(e) => setSelectedBranchId(e.target.value ? Number(e.target.value) : null)}
                              >
                                <option value="">Todas las sucursales</option>
                                {availableBranches.map((branch) => (
                                  <option key={branch.id} value={branch.id}>
                                    {branch.name}
                                  </option>
                                ))}
                              </select>
                            </div>
                          )}
                        </div>
                      </div>
                    )}
                    
                    {/* Vista de disponibilidad */}
                    <ProfessionalAvailabilityView
                      professionalId={professional.id}
                      companyId={professional.companyId ?? null}
                      branchId={selectedBranchId}
                      serviceId={selectedServiceId}
                      serviceLabel={
                        selectedServiceId && availableServices.length > 0
                          ? availableServices.find(s => s.id === selectedServiceId)?.name 
                          : null
                      }
                      viewMode={viewMode}
                      setViewMode={setViewMode}
                      showMyAgenda={showMyAgenda}
                      setShowMyAgenda={setShowMyAgenda}
                      hideConflicts={hideConflicts}
                      setHideConflicts={setHideConflicts}
                      onSlotSelect={handleSlotSelect}
                      showChangeService={false}
                      onChangeService={null}
                      serviceForWaitlist={
                        availableServices.length > 0
                          ? (selectedServiceId
                              ? availableServices.find(s => s.id === selectedServiceId)
                              : availableServices[0])
                          : null
                      }
                      professionalsForWaitlist={
                        professional ? [{ id: professional.id, fullName: professional.fullName || professional.name }] : []
                      }
                      onOpenWaitlist={() => setShowJoinWaitlistModal(true)}
                    />
                  </div>
                )}

                {/* Paso 1: Aviso de última hora (solo si isEmergencySlot) */}
                {step === 1 && selectedSlot && isEmergencySlot && (
                  <div className="emergency-confirm-container">
                    <div className="emergency-icon"></div>
                    <h3 className="emergency-title">Turno de última hora</h3>
                    <p className="emergency-description">
                      Este turno comienza en <strong>menos de {selectedSlot.minHoursBeforeCancel}hs</strong>,
                      por lo que se considera una <strong>reserva de última hora</strong>.
                    </p>
                    {selectedSlot.emergencySurcharge != null && Number(selectedSlot.emergencySurcharge) > 0 && (
                      <div className="emergency-surcharge-box">
                        <span className="surcharge-label"> Sobrecosto de última hora:</span>
                        <span className="surcharge-value">
                          +${Number(selectedSlot.emergencySurcharge).toLocaleString('es-AR', { minimumFractionDigits: 2 })}
                        </span>
                      </div>
                    )}
                    {!selectedSlot.emergencyAutoApprove && (
                      <p className="emergency-pending-notice">
                         Tu reserva quedará en estado <strong>pendiente de aprobación</strong> hasta que el responsable la confirme.
                      </p>
                    )}
                    <div className="confirmation-actions">
                      <button type="button" className="btn-cancel" onClick={handleBackToAvailability}>
                        ← Elegir otro horario
                      </button>
                      <button type="button" className="btn-confirm btn-confirm--emergency" onClick={handleAcceptEmergency}>
                         Entendido, continuar
                      </button>
                    </div>
                  </div>
                )}

                {/* Paso 2: Confirmación */}
                {step === 2 && selectedSlot && (() => {
                  const service = {
                    id: selectedSlot.serviceId,
                    name: selectedSlot.serviceName || 'Servicio',
                    durationMinutes: selectedSlot.durationMinutes || 60,
                  };
                  const branch = {
                    id: selectedSlot.branchId,
                    name: selectedSlot.branchName || 'Sucursal',
                    address: selectedSlot.branchAddress,
                  };
                  const company = {
                    id: null,
                    name: selectedSlot.branchName || 'Centro Médico',
                  };
                  const prof = {
                    id: professional.id,
                    fullName: professional.fullName || professional.name,
                    name: professional.fullName || professional.name,
                  };
                  return (
                    <BookingConfirmation
                      slot={selectedSlot}
                      service={service}
                      branch={branch}
                      company={company}
                      professional={prof}
                      onBack={handleBackToAvailability}
                      onConfirm={handleBookingComplete}
                      onSlotOccupied={handleSlotOccupied}
                      isEmergencySlot={isEmergencySlot}
                      emergencySurcharge={selectedSlot.emergencySurcharge}
                      emergencyAutoApprove={selectedSlot.emergencyAutoApprove}
                    />
                  );
                })()}
              </>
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

      {showJoinWaitlistModal && (() => {
        const svc = selectedServiceId && availableServices.length > 0
          ? availableServices.find(s => s.id === selectedServiceId)
          : availableServices[0];
        if (!svc) return null;
        return (
          <JoinWaitlistModal
            service={{ id: svc.id, name: svc.name }}
            professionals={professional ? [{ id: professional.id, fullName: professional.fullName || professional.name }] : []}
            currentAppointmentId={null}
            onClose={() => setShowJoinWaitlistModal(false)}
            onSuccess={() => setShowJoinWaitlistModal(false)}
          />
        );
      })()}
    </>
  );
};

export default ProfessionalBookingModal;

