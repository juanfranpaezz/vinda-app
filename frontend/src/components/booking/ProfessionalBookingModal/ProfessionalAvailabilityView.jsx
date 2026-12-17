import React, { useState, useEffect, useMemo, useCallback } from 'react';
import AvailabilityList from '../BranchBookingModal/AvailabilityView/AvailabilityList';
import AdvancedCalendar from '../../calendar/AdvancedCalendar';
import { clientAPI } from '../../../services/api/clientAPI';
import { publicAvailabilityAPI } from '../../../services/api/publicAvailabilityAPI';
import { publicCompaniesAPI } from '../../../services/api/publicCompaniesAPI';
import { canPayWithCredits, getMyPackagesByCompany } from '../../../services/api/clientCreditAPI';
import { LoadingSpinnerBlock } from '../../ui/LoadingSpinner';
import { showToast } from '../../../utils/showToast';
import { useAuth } from '../../../state/AuthContext';
import logger from '../../../utils/logger';

/**
 * Vista de disponibilidad adaptada para el flujo de Profesional.
 * Usa el endpoint público de appointments AVAILABLE del profesional.
 * 
 * A diferencia de BranchBookingModal/AvailabilityView, este componente:
 * - Llama a publicAvailabilityAPI.getProfessionalAvailability (profesional-first)
 * - No requiere service object obligatorio
 * - Puede filtrar opcionalmente por branchId y serviceId
 * - NO llama a availabilityAPI (autenticado) ni getBranchServiceAvailability
 * 
 * @param {Object} props
 * @param {number} props.professionalId - ID del profesional (REQUERIDO)
 * @param {number|null} props.companyId - ID de la empresa (opcional, para calendar-info Fase 7A)
 * @param {number|null} props.branchId - ID de la sucursal (opcional, null=todas)
 * @param {number|null} props.serviceId - ID del servicio (opcional, null=todos)
 * @param {string|null} props.serviceLabel - Label del servicio para mostrar
 * @param {string} props.viewMode - 'list' | 'calendar'
 * @param {Function} props.setViewMode - Callback cambio de vista
 * @param {boolean} props.showMyAgenda - Mostrar agenda del usuario
 * @param {Function} props.setShowMyAgenda - Callback toggle agenda
 * @param {boolean} props.hideConflicts - Ocultar slots conflictivos
 * @param {Function} props.setHideConflicts - Callback toggle conflictos
 * @param {Function} props.onSlotSelect - Callback al seleccionar slot
 * @param {boolean} props.showChangeService - Mostrar botón cambiar servicio
 * @param {Function} props.onChangeService - Callback cambiar servicio
 * @param {{ id: number, name: string }|null} props.serviceForWaitlist - Servicio para ofrecer lista de espera (vacío = no mostrar)
 * @param {{ id: number, fullName: string }[]} props.professionalsForWaitlist - Profesionales para el modal waitlist
 * @param {Function} props.onOpenWaitlist - Callback al pedir abrir JoinWaitlistModal
 */
const ProfessionalAvailabilityView = ({
  professionalId,
  companyId = null,
  branchId = null,
  serviceId = null,
  serviceLabel = null,
  viewMode = 'list',
  setViewMode,
  showMyAgenda = false,
  setShowMyAgenda,
  hideConflicts = true,
  setHideConflicts,
  onSlotSelect,
  showChangeService = false,
  onChangeService,
  serviceForWaitlist = null,
  professionalsForWaitlist = [],
  onOpenWaitlist = null,
}) => {
  const { user, isAuthenticated } = useAuth();
  const [availability, setAvailability] = useState([]);
  const [myAgenda, setMyAgenda] = useState([]);
  const [loading, setLoading] = useState(false);
  const [loadingAgenda, setLoadingAgenda] = useState(false);
  const [blockedDates, setBlockedDates] = useState(null);
  const [blockedDateLabels, setBlockedDateLabels] = useState(null);

  // PV-10: Credit balance for credit-based services
  const [creditInfo, setCreditInfo] = useState(null);

  useEffect(() => {
    if (!isAuthenticated || !companyId || !serviceId) {
      setCreditInfo(null);
      return;
    }
    const checkCredits = async () => {
      try {
        const res = await canPayWithCredits(companyId, serviceId);
        const canPay = res === true || (res && res.canPay === true);
        if (canPay) {
          const pkgsRes = await getMyPackagesByCompany(companyId);
          const pkgs = Array.isArray(pkgsRes) ? pkgsRes : (pkgsRes?.data || []);
          const totalRemaining = pkgs.reduce((sum, p) => sum + (p.remainingCredits || 0), 0);
          const creditCost = (res && typeof res === 'object' && res.creditCost) || 1;
          setCreditInfo({ canPay: true, creditCost, remainingCredits: totalRemaining });
        } else {
          setCreditInfo(null);
        }
      } catch {
        setCreditInfo(null);
      }
    };
    checkCredits();
  }, [isAuthenticated, companyId, serviceId]);

  // Validación de props requeridas
  if (!professionalId) {
    logger.error('[ProfessionalAvailabilityView] professionalId is required');
    return (
      <div className="availability-view-error">
        <p>Error: ID del profesional es requerido</p>
      </div>
    );
  }

  // Cargar disponibilidad al montar o cambiar filtros
  useEffect(() => {
    loadAvailability();
  }, [professionalId, branchId, serviceId]);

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
    loadCalendarInfo(startDate.toISOString().split('T')[0], endDate.toISOString().split('T')[0]);
  }, [loadCalendarInfo]);

  // Cargar agenda del usuario si está activado
  useEffect(() => {
    if (showMyAgenda && user) {
      loadMyAgenda();
    }
  }, [showMyAgenda, user]);

  const loadAvailability = async () => {
    try {
      setLoading(true);
      
      // Calcular rango de fechas (próximos 30 días)
      const startDate = new Date();
      const endDate = new Date();
      endDate.setDate(endDate.getDate() + 30);

      // Llamar al endpoint público de appointments disponibles del profesional
      const data = await publicAvailabilityAPI.getProfessionalAvailability(
        professionalId,
        startDate.toISOString().split('T')[0],
        endDate.toISOString().split('T')[0],
        branchId // null = todas las sucursales
      );

      // Filtrar por serviceId si está especificado
      let filteredData = data || [];
      if (serviceId && filteredData.length > 0) {
        filteredData = filteredData.filter(apt => apt.serviceId === serviceId);
      }
      
      // Transformar AvailableAppointmentDTO a formato de slot para AvailabilityList
      const slots = filteredData.map(apt => ({
        date: apt.startAt.split('T')[0], // "2026-02-10"
        time: apt.startAt.split('T')[1].substring(0, 5), // "10:00"
        durationMinutes: apt.durationMinutes || 60,
        availableCount: apt.availableCapacity || 1,
        isAggregated: false,
        // Metadata completa del appointment
        appointmentId: apt.appointmentId,
        professionalId: apt.professionalId,
        professionalName: apt.professionalName,
        branchId: apt.branchId,
        branchName: apt.branchName,
        branchAddress: apt.branchAddress,
        // Multi-TZ V1.0: la TZ del negocio viaja con el slot para que SlotCard renderice
        // dual cuando el browser del cliente esté en otra zona (Laura BA / cliente USA).
        branchTimezone: apt.branchTimezone,
        roomId: apt.roomId,
        roomName: apt.roomName,
        serviceId: apt.serviceId,
        serviceName: apt.serviceName,
        modality: apt.modality,
        startAt: apt.startAt,
        endAt: apt.endAt,
        // Configuración de emergencia (última hora) para paso intermedio y badge
        allowEmergencyBooking: apt.allowEmergencyBooking,
        minHoursBeforeCancel: apt.minHoursBeforeCancel,
        emergencySurcharge: apt.emergencySurcharge,
        emergencyAutoApprove: apt.emergencyAutoApprove,
      }));

      setAvailability(slots);
    } catch (error) {
      logger.error('[ProfessionalAvailabilityView] Error loading availability', error);
      showToast('Error al cargar disponibilidad', 'error');
      setAvailability([]);
    } finally {
      setLoading(false);
    }
  };

  const loadMyAgenda = async () => {
    try {
      setLoadingAgenda(true);
      
      const startDate = new Date();
      const endDate = new Date();
      endDate.setDate(endDate.getDate() + 30);

      const data = await clientAPI.getAgenda(
        startDate.toISOString().split('T')[0],
        endDate.toISOString().split('T')[0]
      );

      setMyAgenda(data.events || []);
    } catch (error) {
      logger.error('[ProfessionalAvailabilityView] Error loading agenda', error);
      setMyAgenda([]);
    } finally {
      setLoadingAgenda(false);
    }
  };

  // Transformar slots del API y agenda del usuario a formato de appointments para AdvancedCalendar
  const calendarAppointments = useMemo(() => {
    const appointments = [];
    
    // 1. Agregar slots disponibles del API como appointments con status='AVAILABLE'
    availability.forEach((slot) => {
      const timeStr = slot.time;
      
      // Calcular hora de fin
      const [hours, minutes] = timeStr.split(':').map(Number);
      const endMinutes = hours * 60 + minutes + (slot.durationMinutes || 60);
      const endHours = Math.floor(endMinutes / 60);
      const endMins = endMinutes % 60;
      const endTime = `${endHours.toString().padStart(2, '0')}:${endMins.toString().padStart(2, '0')}`;
      
      appointments.push({
        id: `available-${slot.date}-${timeStr}-${slot.appointmentId}`,
        date: slot.date,
        start: timeStr,
        end: endTime,
        status: 'AVAILABLE',
        service: slot.serviceName || serviceLabel || 'Servicio',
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
  }, [availability, myAgenda, showMyAgenda, serviceLabel]);

  // Calcular schedule desde los slots disponibles
  const calendarSchedule = useMemo(() => {
    const scheduleByWeekday = {};

    if (availability && availability.length > 0) {
      availability.forEach((slot) => {
        const date = new Date(slot.date + 'T12:00:00');
        const weekday = date.getDay() === 0 ? 7 : date.getDay(); // 1=Lun, 7=Dom
        const timeStr = slot.time;
        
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
  }, [availability]);

  // Handler para cuando el usuario hace click en un slot disponible
  const handleSlotClick = (slotData, type, weekday) => {
    //  FIX ERROR #16: Si es un slot disponible (AVAILABLE o CONFIRMED con capacidad)
    if ((type === 'available' ||
         slotData?.status === 'AVAILABLE' ||
         (slotData?.status === 'CONFIRMED' && slotData?.availableSpaces > 0)) &&
        slotData) {
      // Bug 3a: Block clicks on past slots (today's past times)
      const slotDate = slotData._slotData?.date || slotData.date || slotData.startDate;
      const slotTime = slotData._slotData?.time || slotData.start || slotData.startTime || slotData.time;
      const dateStr = typeof slotDate === 'string'
        ? (slotDate.includes('T') ? slotDate.split('T')[0] : slotDate)
        : slotDate instanceof Date ? slotDate.toISOString().split('T')[0] : null;
      const timeStr = typeof slotTime === 'string'
        ? (slotTime.length === 5 ? slotTime : slotTime.substring(0, 5))
        : slotTime instanceof Date ? slotTime.toTimeString().substring(0, 5) : null;
      if (dateStr && timeStr) {
        const slotDateTime = new Date(`${dateStr}T${timeStr}:00`);
        if (slotDateTime <= new Date()) {
          return; // Slot is in the past, do nothing
        }
      }
      // Si el slot tiene _slotData, usar ese directamente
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
      const fbSlotDate = slotData.date || slotData.startDate;
      const fbSlotTime = slotData.start || slotData.startTime || slotData.time;

      const fbDateStr = typeof fbSlotDate === 'string'
        ? fbSlotDate
        : fbSlotDate instanceof Date
          ? fbSlotDate.toISOString().split('T')[0]
          : null;

      let fbTimeStr = '';
      if (typeof fbSlotTime === 'string') {
        fbTimeStr = fbSlotTime.length === 5 ? fbSlotTime : fbSlotTime.substring(0, 5);
      } else if (fbSlotTime instanceof Date) {
        fbTimeStr = fbSlotTime.toTimeString().substring(0, 5);
      }

      if (!fbDateStr || !fbTimeStr) {
        logger.error('[ProfessionalAvailabilityView] Could not parse slot data');
        return;
      }

      const matchingSlot = availability.find((slot) => {
        const slotDateMatches = slot.date === fbDateStr;
        const slotTimeVal = slot.time || slot.startTime;
        const slotTimeMatches = slotTimeVal === fbTimeStr || (slotTimeVal && slotTimeVal.substring(0, 5) === fbTimeStr);
        return slotDateMatches && slotTimeMatches;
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
      } else {
        logger.warn('[ProfessionalAvailabilityView] No matching slot found in availability array');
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
      {/* Barra de controles simplificada */}
      <div className="availability-view-controls">
        <div className="controls-left">
          {serviceLabel && (
            <div className="service-label">
              <strong>Servicio:</strong> {serviceLabel}
            </div>
          )}
          {showChangeService && onChangeService && (
            <button 
              className="btn-secondary btn-sm"
              onClick={onChangeService}
            >
              Cambiar filtros
            </button>
          )}
        </div>
        
        <div className="controls-right">
          {/* Toggle vista */}
          <div className="view-toggle">
            <button
              className={`btn-icon ${viewMode === 'list' ? 'active' : ''}`}
              onClick={() => setViewMode('list')}
              title="Vista lista"
            >
              
            </button>
            <button
              className={`btn-icon ${viewMode === 'calendar' ? 'active' : ''}`}
              onClick={() => setViewMode('calendar')}
              title="Vista calendario"
            >
              
            </button>
          </div>
          
          {/* Toggle mi agenda */}
          {user && (
            <label className="checkbox-label">
              <input
                type="checkbox"
                checked={showMyAgenda}
                onChange={(e) => setShowMyAgenda(e.target.checked)}
              />
              Mi agenda
            </label>
          )}
          
          {/* Toggle ocultar conflictos */}
          <label className="checkbox-label">
            <input
              type="checkbox"
              checked={hideConflicts}
              onChange={(e) => setHideConflicts(e.target.checked)}
            />
            Ocultar superposiciones
          </label>
        </div>
      </div>

      {/* PV-10: Credit balance banner */}
      {creditInfo && creditInfo.canPay && (() => {
        const hasEnough = creditInfo.remainingCredits >= creditInfo.creditCost;
        return (
          <div className={`pav-credit-banner ${hasEnough ? 'pav-credit-banner--ok' : 'pav-credit-banner--low'}`}>
            <span className="pav-credit-banner__label">
              Este turno cuesta <strong>{creditInfo.creditCost} crédito{creditInfo.creditCost !== 1 ? 's' : ''}</strong>
            </span>
            <span className={hasEnough ? 'pav-credit-banner__count--ok' : 'pav-credit-banner__count--low'}>
              Tenés {creditInfo.remainingCredits}
            </span>
          </div>
        );
      })()}

      {/* Vista según modo */}
      {viewMode === 'list' ? (
        <AvailabilityList
          slots={availability}
          myAgenda={myAgenda}
          showMyAgenda={showMyAgenda}
          hideConflicts={hideConflicts}
          onSlotSelect={onSlotSelect}
          emergencyConfig={availability.length > 0 && availability[0].minHoursBeforeCancel != null ? {
            allowEmergencyBooking: availability[0].allowEmergencyBooking,
            minHoursBeforeCancel: availability[0].minHoursBeforeCancel,
            emergencySurcharge: availability[0].emergencySurcharge,
            emergencyAutoApprove: availability[0].emergencyAutoApprove,
          } : null}
        />
      ) : (
        <div className="availability-calendar-wrapper pav-calendar-wrapper">
          <AdvancedCalendar
            appointments={calendarAppointments}
            schedule={calendarSchedule}
            onSlotClick={handleSlotClick}
            defaultView="week"
            canCreate={false}
            canEdit={false}
            canDelete={false}
            canDragDrop={false}
            slotDuration={60}
            showToolbar={true}
            showModal={false}
            containerHeight="100%"
            storageKeyPrefix="professional_booking_"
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
          <p>No hay turnos disponibles{serviceLabel ? ` para ${serviceLabel}` : ''} en los próximos 30 días</p>
          {serviceForWaitlist && onOpenWaitlist && (
            <p className="pav-waitlist-hint">
              ¿Querés que te avisemos cuando haya turno?
            </p>
          )}
          <div className="pav-empty-actions">
            {showChangeService && onChangeService && (
              <button type="button" className="btn-secondary" onClick={onChangeService}>
                Cambiar filtros
              </button>
            )}
            {serviceForWaitlist && onOpenWaitlist && (
              <button
                type="button"
                className="btn-secondary pav-waitlist-btn"
                onClick={onOpenWaitlist}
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

export default ProfessionalAvailabilityView;

