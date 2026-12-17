import React, { useState, useEffect, useCallback, lazy, Suspense } from 'react';
import { useNavigate } from 'react-router-dom';
import { useProfessional } from '../../state/ProfessionalContext';
import { useClient } from '../../state/ClientContext';
import { useAuth } from '../../state/AuthContext';
import AdvancedCalendar from '../../components/calendar/AdvancedCalendar';
import AppointmentFormModal from '../../components/AppointmentFormModal';
import AppointmentDetailModal from '../../components/owner/AppointmentDetailModal';
import ScheduleExceptionModal from '../../components/ScheduleExceptionModal';
import ProfessionalScheduleHeader from '../../components/ProfessionalScheduleHeader';
import AbsenceModal from '../../components/professional/AbsenceModal';
import { absenceAPI } from '../../services/api/absenceAPI';
import { formatTime } from '../../utils/dateUtils';
import { formatLocalDate } from '../../utils/weekdayUtils';
import { showToast } from '../../utils/showToast';
import { handleAppointmentError } from '../../utils/errors/AppointmentErrors';
import { useUnifiedSchedule } from '../../hooks/useUnifiedSchedule';
import { professionalAPI } from '../../services/api/professionalAPI';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import logger from '../../utils/logger';

const TodayBriefingView = lazy(() => import('./TodayBriefingView'));
import './AgendaDayView.css';

/**
 * Vista de calendario unificada para profesionales.
 * 
 *  REFACTORIZADO: Implementa patrones SOLID, GOF y GRASP
 * 
 * Arquitectura:
 * - Facade Pattern: ScheduleService encapsula complejidad
 * - Repository Pattern: ScheduleRepository maneja caching
 * - Strategy Pattern: Filtros extensibles
 * - Hook Pattern: useUnifiedSchedule encapsula estado
 * 
 * Responsabilidades (SRP):
 * - Manejo de eventos de usuario (crear appointment, excepciones)
 * - Delegación a calendario
 * - Gestión de modales
 * 
 * Lógica de negocio delegada a:
 * - ScheduleService: transformaciones y reglas
 * - useUnifiedSchedule: estado y efectos
 * - scheduleGenerators: generación de slots
 * - scheduleFilterStrategies: filtrado
 */
const AgendaDayView = () => {
  const navigate = useNavigate();
  const { user, currentCompany } = useAuth(); // NUEVO: Obtener currentCompany del contexto
  
  // ==================== CONTEXT ====================
  
  const {
    appointments: professionalAppointments,
    addAppointment,
    schedule,
    profile,
    loadAppointments: loadProfessionalAppointments,
    clients,
    scheduleExceptions,
    addScheduleException,
  } = useProfessional();
  
  const {
    appointments: clientAppointments,
    loadAppointments: loadClientAppointments,
  } = useClient();
  
  // ==================== UNIFIED SCHEDULE HOOK ====================
  //  Toda la lógica compleja delegada al hook custom
  
  const {
    appointments,
    scheduleFormatted,
    scheduleFilter,
    setScheduleFilter,
    loading,
    error,
    reload,
  } = useUnifiedSchedule({
    loadProfessionalAppointments,
    loadClientAppointments,
    professionalAppointments,
    clientAppointments,
    scheduleExceptions,
    schedule,
    companyId: currentCompany?.companyId || null, // NUEVO: Filtrar por empresa actual
  });

  //  FIX: Recargar cuando cambien los appointments del contexto (después de aprobar solicitudes)
  const prevAppointmentsLengthRef = React.useRef(professionalAppointments?.length || 0);
  
  React.useEffect(() => {
    const currentLength = professionalAppointments?.length || 0;
    const prevLength = prevAppointmentsLengthRef.current;
    
    // Solo recargar si cambió la cantidad Y ya terminó la carga inicial
    if (currentLength !== prevLength && !loading && currentLength > prevLength) {
      logger.debug('[AgendaDayView] Appointments changed, reloading schedule...', { prevLength, currentLength });
      reload();
    }
    
    prevAppointmentsLengthRef.current = currentLength;
  }, [professionalAppointments?.length, loading, reload]);

  // Verificar si hay ausencia aprobada para hoy (FULL_DAY)
  const loadTodayAbsence = useCallback(async () => {
    try {
      const res = await absenceAPI.listAbsences();
      const list = Array.isArray(res?.data) ? res.data : [];
      const today = new Date().toISOString().split('T')[0];

      const match = list.find((a) => {
        if (a.status !== 'APPROVED') return false;
        if ((a.absenceType || 'FULL_DAY') !== 'FULL_DAY') return false;
        const start = a.startDate || '';
        const end = a.endDate || '';
        return today >= start && today <= end;
      });

      setTodayAbsence(match || null);
    } catch {
      setTodayAbsence(null);
    }
  }, []);

  useEffect(() => {
    loadTodayAbsence();
  }, [loadTodayAbsence]);
  
  // ==================== LOCAL STATE ====================
  
  const [activeTab, setActiveTab] = useState('briefing');
  const [todayAbsence, setTodayAbsence] = useState(null);
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [isExceptionModalOpen, setIsExceptionModalOpen] = useState(false);
  const [isAbsenceModalOpen, setIsAbsenceModalOpen] = useState(false);
  const [exceptionType, setExceptionType] = useState('EXTRA_OPEN');
  const [selectedSlot, setSelectedSlot] = useState(null);
  const [selectedAppointment, setSelectedAppointment] = useState(null);
  const [showDetailModal, setShowDetailModal] = useState(false);
  
  // ==================== EVENT HANDLERS ====================

  /**
   * Maneja la creación de appointments con optimistic update.
   * 
   *  REFACTORIZADO: Usa reload del hook para refrescar datos
   */
  const handleCreateAppointment = async (appointmentData) => {
    try {
      // Optimistic update: addAppointment ya muestra el appointment inmediatamente
      await addAppointment(appointmentData);
      
      // Recargar datos para sincronizar
      reload();
      
      showToast('Turno creado exitosamente. Se ha enviado un email con los detalles.', 'success');
      setIsModalOpen(false);
      setSelectedSlot(null);
    } catch (error) {
      // Rollback automático en addAppointment
      handleAppointmentError(error, showToast);
    }
  };

  /**
   * Maneja la creación de excepciones de horario.
   */
  const handleCreateException = async (exceptionData) => {
    try {
      await addScheduleException(exceptionData);
      
      // Recargar para aplicar excepciones
      reload();
      
      showToast('Excepción de horario creada exitosamente', 'success');
      setIsExceptionModalOpen(false);
    } catch (error) {
      showToast('Error al crear excepción: ' + (error.message || 'Error desconocido'), 'error');
    }
  };

  /**
   * Maneja creación de evento desde calendario.
   */
  const handleEventCreate = (startAt, endAt) => {
    if (!startAt || !endAt) return;
    
    setSelectedSlot({
      date: formatLocalDate(startAt),
      startTime: formatTime(startAt),
      endTime: formatTime(endAt),
    });
    setIsModalOpen(true);
  };

  /**
   * Router de clicks de slot para el calendario.
   * AdvancedCalendar llama onSlotClick(slotData, type, weekday) — NUNCA onEventClick.
   * - type='booked'    → abrir AppointmentDetailModal (fetch completo desde API)
   * - type='available' → abrir AppointmentFormModal (creación de turno)
   */
  const handleSlotClickWrapper = (slotData, type) => {
    if (type === 'booked' || slotData.isBooked || !slotData.isAvailable) {
      handleEventClick(slotData);
    } else if (type === 'available') {
      // Extraer fecha y hora del slot para pre-rellenar el form de creación
      const startDate = slotData.startAt ? new Date(slotData.startAt) : null;
      const endDate   = slotData.endAt   ? new Date(slotData.endAt)   : null;
      if (startDate && endDate) {
        handleEventCreate(startDate, endDate);
      }
    }
  };

  /**
   * Maneja click en evento (ver detalles del turno).
   * Hace fetch completo del appointment para obtener clientNames, capacidad, etc.
   */
  const handleEventClick = async (event) => {
    logger.debug('[AgendaDayView] Event clicked', { id: event?.id });
    
    //  SIEMPRE abrir modal, aunque sea con datos básicos
    const basicAppointment = {
      id: event.id,
      date: event.date || formatLocalDate(event.startAt),
      start: event.start || formatTime(event.startAt),
      end: event.end || formatTime(event.endAt),
      startTime: event.start || formatTime(event.startAt),
      endTime: event.end || formatTime(event.endAt),
      startAt: event.startAt,
      endAt: event.endAt,
      status: event.status,
      ...event
    };
    
    // Si no tiene ID válido, mostrar básico y salir
    if (!event.id || event.id === undefined) {
      logger.warn('[AgendaDayView] No ID found, showing basic data');
      setSelectedAppointment(basicAppointment);
      setShowDetailModal(true);
      return;
    }
    
    try {
      //  Fetch completo del appointment desde backend
      const appointmentDetails = await professionalAPI.getAppointmentById(event.id);
      
      logger.debug('[AgendaDayView] Appointment details fetched', { id: appointmentDetails.id });
      
      setSelectedAppointment({
        ...appointmentDetails,
        // Fallbacks para compatibilidad con modal
        start: appointmentDetails.startTime,
        end: appointmentDetails.endTime,
        roomNumber: appointmentDetails.roomName,
      });
      setShowDetailModal(true);
    } catch (error) {
      logger.error('[AgendaDayView] Error fetching appointment details', error);
      showToast('Error al cargar detalles del turno', 'error');
      
      // Fallback: mostrar con datos del evento
      setSelectedAppointment(basicAppointment);
      setShowDetailModal(true);
    }
  };

  // ==================== STYLES ====================

  const containerStyle = {
    maxWidth: '1400px',
    margin: '0 auto',
    padding: '2rem 1rem',
    height: 'calc(100vh - 200px)',
  };

  // ==================== RENDER ====================

  if (error) {
    return (
      <div style={containerStyle}>
        <div className="adv-error-container">
          <h2>Error al cargar horarios</h2>
          <p>{error.message || 'Error desconocido'}</p>
          <button onClick={reload} className="adv-error-retry">
            Reintentar
          </button>
        </div>
      </div>
    );
  }

  return (
    <div style={containerStyle}>
      {todayAbsence && (
        <div className="adv-absence-banner">
          <span className="adv-absence-banner__icon"></span>
          <span>
            <strong>Ausencia registrada</strong>
            {todayAbsence.startDate === todayAbsence.endDate
              ? ' para hoy'
              : ` del ${todayAbsence.startDate} al ${todayAbsence.endDate}`}
            {todayAbsence.reason ? ` — ${todayAbsence.reason}` : ''}
          </span>
        </div>
      )}
      <div className="adv-tab-bar">
        <div className="adv-tab-group">
          <button className={`adv-tab${activeTab === 'briefing' ? ' adv-tab--active' : ''}`} onClick={() => setActiveTab('briefing')}>Hoy</button>
          <button className={`adv-tab${activeTab === 'calendar' ? ' adv-tab--active' : ''}`} onClick={() => setActiveTab('calendar')}>Calendario</button>
        </div>
        <button
          data-testid="btn-register-absence"
          onClick={() => setIsAbsenceModalOpen(true)}
          className="adv-absence-btn"
        >
          Registrar ausencia
        </button>
      </div>

      {activeTab === 'briefing' && (
        <Suspense fallback={<LoadingSpinnerBlock minHeight="200px" />}>
          <TodayBriefingView />
        </Suspense>
      )}

      {activeTab === 'calendar' && (
        <>
          <ProfessionalScheduleHeader
            scheduleFilter={scheduleFilter}
            onFilterChange={setScheduleFilter}
          />

          {loading && (
            <LoadingSpinnerBlock minHeight="240px" />
          )}

          {!loading && (
            <AdvancedCalendar
              appointments={appointments}
              schedule={scheduleFormatted}
              defaultView="week"
              canCreate={true}
              canEdit={true}
              canDelete={true}
              showToolbar={true}
              showModal={false}
              containerHeight="100%"
              onSlotClick={handleSlotClickWrapper}
              storageKeyPrefix="professional_"
            />
          )}
        </>
      )}

      <AppointmentFormModal
        isOpen={isModalOpen}
        onClose={() => {
          setIsModalOpen(false);
          setSelectedSlot(null);
        }}
        onSubmit={handleCreateAppointment}
        clients={clients}
        selectedDate={selectedSlot?.date}
        selectedStartTime={selectedSlot?.startTime}
        professionalId={user?.professionalId}
        defaultSlotMinutes={profile?.defaultSlotMinutes || 45}
      />

      <ScheduleExceptionModal
        isOpen={isExceptionModalOpen}
        onClose={() => setIsExceptionModalOpen(false)}
        onSave={handleCreateException}
        date={formatLocalDate(new Date())}
        type={exceptionType}
      />
      
      {/*  Modal de detalles del turno — profesional ve datos de clientes */}
      {showDetailModal && selectedAppointment && (
        <AppointmentDetailModal
          appointment={selectedAppointment}
          viewerRole="professional"
          onClose={() => {
            setShowDetailModal(false);
            setSelectedAppointment(null);
          }}
          onEdit={null}
          onCancel={null}
        />
      )}

      {/* Modal de ausencias (#23) */}
      <AbsenceModal
        isOpen={isAbsenceModalOpen}
        onClose={() => {
          setIsAbsenceModalOpen(false);
          loadTodayAbsence();
        }}
      />
    </div>
  );
};

export default AgendaDayView;
