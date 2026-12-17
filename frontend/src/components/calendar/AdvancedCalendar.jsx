import React, { useState, useMemo, useEffect, useCallback, useRef } from 'react';
import './AdvancedCalendar.css';
import CalendarGrid from './CalendarGrid';
import DayView from './DayView';
import MonthView from './MonthView';
import YearView from './YearView';
import AgendaView from './AgendaView';
import WeekTransposedView from './WeekTransposedView';
import CalendarToolbar from './CalendarToolbar';
import EventModal from './EventModal';
import { calculateWeekDates } from '../../utils/dateUtils';
import { useCalendarNavigation } from '../../hooks/useCalendarNavigation';
import { expandRecurrentEvents } from '../../utils/recurrenceUtils';
import { safeGetItem, safeSetItem } from '../../utils/safeLocalStorage';
import { format, addDays, startOfWeek, startOfMonth, endOfMonth } from 'date-fns';
import {
  CALENDAR_VIEWS,
  DEFAULT_VIEW,
  CALENDAR_VIEW_STORAGE_KEY
} from '../../config/calendarViewConfig';

/**
 * AdvancedCalendar - Componente reutilizable de calendario avanzado
 * 
 * Características:
 * - Múltiples vistas: Día, Semana, Mes, Año, Agenda, Semana Transpuesta
 * - Totalmente responsive
 * - CRUD de eventos (create, read, update, delete)
 * - Soporte para eventos recurrentes
 * - Soporte para disponibilidad/horarios
 * - Persistencia de preferencias en localStorage
 * - Inicio de semana configurable (Lunes/Domingo)
 * 
 * @param {Object} props
 * @param {Array} props.appointments - Array de turnos/eventos
 * @param {Object} props.schedule - Horarios de disponibilidad por día (1=Lun, 7=Dom)
 * @param {Number} props.startHour - Hora de inicio del calendario (0-23, default: 0)
 * @param {Number} props.endHour - Hora de fin del calendario (0-24, default: 24)
 * @param {Function} props.onEventCreate - Callback para crear evento
 * @param {Function} props.onEventUpdate - Callback para actualizar evento
 * @param {Function} props.onEventDelete - Callback para eliminar evento
 * @param {Function} props.onEventClick - Callback para click en evento
 * @param {Function} props.onSlotClick - Callback para click en slot disponible
 * @param {String} props.defaultView - Vista inicial (default: 'week')
 * @param {Boolean} props.canCreate - Permitir crear eventos (default: true)
 * @param {Boolean} props.canEdit - Permitir editar eventos (default: true)
 * @param {Boolean} props.canDelete - Permitir eliminar eventos (default: true)
 * @param {Number} props.slotDuration - Duración de slots en minutos (default: 60)
 * @param {Boolean} props.showToolbar - Mostrar toolbar (default: true)
 * @param {Boolean} props.showModal - Mostrar modal al hacer click (default: true)
 * @param {String} props.containerHeight - Altura del contenedor (default: '85vh')
 * @param {String} props.storageKeyPrefix - Prefijo para localStorage (default: '')
 * @param {Boolean} props.expandAppointmentsAcrossAllDates - Si true, muestra todos los eventos aunque canCreate sea true (p.ej. agenda cliente + crear en slot vacío).
 */
const AdvancedCalendar = ({
  appointments = [],
  schedule = {},
  startHour = 0,
  endHour = 24,
  onEventCreate,
  onEventUpdate,
  onEventDelete,
  onEventClick,
  onSlotClick,
  onCancelAppointment, //  Nuevo: Handler para cancelar turno
  onRescheduleAppointment, //  Nuevo: Handler para cambiar turno
  defaultView = DEFAULT_VIEW,
  canCreate = true,
  canEdit = true,
  canDelete = true,
  slotDuration: externalSlotDuration = 60,
  showToolbar = true,
  showModal = true,
  containerHeight = '85vh',
  storageKeyPrefix = '',
  viewContext = 'default',
  initialDate = null, //  Nuevo prop para fecha inicial
  onDateChange, //  Callback cuando el usuario navega (mantener posición del calendario)
  blockedDates, // Set<string> de fechas "yyyy-MM-dd" feriadas/bloqueadas — se resaltan visualmente
  blockedDateLabels, // Opcional. { "yyyy-MM-dd": "Feriado — ..." | "La empresa no atiende este día" }
  expandAppointmentsAcrossAllDates = false,
}) => {
  // Storage keys con prefijo opcional
  const viewStorageKey = `${storageKeyPrefix}${CALENDAR_VIEW_STORAGE_KEY}`;
  const weekStartStorageKey = `${storageKeyPrefix}calendar_week_starts_on`;
  const weekTransposedStorageKey = `${storageKeyPrefix}calendar_week_transposed`;

  // Estado persistente de vista (localStorage)
  // F06: safeGetItem prevents SecurityError crash in strict incognito (iOS Safari, Firefox containers).
  const [currentView, setCurrentView] = useState(() => {
    return safeGetItem(viewStorageKey, defaultView);
  });
  
  const [slotDuration, setSlotDuration] = useState(externalSlotDuration);
  const [selectedSlot, setSelectedSlot] = useState(null);
  const [modalMode, setModalMode] = useState('view'); // 'view' | 'create' | 'edit'
  const [currentDate, setCurrentDate] = useState(() => {
    //  Si hay initialDate, usarla, sino fecha actual
    return initialDate ? new Date(initialDate) : new Date();
  });

  //  Actualizar currentDate cuando cambia initialDate (SOLO si es diferente para evitar loops)
  useEffect(() => {
    if (initialDate) {
      const newDate = new Date(initialDate);
      //  ANTI-LOOP: Solo actualizar si es realmente diferente (más de 1 segundo de diferencia)
      if (Math.abs(newDate.getTime() - currentDate.getTime()) > 1000) {
        setCurrentDate(newDate);
      }
    }
  }, [initialDate]); //  CRÍTICO: NO incluir appointments.length
  
  // Notificar al padre cuando cambia currentDate (para mantener estado).
  // F14: keep ref of latest onDateChange so we always call the freshest callback
  // without re-firing the effect when the parent passes a new function reference.
  // Original assumption "callers must memoize onDateChange" was fragile — this pattern
  // tolerates non-memoized callbacks without causing double-calls or stale invocations.
  const onDateChangeRef = useRef(onDateChange);
  useEffect(() => {
    onDateChangeRef.current = onDateChange;
  }, [onDateChange]);

  useEffect(() => {
    if (onDateChangeRef.current) {
      onDateChangeRef.current(currentDate);
    }
  }, [currentDate]);
  
  // Estado para inicio de semana (0 = Domingo, 1 = Lunes)
  // F06: safeGetItem with sane fallback prevents privacy-mode crash.
  const [weekStartsOn, setWeekStartsOn] = useState(() => {
    const saved = safeGetItem(weekStartStorageKey, null);
    return saved ? parseInt(saved) : 1; // Por defecto, lunes
  });

  // Estado para vista transpuesta de semana (false = normal, true = transpuesta)
  // F06: safeGetItem returns null fallback → strict equality with 'true' yields false.
  const [isWeekTransposed, setIsWeekTransposed] = useState(() => {
    const saved = safeGetItem(weekTransposedStorageKey, null);
    return saved === 'true';
  });

  // Persistir vista en localStorage
  // F06: safeSetItem swallows write errors (quota exceeded, blocked storage) silently.
  useEffect(() => {
    safeSetItem(viewStorageKey, currentView);
  }, [currentView, viewStorageKey]);

  // Persistir inicio de semana en localStorage
  useEffect(() => {
    safeSetItem(weekStartStorageKey, weekStartsOn.toString());
  }, [weekStartsOn, weekStartStorageKey]);

  // Persistir vista transpuesta en localStorage
  useEffect(() => {
    safeSetItem(weekTransposedStorageKey, isWeekTransposed.toString());
  }, [isWeekTransposed, weekTransposedStorageKey]);

  // Custom hook para navegación adaptada a la vista
  const navigation = useCalendarNavigation(currentDate, setCurrentDate, currentView);

  const weekDates = useMemo(() => calculateWeekDates(currentDate, weekStartsOn), [currentDate, weekStartsOn]);

  // Expandir eventos recurrentes según vista actual
  const expandedAppointments = useMemo(() => {
    //  Si estamos en modo "bulk edit" o "read-only", NO filtrar por rango de vista
    // Mostrar TODOS los appointments que vienen del prop
    if ((!canCreate && !canEdit && !canDelete) || expandAppointmentsAcrossAllDates) {
      const expanded = expandRecurrentEvents(appointments, new Date('1900-01-01'), new Date('2100-12-31'));
      return expanded;
    }

    // Modo normal: filtrar por rango de vista
    let rangeStart, rangeEnd;

    switch (currentView) {
      case CALENDAR_VIEWS.DAY:
        rangeStart = currentDate;
        rangeEnd = currentDate;
        break;
      case CALENDAR_VIEWS.WEEK:
        rangeStart = weekDates[0];
        rangeEnd = weekDates[6];
        break;
      case CALENDAR_VIEWS.MONTH:
        rangeStart = startOfMonth(currentDate);
        rangeEnd = endOfMonth(currentDate);
        break;
      case CALENDAR_VIEWS.YEAR:
        rangeStart = new Date(currentDate.getFullYear(), 0, 1);
        rangeEnd = new Date(currentDate.getFullYear(), 11, 31);
        break;
      case CALENDAR_VIEWS.AGENDA:
        // Para agenda, expandir 90 días hacia adelante
        rangeStart = currentDate;
        rangeEnd = addDays(currentDate, 90);
        break;
      default:
        rangeStart = currentDate;
        rangeEnd = currentDate;
    }

    const expanded = expandRecurrentEvents(appointments, rangeStart, rangeEnd);
    return expanded;
  }, [appointments, currentDate, currentView, weekDates, canCreate, canEdit, canDelete, expandAppointmentsAcrossAllDates]);

  // Handler interno para clicks en slots
  const handleSlotClick = useCallback((slotData, type, weekday) => {
    // Si hay callback externo, llamarlo
    if (onSlotClick) {
      onSlotClick(slotData, type, weekday);
    }

    // Si showModal está habilitado, manejar el modal
    if (showModal) {
      if (type === 'available' && canCreate) {
        // Crear nuevo evento
        setSelectedSlot({ ...slotData, type, weekday });
        setModalMode('create');
      } else if (type === 'booked') {
        // Ver evento existente
        setSelectedSlot({ ...slotData, type, weekday });
        setModalMode('view');
      }
    }
  }, [onSlotClick, showModal, canCreate]);

  const closeModal = useCallback(() => {
    setSelectedSlot(null);
    setModalMode('view');
  }, []);

  // CRUD Handlers
  const handleSaveEvent = useCallback((eventData, action) => {
    if (action === 'create' && onEventCreate) {
      onEventCreate(eventData);
    } else if (action === 'edit' && onEventUpdate) {
      onEventUpdate(eventData);
    }
    closeModal();
  }, [onEventCreate, onEventUpdate, closeModal]);

  const handleDeleteEvent = useCallback((eventId) => {
    if (onEventDelete) {
      onEventDelete(eventId);
    }
    closeModal();
  }, [onEventDelete, closeModal]);

  // Handler para click en día desde YearView (cambiar a vista DÍA)
  const handleYearDateClick = useCallback((date) => {
    setCurrentDate(date);
    setCurrentView(CALENDAR_VIEWS.DAY);
  }, []);

  // Renderizado condicional por vista
  const renderCalendarBody = () => {
    switch (currentView) {
      case CALENDAR_VIEWS.DAY:
        return (
          <DayView
            currentDate={currentDate}
            slotDuration={slotDuration}
            schedule={schedule}
            appointments={expandedAppointments}
            onSlotClick={handleSlotClick}
          />
        );

      case CALENDAR_VIEWS.WEEK:
        // Verificar si usar vista transpuesta o normal
        if (isWeekTransposed) {
          return (
            <WeekTransposedView
              weekDates={weekDates}
              schedule={schedule}
              appointments={expandedAppointments}
              onSlotClick={handleSlotClick}
              weekStartsOn={weekStartsOn}
            />
          );
        }
        return (
          <CalendarGrid
            weekDates={weekDates}
            slotDuration={slotDuration}
            schedule={schedule}
            appointments={expandedAppointments}
            onSlotClick={handleSlotClick}
            weekStartsOn={weekStartsOn}
            startHour={startHour}
            endHour={endHour}
            blockedDates={blockedDates}
          />
        );
      
      case CALENDAR_VIEWS.MONTH:
        return (
          <MonthView
            currentDate={currentDate}
            appointments={expandedAppointments}
            onSlotClick={handleSlotClick}
          />
        );
      
      case CALENDAR_VIEWS.YEAR:
        return (
          <YearView
            currentDate={currentDate}
            appointments={expandedAppointments}
            onDateClick={handleYearDateClick}
          />
        );
      
      case CALENDAR_VIEWS.AGENDA:
        return (
          <AgendaView
            appointments={expandedAppointments}
            onSlotClick={handleSlotClick}
          />
        );
      
      default:
        return (
          <CalendarGrid
            weekDates={weekDates}
            slotDuration={slotDuration}
            schedule={schedule}
            appointments={expandedAppointments}
            onSlotClick={handleSlotClick}
            weekStartsOn={weekStartsOn}
            viewContext={viewContext}
            startHour={startHour}
            endHour={endHour}
            blockedDates={blockedDates}
            blockedDateLabels={blockedDateLabels}
          />
        );
    }
  };

  return (
    <div 
      className="advanced-calendar-wrapper" 
      role="application" 
      aria-label="Calendario Avanzado"
      style={{ height: containerHeight }}
    >
      {showToolbar && (
        <CalendarToolbar
          currentDate={currentDate}
          currentView={currentView}
          onViewChange={setCurrentView}
          navigation={navigation}
          slotDuration={slotDuration}
          onSlotDurationChange={setSlotDuration}
          onDateChange={setCurrentDate}
          weekStartsOn={weekStartsOn}
          onWeekStartsOnChange={setWeekStartsOn}
          isWeekTransposed={isWeekTransposed}
          onWeekTransposedChange={setIsWeekTransposed}
        />
      )}

      {renderCalendarBody()}

      {showModal && selectedSlot && (
        <EventModal
          slot={selectedSlot}
          mode={modalMode}
          onClose={closeModal}
          onSave={handleSaveEvent}
          onDelete={handleDeleteEvent}
          onCancel={onCancelAppointment} //  Pasar handler de cancelación
          onReschedule={onRescheduleAppointment} //  Pasar handler de cambio
          canEdit={canEdit}
          canDelete={canDelete}
        />
      )}
    </div>
  );
};

export default AdvancedCalendar;

