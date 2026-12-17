import React, { useState, useEffect, useMemo, useCallback } from 'react';
import ControlBar from './ControlBar';
import AvailabilityList from './AvailabilityList';
import AdvancedCalendar from '../../../calendar/AdvancedCalendar';
import { availabilityAPI } from '../../../../services/api/availabilityAPI';
import { clientAPI } from '../../../../services/api/clientAPI';
import { publicCompaniesAPI } from '../../../../services/api/publicCompaniesAPI';
import { canPayWithCredits, getMyPackagesByCompany } from '../../../../services/api/clientCreditAPI';
import { LoadingSpinnerBlock } from '../../../ui/LoadingSpinner';
import { showToast } from '../../../../utils/showToast';
import { useAuth } from '../../../../state/AuthContext';
import logger from '../../../../utils/logger';
import { getPriceDisplay } from '../../../../services/api/serviceAPI';
import './AvailabilityView.css';

/**
 * Paso 1: Vista de disponibilidad
 * 
 * @param {Object} props
 * @param {Object} props.service - Servicio seleccionado
 * @param {number} props.branchId - ID de la sucursal
 * @param {number|null} props.companyId - ID de la empresa (para calendar-info feriados, Fase 7A)
 * @param {number|null} props.professionalId - ID del profesional (null = auto)
 * @param {string} props.viewMode - 'list' | 'calendar'
 * @param {boolean} props.showMyAgenda - Mostrar agenda del usuario
 * @param {boolean} props.hideConflicts - Ocultar slots conflictivos
 * @param {Function} props.onSlotSelect - Callback al seleccionar slot
 * @param {Function} props.onChangeService - Callback para cambiar servicio
 * @param {Function} props.onProfessionalChange - Callback al cambiar profesional
 * @param {Function} props.onViewModeChange - Callback al cambiar vista
 * @param {Function} props.onShowMyAgendaChange - Callback al cambiar toggle agenda
 * @param {Function} props.onHideConflictsChange - Callback al cambiar toggle conflictos
 * @param {Function} props.onOpenWaitlist - Callback (service, professionals) para abrir JoinWaitlistModal (Fase 6A)
 */
const AvailabilityView = ({
  service,
  branchId,
  companyId,
  professionalId,
  viewMode,
  showMyAgenda,
  hideConflicts,
  onSlotSelect,
  onChangeService,
  onProfessionalChange,
  onViewModeChange,
  onShowMyAgendaChange,
  onHideConflictsChange,
  onOpenWaitlist,
  emergencyConfig = null,
}) => {
  const { user, isAuthenticated } = useAuth();
  const [availability, setAvailability] = useState([]);
  const [myAgenda, setMyAgenda] = useState([]);
  const [professionals, setProfessionals] = useState([]);
  const [loading, setLoading] = useState(false);
  const [loadingAgenda, setLoadingAgenda] = useState(false);
  const [blockedDates, setBlockedDates] = useState(null);
  const [blockedDateLabels, setBlockedDateLabels] = useState(null);
  // FIX B4 (2026-05-16): timestamp del último fetch exitoso, para indicador "Actualizado hace X".
  // null mientras no haya completado un fetch (caso loading inicial).
  const [lastFetchAt, setLastFetchAt] = useState(null);
  const [refreshTick, setRefreshTick] = useState(0); // fuerza re-cálculo del "hace X seg"

  // PV-10: Credit balance for credit-based services
  const [creditInfo, setCreditInfo] = useState(null); // { canPay, creditCost, remainingCredits }

  // PV-10: Check credit availability for this service.
  // F05: AbortController prevents setState on unmounted component if user closes
  // modal mid-fetch. Race-free: outdated responses are dropped via the cancelled flag.
  useEffect(() => {
    if (!isAuthenticated || !companyId || !service.id) {
      setCreditInfo(null);
      return;
    }
    let cancelled = false;
    const checkCredits = async () => {
      try {
        const res = await canPayWithCredits(companyId, service.id);
        if (cancelled) return;
        // Backend returns plain boolean (true/false) or {canPay, ...}
        const canPay = res === true || (res && res.canPay === true);
        if (canPay) {
          // Also get remaining credits
          const pkgsRes = await getMyPackagesByCompany(companyId);
          if (cancelled) return;
          const pkgs = Array.isArray(pkgsRes) ? pkgsRes : (pkgsRes?.data || []);
          const totalRemaining = pkgs.reduce((sum, p) => sum + (p.remainingCredits || 0), 0);
          // creditCost from service if available, or from response object
          const creditCost = (res && typeof res === 'object' && res.creditCost) || service.creditCost || 1;
          setCreditInfo({
            canPay: true,
            creditCost: creditCost,
            remainingCredits: totalRemaining,
          });
        } else {
          setCreditInfo(null);
        }
      } catch {
        // Credit system not configured for this company — silently ignore
        if (!cancelled) setCreditInfo(null);
      }
    };
    checkCredits();
    return () => {
      cancelled = true;
    };
  }, [isAuthenticated, companyId, service.id]);

  // F04: loadAvailability wrapped in useCallback so the useEffect deps array correctly
  // tracks identity. Without this, parent re-renders create a new function each render
  // and the effect either fires when it shouldn't (extra fetches) or — with the original
  // missing-deps warning suppressed — fails to re-fire when service.id changes.
  // F05: cancelled flag pattern — close-over local boolean, return cleanup that flips it.
  const loadAvailability = useCallback(async (signal) => {
    try {
      setLoading(true);

      // Calcular rango de fechas (próximos 30 días)
      const startDate = new Date();
      const endDate = new Date();
      endDate.setDate(endDate.getDate() + 30);

      const data = await availabilityAPI.getBranchServiceAvailability(
        branchId,
        service.id,
        professionalId,
        startDate.toISOString().split('T')[0],
        endDate.toISOString().split('T')[0]
      );

      // F05: drop stale response if effect was cleaned up (modal closed, deps changed)
      if (signal?.aborted) return;
      setAvailability(data.slots || []);
      // FIX B4: marcar timestamp del fetch exitoso para el indicador "Actualizado hace X".
      setLastFetchAt(Date.now());
    } catch (error) {
      if (signal?.aborted) return;
      logger.error('Error loading availability', error);
      showToast('Error al cargar disponibilidad', 'error');
      setAvailability([]);
    } finally {
      if (!signal?.aborted) setLoading(false);
    }
  }, [branchId, service.id, professionalId]);

  // Cargar disponibilidad al montar o cambiar filtros.
  // F04: loadAvailability is now a memoized dep — effect re-fires only when its inputs change.
  // F05: AbortController cancels stale fetches if user closes modal or switches service mid-fetch.
  useEffect(() => {
    const ac = new AbortController();
    loadAvailability(ac.signal);
    return () => ac.abort();
  }, [loadAvailability]);

  // FIX B4 (2026-05-16): refetch automático cada 60 segundos mientras el modal esté abierto.
  // Sin esto, un cliente que deja el modal abierto >5 minutos veía slots obsoletos y solo
  // detectaba la colisión al confirmar (race condition). El indicador "Actualizado hace X"
  // le da feedback discreto al usuario de que la data está fresca.
  // Ordering: este effect arranca DESPUÉS del initial fetch (el useEffect anterior corre primero).
  // 60s elegido como balance entre frescura y carga al servidor — cada request pega ~5 queries DB
  // a backend.md §calculo-slots; con 60s una sucursal con 100 clientes concurrentes = ~1.6 req/s.
  useEffect(() => {
    const intervalId = setInterval(() => {
      const ac = new AbortController();
      loadAvailability(ac.signal);
    }, 60_000);
    return () => clearInterval(intervalId);
  }, [loadAvailability]);

  // FIX B4: tick cada 10s para actualizar el label "hace X segundos" sin re-fetcheo extra.
  useEffect(() => {
    if (!lastFetchAt) return;
    const tickId = setInterval(() => setRefreshTick(t => t + 1), 10_000);
    return () => clearInterval(tickId);
  }, [lastFetchAt]);

  // FIX B4: deriva el label criollo desde refreshTick + lastFetchAt.
  // refreshTick es la dep que fuerza re-render; no se usa en el cálculo directamente.
  const refreshedLabel = useMemo(() => {
    if (!lastFetchAt) return null;
    const seconds = Math.floor((Date.now() - lastFetchAt) / 1000);
    if (seconds < 15) return 'Actualizado ahora';
    if (seconds < 60) return `Actualizado hace ${seconds} segundos`;
    const mins = Math.floor(seconds / 60);
    return `Actualizado hace ${mins} ${mins === 1 ? 'minuto' : 'minutos'}`;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [lastFetchAt, refreshTick]);

  // Calendar-info (feriados / cierre) para el rango visible (Fase 7A)
  const loadCalendarInfo = useCallback(async (startStr, endStr) => {
    if (!companyId) return;
    try {
      const data = await publicCompaniesAPI.getCalendarInfo(companyId, startStr, endStr);
      if (data && typeof data === 'object') {
        const dates = new Set(Object.keys(data));
        const labels = {};
        Object.entries(data).forEach(([date, info]) => {
          if (info && info.type === 'holiday' && info.name) {
            labels[date] = `Feriado — ${info.name}`;
          } else if (info && info.type === 'company_closure') {
            labels[date] = 'La empresa no atiende este día';
          }
        });
        setBlockedDates(dates);
        setBlockedDateLabels(labels);
      } else {
        setBlockedDates(null);
        setBlockedDateLabels(null);
      }
    } catch (err) {
      setBlockedDates(null);
      setBlockedDateLabels(null);
    }
  }, [companyId]);

  useEffect(() => {
    const startDate = new Date();
    const endDate = new Date();
    endDate.setDate(endDate.getDate() + 30);
    const startStr = startDate.toISOString().split('T')[0];
    const endStr = endDate.toISOString().split('T')[0];
    loadCalendarInfo(startStr, endStr);
  }, [loadCalendarInfo]);

  // F04: loadMyAgenda memoized — depends only on user.id (avoid stale closures on user obj reshape)
  // F05: signal-aware to drop stale data on cleanup
  const loadMyAgenda = useCallback(async (signal) => {
    if (!user) return;
    try {
      setLoadingAgenda(true);

      const startDate = new Date();
      const endDate = new Date();
      endDate.setDate(endDate.getDate() + 30);

      const data = await clientAPI.getAgenda(
        startDate.toISOString().split('T')[0],
        endDate.toISOString().split('T')[0]
      );

      if (signal?.aborted) return;
      setMyAgenda(data.events || []);
    } catch (error) {
      if (signal?.aborted) return;
      logger.error('Error loading agenda', error);
      setMyAgenda([]);
    } finally {
      if (!signal?.aborted) setLoadingAgenda(false);
    }
    // user.id is the stable identity; full user object can be replaced on profile update
    // without affecting this fetch's logical inputs.
  }, [user?.id]);

  // Cargar agenda del usuario si está activado.
  // F04: showMyAgenda + memoized loadMyAgenda in deps → fires only on toggle or user change.
  useEffect(() => {
    if (!showMyAgenda || !user) return;
    const ac = new AbortController();
    loadMyAgenda(ac.signal);
    return () => ac.abort();
  }, [showMyAgenda, user, loadMyAgenda]);

  // F04: loadProfessionals memoized so the useEffect deps array can include it without churn.
  const loadProfessionals = useCallback(async (signal) => {
    try {
      const data = await availabilityAPI.getBranchProfessionals(branchId, service.id);
      if (signal?.aborted) return;
      setProfessionals(data || []);
    } catch (error) {
      if (signal?.aborted) return;
      logger.error('Error loading professionals', error);
      setProfessionals([]);
    }
  }, [branchId, service.id]);

  // Cargar lista de profesionales para el dropdown.
  // F05: AbortController cleanup — close modal mid-fetch won't trigger setState on unmount.
  useEffect(() => {
    const ac = new AbortController();
    loadProfessionals(ac.signal);
    return () => ac.abort();
  }, [loadProfessionals]);

  // FIX B1 (2026-05-16): si el servicio tiene exactamente UN profesional asignado en la
  // sucursal, auto-seleccionar ese profesional. Sin esto, el dropdown queda en
  // "Asignación automática" (professionalId=null) y el backend NO puede activar el modo
  // dynamic slots (scope V1 = 1×1 — requiere professionalId resuelto). En empresas dinámicas
  // con un solo profesional + servicio, los AVAILABLE pre-generados fueron soft-deleted al
  // activar dynamic, así que con professionalId=null el cliente veía "no hay turnos".
  // Solo dispara una vez al cargar profesionales por primera vez; si el usuario quita
  // explícitamente la selección (caso multi-prof) no la volvemos a forzar.
  useEffect(() => {
    if (professionals.length === 1 && professionalId == null) {
      onProfessionalChange(professionals[0].id);
    }
    // Intencional: deps solo professionals.length para disparar al "primer load" estable.
    // No incluimos onProfessionalChange para evitar bucle si el padre crea callback nuevo.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [professionals.length]);

  // Transformar slots del API y agenda del usuario a formato de appointments para AdvancedCalendar
  const calendarAppointments = useMemo(() => {
    const appointments = [];
    
    // 1. Agregar slots disponibles del API como appointments con status='AVAILABLE'
    // Estos se mostrarán como slots clickeables en el calendario
    availability.forEach((slot) => {
      const timeStr = typeof slot.time === 'string' 
        ? slot.time.substring(0, 5) 
        : slot.time.substring(0, 5);
      
      // Calcular hora de fin
      const [hours, minutes] = timeStr.split(':').map(Number);
      const endMinutes = hours * 60 + minutes + (slot.durationMinutes || 60);
      const endHours = Math.floor(endMinutes / 60);
      const endMins = endMinutes % 60;
      const endTime = `${endHours.toString().padStart(2, '0')}:${endMins.toString().padStart(2, '0')}`;
      
      appointments.push({
        id: `available-${slot.date}-${timeStr}`,
        date: slot.date,
        start: timeStr,
        end: endTime,
        status: 'AVAILABLE',
        service: service.name,
        availableCount: slot.availableCount || 1,
        isAggregated: slot.isAggregated || false,
        durationMinutes: slot.durationMinutes || 60,
        // Metadata del slot original para el handler
        _slotData: slot,
      });
    });
    
    // 2. Agregar agenda del usuario como appointments reservados
    if (showMyAgenda && myAgenda && myAgenda.length > 0) {
      myAgenda.forEach((event) => {
        const t = event.type || 'APPOINTMENT';
        const idKey = `${t}-${event.id}-${event.date || ''}`;
        appointments.push({
          id: `agenda-${idKey}`,
          date: event.date,
          start: event.startTime,
          end: event.endTime,
          client: event.clientName || (t === 'CUSTOM_EVENT' ? 'Personal' : 'Yo'),
          service: event.serviceName || event.title || (t === 'CUSTOM_EVENT' ? 'Evento personal' : 'Turno'),
          status: event.status || 'CONFIRMED',
          companyName: event.companyName,
          branchName: event.branchName,
          branchAddress: event.branchAddress,
          roomNumber: event.roomNumber,
          professionals: event.professionals || [],
        });
      });
    }
    
    return appointments;
  }, [availability, myAgenda, showMyAgenda, service]);

  // Estado para horarios del profesional
  const [professionalSchedules, setProfessionalSchedules] = useState([]);
  const [loadingSchedules, setLoadingSchedules] = useState(false);

  // F04: loadProfessionalSchedules memoized so useEffect can depend on it cleanly.
  // F05: signal-aware to drop stale schedule data on cleanup.
  const loadProfessionalSchedules = useCallback(async (signal) => {
    try {
      setLoadingSchedules(true);

      // Obtener horarios agregados desde el endpoint público
      const data = await availabilityAPI.getBranchServiceSchedules(
        branchId,
        service.id,
        professionalId
      );

      if (signal?.aborted) return;
      logger.debug('[AvailabilityView] Received schedules', { days: data.schedules?.length || 0 });

      setProfessionalSchedules(data.schedules || []);
    } catch (error) {
      if (signal?.aborted) return;
      logger.error('Error loading professional schedules', error);
      setProfessionalSchedules([]);
    } finally {
      if (!signal?.aborted) setLoadingSchedules(false);
    }
  }, [professionalId, branchId, service.id]);

  // Cargar horarios del profesional (o agregados si es asignación automática).
  // F05: cleanup aborts in-flight fetch when filters change rapidly.
  useEffect(() => {
    const ac = new AbortController();
    loadProfessionalSchedules(ac.signal);
    return () => ac.abort();
  }, [loadProfessionalSchedules]);

  // Calcular schedule desde los slots disponibles y horarios del profesional
  // Formato: {1: {start: '08:00', end: '17:00'}, 2: {...}, ...}
  const calendarSchedule = useMemo(() => {
    const scheduleByWeekday = {};

    // 1. Si hay horarios del profesional, usarlos como base
    if (professionalSchedules && professionalSchedules.length > 0) {
      professionalSchedules.forEach((scheduleItem) => {
        // weekday: 1=Lunes, 2=Martes, ..., 7=Domingo
        const weekdayNum = scheduleItem.weekday;
        if (!weekdayNum || weekdayNum < 1 || weekdayNum > 7) return;

        const startTime = scheduleItem.startTime || scheduleItem.start;
        const endTime = scheduleItem.endTime || scheduleItem.end;
        
        if (startTime && endTime) {
          // Formatear tiempos a HH:MM
          const startStr = typeof startTime === 'string' 
            ? startTime.substring(0, 5) 
            : startTime.substring(0, 5);
          const endStr = typeof endTime === 'string' 
            ? endTime.substring(0, 5) 
            : endTime.substring(0, 5);
          
          // Si ya existe un horario para este día, expandir el rango
          if (scheduleByWeekday[weekdayNum]) {
            if (startStr < scheduleByWeekday[weekdayNum].start) {
              scheduleByWeekday[weekdayNum].start = startStr;
            }
            if (endStr > scheduleByWeekday[weekdayNum].end) {
              scheduleByWeekday[weekdayNum].end = endStr;
            }
          } else {
            scheduleByWeekday[weekdayNum] = {
              start: startStr,
              end: endStr,
            };
          }
        }
      });
      
    }

    // 2. Si no hay horarios del profesional o hay slots disponibles, calcular desde slots
    // Esto asegura que siempre veamos los horarios donde hay disponibilidad
    if (availability && availability.length > 0) {
      availability.forEach((slot) => {
        const date = new Date(slot.date + 'T12:00:00');
        const weekday = date.getDay() === 0 ? 7 : date.getDay(); // 1=Lun, 7=Dom
        const timeStr = typeof slot.time === 'string' 
          ? slot.time.substring(0, 5) 
          : slot.time.substring(0, 5);
        
        // Calcular hora de fin considerando duración
        const [hours, minutes] = timeStr.split(':').map(Number);
        const endMinutes = hours * 60 + minutes + (slot.durationMinutes || 60);
        const endHours = Math.floor(endMinutes / 60);
        const endMins = endMinutes % 60;
        const endTime = `${endHours.toString().padStart(2, '0')}:${endMins.toString().padStart(2, '0')}`;
        
        if (!scheduleByWeekday[weekday]) {
          scheduleByWeekday[weekday] = {
            start: timeStr,
            end: endTime,
          };
        } else {
          // Expandir rango si es necesario
          if (timeStr < scheduleByWeekday[weekday].start) {
            scheduleByWeekday[weekday].start = timeStr;
          }
          if (endTime > scheduleByWeekday[weekday].end) {
            scheduleByWeekday[weekday].end = endTime;
          }
        }
      });
    }

    return scheduleByWeekday;
  }, [availability, professionalSchedules]);

  // Handler para cuando el usuario hace click en un slot disponible del calendario
  const handleCalendarSlotClick = (slotData, type, weekday) => {
    //  FIX ERROR #16: Si es un slot disponible (type='available') o un appointment con status='AVAILABLE' o CONFIRMED con capacidad
    if ((type === 'available' || 
         slotData?.status === 'AVAILABLE' ||
         (slotData?.status === 'CONFIRMED' && slotData?.availableSpaces > 0)) && 
        slotData) {
      // Si el slot tiene _slotData, usar ese directamente (viene del API)
      if (slotData._slotData) {
        const matchingSlot = slotData._slotData;
        
        // Verificar conflictos con agenda
        const hasConflict = showMyAgenda && myAgenda.some((event) => {
          const eventStart = new Date(`${event.date}T${event.startTime}`);
          const eventEnd = new Date(`${event.date}T${event.endTime}`);
          const slotStart = new Date(`${matchingSlot.date}T${matchingSlot.time}`);
          const slotEnd = new Date(slotStart.getTime() + (matchingSlot.durationMinutes || 60) * 60000);
          
          return (slotStart < eventEnd && slotEnd > eventStart);
        });
        
        const conflictingEvent = hasConflict 
          ? myAgenda.find((event) => {
              const eventStart = new Date(`${event.date}T${event.startTime}`);
              const eventEnd = new Date(`${event.date}T${event.endTime}`);
              const slotStart = new Date(`${matchingSlot.date}T${matchingSlot.time}`);
              const slotEnd = new Date(slotStart.getTime() + (matchingSlot.durationMinutes || 60) * 60000);
              
              return (slotStart < eventEnd && slotEnd > eventStart);
            })
          : null;
        
        // Si hideConflicts está activado y hay conflicto, no hacer nada
        if (hideConflicts && hasConflict) {
          return;
        }
        
        onSlotSelect(matchingSlot, hasConflict, conflictingEvent);
        return;
      }
      
      // Fallback: buscar el slot en availability por fecha y hora
      const slotDate = slotData.date || slotData.startDate;
      const slotTime = slotData.start || slotData.startTime || slotData.time;
      
      // Formatear fecha a YYYY-MM-DD
      const dateStr = typeof slotDate === 'string' 
        ? slotDate 
        : slotDate instanceof Date
          ? slotDate.toISOString().split('T')[0]
          : null;
      
      // Formatear hora a HH:MM
      let timeStr = '';
      if (typeof slotTime === 'string') {
        timeStr = slotTime.length === 5 ? slotTime : slotTime.substring(0, 5);
      } else if (slotTime instanceof Date) {
        timeStr = slotTime.toTimeString().substring(0, 5);
      }
      
      if (!dateStr || !timeStr) {
        logger.warn('[AvailabilityView] Could not parse slot data');
        return;
      }
      
      // Buscar el slot en availability
      const matchingSlot = availability.find((slot) => {
        const slotDateStr = typeof slot.date === 'string' 
          ? slot.date 
          : new Date(slot.date).toISOString().split('T')[0];
        const slotTimeStr = typeof slot.time === 'string' 
          ? slot.time.substring(0, 5) 
          : slot.time.substring(0, 5);
        
        return slotDateStr === dateStr && slotTimeStr === timeStr;
      });
      
      if (matchingSlot) {
        // Verificar conflictos con agenda
        const hasConflict = showMyAgenda && myAgenda.some((event) => {
          const eventStart = new Date(`${event.date}T${event.startTime}`);
          const eventEnd = new Date(`${event.date}T${event.endTime}`);
          const slotStart = new Date(`${matchingSlot.date}T${matchingSlot.time}`);
          const slotEnd = new Date(slotStart.getTime() + (matchingSlot.durationMinutes || 60) * 60000);
          
          return (slotStart < eventEnd && slotEnd > eventStart);
        });
        
        const conflictingEvent = hasConflict 
          ? myAgenda.find((event) => {
              const eventStart = new Date(`${event.date}T${event.startTime}`);
              const eventEnd = new Date(`${event.date}T${event.endTime}`);
              const slotStart = new Date(`${matchingSlot.date}T${matchingSlot.time}`);
              const slotEnd = new Date(slotStart.getTime() + (matchingSlot.durationMinutes || 60) * 60000);
              
              return (slotStart < eventEnd && slotEnd > eventStart);
            })
          : null;
        
        // Si hideConflicts está activado y hay conflicto, no hacer nada
        if (hideConflicts && hasConflict) {
          return;
        }
        
        onSlotSelect(matchingSlot, hasConflict, conflictingEvent);
      }
    }
  };

  if (loading) {
    return (
      <div className="availability-view-loading">
        <LoadingSpinnerBlock minHeight="200px" />
      </div>
    );
  }

  return (
    <div className="availability-view">
      {/* Barra de controles */}
      <ControlBar
        service={service}
        professionals={professionals}
        selectedProfessionalId={professionalId}
        viewMode={viewMode}
        showMyAgenda={showMyAgenda}
        hideConflicts={hideConflicts}
        onChangeService={onChangeService}
        onProfessionalChange={onProfessionalChange}
        onViewModeChange={onViewModeChange}
        onShowMyAgendaChange={onShowMyAgendaChange}
        onHideConflictsChange={onHideConflictsChange}
      />

      {/* FIX B4 (2026-05-16): indicador discreto de frescura. Muestra cuándo se actualizó
          la lista de slots. Refetch ocurre cada 60s automáticamente. Si el cliente deja el
          modal abierto un largo rato, este label le da contexto de que la data es fresca. */}
      {refreshedLabel && availability.length > 0 && (
        <div className="av-refresh-indicator" aria-live="polite">
          <span className="av-refresh-indicator__text">{refreshedLabel}</span>
        </div>
      )}

      {/* Service price banner (PV-03) — precio desde prices[] (service.price eliminado Bloque A backend) */}
      {getPriceDisplay(service.prices) !== 'Precio a consultar' && (
        <div className="av-price-banner">
          <span className="av-price-banner__label">
            {service.name} — {service.durationMinutes}min
          </span>
          <span className="av-price-banner__price">
            {getPriceDisplay(service.prices)}
          </span>
        </div>
      )}

      {/* PV-10: Credit balance banner */}
      {creditInfo && creditInfo.canPay && (
        <div className={`av-credit-banner${creditInfo.remainingCredits >= creditInfo.creditCost ? ' av-credit-banner--ok' : ' av-credit-banner--warn'}`}>
          <span className="av-credit-banner__label">
            Este turno cuesta <strong>{creditInfo.creditCost} crédito{creditInfo.creditCost !== 1 ? 's' : ''}</strong>
          </span>
          <span className={creditInfo.remainingCredits >= creditInfo.creditCost ? 'av-credit-banner__count--ok' : 'av-credit-banner__count--warn'}>
            Tenés {creditInfo.remainingCredits}
          </span>
        </div>
      )}

      {/* Vista según modo */}
      {viewMode === 'list' ? (
        <AvailabilityList
          slots={availability}
          myAgenda={myAgenda}
          showMyAgenda={showMyAgenda}
          hideConflicts={hideConflicts}
          onSlotSelect={onSlotSelect}
          emergencyConfig={emergencyConfig}
        />
      ) : (
        <div className="av-calendar-wrapper">
          <AdvancedCalendar
            appointments={calendarAppointments}
            schedule={calendarSchedule}
            onSlotClick={handleCalendarSlotClick}
            defaultView="week"
            canCreate={false}
            canEdit={false}
            canDelete={false}
            canDragDrop={false}
            slotDuration={service.durationMinutes || 60}
            showToolbar={true}
            showModal={false}
            containerHeight="100%"
            storageKeyPrefix="booking_"
            viewContext="booking"
            blockedDates={blockedDates ?? undefined}
            blockedDateLabels={blockedDateLabels ?? undefined}
          />
        </div>
      )}

      {/* Empty state */}
      {!loading && availability.length === 0 && (
        <div className="availability-empty">
          <div className="empty-icon"></div>
          <h3>No hay turnos disponibles</h3>
          <p>No hay turnos disponibles para este servicio en los próximos 30 días</p>
          {service && onOpenWaitlist && (
            <p className="av-empty-hint">
              ¿Querés que te avisemos cuando haya turno?
            </p>
          )}
          <div className="av-empty-actions">
            {professionalId && (
              <button type="button" className="btn-secondary" onClick={() => onProfessionalChange(null)}>
                Quitar filtro de profesional
              </button>
            )}
            {service && onOpenWaitlist && (
              <button
                type="button"
                className="btn-secondary av-btn-waitlist"
                onClick={() => onOpenWaitlist(service, professionals)}
              >
                Anotarme en lista de espera
              </button>
            )}
          </div>
        </div>
      )}
    </div>
  );
};

export default AvailabilityView;

