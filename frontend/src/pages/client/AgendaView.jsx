import React, { useEffect, useMemo, useCallback, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../../state/AuthContext';
import PhoneBanner, { isPhoneBannerDismissed } from '../../components/auth/PhoneBanner';
import { useProfessional } from '../../state/ProfessionalContext';
import { useClient } from '../../state/ClientContext';
import { useFamilyContextOptional } from '../../state/FamilyContext';
import AdvancedCalendar from '../../components/calendar/AdvancedCalendar';
import AppointmentDetailModal from '../../components/owner/AppointmentDetailModal';
import PersonalEventModal from '../../components/client/PersonalEventModal';
import ClientRescheduleModal from '../../components/client/ClientRescheduleModal';
import FeedbackModal from '../../components/client/FeedbackModal';
import { loadAllAppointmentsCoordinated, combineAndDeduplicateAppointments } from '../../utils/appointmentLoaders';
import { professionalAPI } from '../../services/api/professionalAPI';
import { clientAPI } from '../../services/api/clientAPI';
import { checkFeedbackEligibility } from '../../services/api/ratingAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import { Lock, CheckCircle, Eye, X } from 'lucide-react';
import { useCalendarColors } from '../../state/CalendarColorContext';
import { resolveAppointmentCalendarColor, resolvePersonalCalendarColor } from '../../utils/calendarColorPrefs';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import { useAIScreenContext } from '../../hooks/useAIScreenContext';
import './AgendaView.css';

/**
 * Vista de calendario para todos los usuarios.
 * Muestra turnos en formato calendario usando el nuevo componente AdvancedCalendar.
 * 
 * Si el usuario es profesional:
 * - Muestra turnos como profesional (appointments gestionados)
 * - Muestra turnos como cliente (appointments solicitados)
 * - Muestra horarios de trabajo de TODAS las empresas (para ver disponibilidad)
 * 
 * Si solo es cliente:
 * - Muestra solo sus turnos como cliente
 */
const AgendaView = () => {
  useAIScreenContext({ screen: 'appointments', filter: 'upcoming' });
  const navigate = useNavigate();
  const { isProfessional, user } = useAuth();
  const {
    appointments: professionalAppointments,
    loadAppointments: loadProfessionalAppointments,
    schedule,
    professionalProfile: profile,
    loadProfile,
  } = useProfessional();
  
  const {
    appointments: ClientAppointments,
    loadAppointments: loadClientAppointments,
    cancelAppointment,
  } = useClient();

  // ── Calendario familiar (opcional: no rompe si aún no hay FamilyProvider en el árbol) ──
  const {
    activeMember,
    familyMemberAppointments,
    loadActiveMemberAppointments,
    loadingAppointments: loadingFamilyAppointments,
    selectActiveMember,
  } = useFamilyContextOptional();

  const { settings: calendarColorSettings } = useCalendarColors();

  // Cuando cambia el familiar activo, cargar sus turnos para los próximos 4 meses
  useEffect(() => {
    if (activeMember) {
      const start = new Date();
      start.setMonth(start.getMonth() - 1);
      const end = new Date();
      end.setMonth(end.getMonth() + 3);
      const fmt = (d) => d.toISOString().split('T')[0];
      loadActiveMemberAppointments(fmt(start), fmt(end));
    }
  }, [activeMember, loadActiveMemberAppointments]);
  // ─────────────────────────────────────────────────────────────────────────

  const [allCompanySchedules, setAllCompanySchedules] = useState([]);
  const [loadingSchedules, setLoadingSchedules] = useState(false);
  const [loadingInitial, setLoadingInitial] = useState(true);
  
  // Estado para modal de detalles
  const [selectedAppointment, setSelectedAppointment] = useState(null);
  const [showDetailModal, setShowDetailModal] = useState(false);

  // Eventos personales (expandidos vía GET /client/agenda, type CUSTOM_EVENT)
  const [personalAgendaInstances, setPersonalAgendaInstances] = useState([]);
  const [personalModalOpen, setPersonalModalOpen] = useState(false);
  const [personalModalMode, setPersonalModalMode] = useState('create');
  const [personalModalEventId, setPersonalModalEventId] = useState(null);
  const [personalModalInitial, setPersonalModalInitial] = useState({
    date: null,
    startTime: null,
    endTime: null,
  });

  // Estado para modal de reagendamiento de turno (cliente)
  const [rescheduleModalOpen, setRescheduleModalOpen] = useState(false);
  const [rescheduleAppointment, setRescheduleAppointment] = useState(null);

  // ── Banner de teléfono post-OAuth ────────────────────────────────────────
  const [showPhoneBanner, setShowPhoneBanner] = useState(() => {
    if (isPhoneBannerDismissed()) return false;
    return sessionStorage.getItem('vinda_show_phone_banner') === '1';
  });

  const handlePhoneSave = useCallback(async (phone) => {
    await clientAPI.updateProfile({ phone });
    sessionStorage.removeItem('vinda_show_phone_banner');
    setShowPhoneBanner(false);
  }, []);

  const handlePhoneBannerDismiss = useCallback(() => {
    sessionStorage.removeItem('vinda_show_phone_banner');
    setShowPhoneBanner(false);
  }, []);

  // ── Empty state banner (first-open only) ─────────────────────────────────
  // [UX-LOCK] CEO 2026-05-09: banner "¡Todavía no tenés turnos!" solo se muestra
  // una vez (primera apertura). localStorage persiste por dispositivo/browser.
  // Si el usuario borra localStorage → banner vuelve a aparecer (aceptable, mejora
  // futura sería flag server-side en UserAccount). Key: vinda_client_agenda_empty_state_seen.
  // R-46: Invariante localStorage — la key se setea una vez al montar (useEffect) y
  // nunca se borra programáticamente, de modo que siempre que exista = ya vio el banner.
  const [showEmptyStateBanner] = useState(
    () => !localStorage.getItem('vinda_client_agenda_empty_state_seen')
  );

  // Marcar banner como visto en localStorage al montar, si corresponde mostrarlo.
  // useEffect (no inline en render) para evitar side-effects en fase de render (React StrictMode).
  useEffect(() => {
    if (showEmptyStateBanner) {
      localStorage.setItem('vinda_client_agenda_empty_state_seen', '1');
    }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []); // Intencional: solo al montar. showEmptyStateBanner es constante (useState sin setter).

  // Feedback in-app modal ─────────────────────────────────────────────────
  const [feedbackModalOpen, setFeedbackModalOpen] = useState(false);
  const [feedbackAppointment, setFeedbackAppointment] = useState(null);
  const [feedbackGoogleUrl, setFeedbackGoogleUrl] = useState(null);

  useEffect(() => {
    // Trigger delayed: esperar que la página cargue antes de mostrar el modal
    const timer = setTimeout(async () => {
      try {
        const data = await checkFeedbackEligibility();
        if (data?.eligible) {
          setFeedbackAppointment({
            id: data.appointmentId,
            professionalName: data.professionalName ?? null,
            serviceName: data.serviceName ?? null,
          });
          setFeedbackGoogleUrl(data.googleReviewUrl ?? null);
          setFeedbackModalOpen(true);
        }
      } catch {
        // Silencioso: no interrumpir la experiencia si falla
      }
    }, 2500); // 2.5s delay para no competir con el loading inicial
    return () => clearTimeout(timer);
  }, []); // Solo al montar la página

  //  CRITICAL FIX: Cargar profile si es profesional y no está cargado
  useEffect(() => {
    if (isProfessional && !profile && loadProfile) {
      logger.debug('[AgendaView] Loading professional profile...');
      loadProfile();
    }
  }, [isProfessional, profile, loadProfile]);

  /**
   * Carga coordinada de appointments.
   *  FIX: Evita race conditions usando función helper reutilizable.
   */
  const loadAppointmentsCoordinated = useCallback(async () => {
    if (isProfessional) {
      await loadAllAppointmentsCoordinated(
        loadProfessionalAppointments,
        loadClientAppointments,
        { showToastOnError: true, logErrors: true }
      );
    } else {
      // Si solo es cliente, cargar solo appointments como cliente
      try {
        await loadClientAppointments();
      } catch (error) {
        logger.error('[AgendaView] Error cargando appointments como cliente:', error);
      }
    }
  }, [isProfessional, loadProfessionalAppointments, loadClientAppointments]);

  const loadPersonalAgendaInstances = useCallback(async () => {
    if (activeMember) {
      setPersonalAgendaInstances([]);
      return;
    }
    const start = new Date();
    start.setMonth(start.getMonth() - 1);
    const end = new Date();
    end.setMonth(end.getMonth() + 3);
    const fmt = (d) => d.toISOString().split('T')[0];
    try {
      const data = await clientAPI.getAgenda(fmt(start), fmt(end));
      const ev = (data.events || []).filter((e) => e.type === 'CUSTOM_EVENT');
      setPersonalAgendaInstances(ev);
    } catch (err) {
      logger.error('[AgendaView] Error cargando eventos personales:', err);
      setPersonalAgendaInstances([]);
    }
  }, [activeMember]);

  useEffect(() => {
    loadPersonalAgendaInstances();
  }, [loadPersonalAgendaInstances]);

  // Cargar turnos al iniciar (solo una vez)
  //  FIX: Usar useRef para evitar loops infinitos por cambios en loadAppointmentsCoordinated
  const hasLoadedInitialData = React.useRef(false);
  useEffect(() => {
    if (!hasLoadedInitialData.current) {
      hasLoadedInitialData.current = true;
      loadAppointmentsCoordinated().finally(() => setLoadingInitial(false));
    }
  }, [loadAppointmentsCoordinated]);

  // Si es profesional, cargar también horarios de todas las empresas
  useEffect(() => {
    const loadProfessionalSchedules = async () => {
      if (!isProfessional) return;
      
      setLoadingSchedules(true);
      try {
        const today = new Date();
        const startDate = new Date(today);
        startDate.setMonth(today.getMonth() - 1);
        const endDate = new Date(today);
        endDate.setMonth(today.getMonth() + 3);

        const startDateStr = startDate.toISOString().split('T')[0];
        const endDateStr = endDate.toISOString().split('T')[0];

        logger.debug('[AgendaView] Fetching professional schedules for client view');
        const schedules = await professionalAPI.getAllSchedules(startDateStr, endDateStr);
        setAllCompanySchedules(schedules || []);
      } catch (error) {
        logger.error('[AgendaView] Error loading professional schedules:', error);
        setAllCompanySchedules([]);
      } finally {
        setLoadingSchedules(false);
      }
    };

    loadProfessionalSchedules();
  }, [isProfessional]);

  // Generar appointments "informativos" desde horarios de trabajo (solo para profesionales)
  const workScheduleAppointments = useMemo(() => {
    if (!isProfessional || !allCompanySchedules || allCompanySchedules.length === 0) return [];
    
    const appointments = [];
    const now = new Date();
    const start = new Date(now);
    start.setMonth(now.getMonth() - 1);
    const end = new Date(now);
    end.setMonth(now.getMonth() + 3);
    
    const dayNameToNumber = {
      'MONDAY': 1, 'TUESDAY': 2, 'WEDNESDAY': 3, 'THURSDAY': 4,
      'FRIDAY': 5, 'SATURDAY': 6, 'SUNDAY': 7
    };
    
    // Función helper para convertir weekday (string o número) a número ISO
    const normalizeWeekday = (weekday) => {
      if (typeof weekday === 'number') return weekday;
      if (typeof weekday === 'string') return dayNameToNumber[weekday.toUpperCase()] || null;
      return null;
    };
    
    allCompanySchedules.forEach(companySchedule => {
      const companyColor = companySchedule.company?.color || '#94a3b8'; // Gris por defecto
      const companyName = companySchedule.company?.name || 'Trabajo';
      
      // Solo horarios propios y de salas (no appointments reales, ya están en professionalAppointments)
      if (companySchedule.professionalSchedules) {
        for (let date = new Date(start); date <= end; date.setDate(date.getDate() + 1)) {
          const dayOfWeek = date.getDay() === 0 ? 7 : date.getDay();
          const weekdayName = Object.keys(dayNameToNumber).find(k => dayNameToNumber[k] === dayOfWeek);
          const dateStr = date.toISOString().split('T')[0];
          
          companySchedule.professionalSchedules.forEach(schedule => {
            // Normalizar weekday del schedule
            const scheduleWeekday = normalizeWeekday(schedule.weekday);
            if (scheduleWeekday === weekdayName) {
              appointments.push({
                id: `work-prof-${schedule.id}-${dateStr}`,
                date: dateStr,
                startAt: `${dateStr}T${schedule.startTime}:00`,
                endAt: `${dateStr}T${schedule.endTime}:00`,
                start: schedule.startTime,
                end: schedule.endTime,
                title: ` Horario de Trabajo - ${companyName}`,
                clientName: 'No disponible para reservas',
                service: 'Horario laboral',
                status: 'work-schedule',
                color: companyColor,
                opacity: 0.2,
                isWorkSchedule: true,
              });
            }
          });
        }
      }
      
      if (companySchedule.roomScheduleAssignments) {
        for (let date = new Date(start); date <= end; date.setDate(date.getDate() + 1)) {
          const dayOfWeek = date.getDay() === 0 ? 7 : date.getDay();
          const weekdayName = Object.keys(dayNameToNumber).find(k => dayNameToNumber[k] === dayOfWeek);
          const dateStr = date.toISOString().split('T')[0];
          
          companySchedule.roomScheduleAssignments.forEach(assignment => {
            // Normalizar daysOfWeek del assignment
            const daysOfWeekNames = assignment.daysOfWeek?.map(d => {
              if (typeof d === 'string') return d.toUpperCase();
              if (typeof d === 'number') {
                // Convertir número a nombre
                return Object.keys(dayNameToNumber).find(k => dayNameToNumber[k] === d);
              }
              return null;
            }).filter(Boolean) || [];
            
            if (daysOfWeekNames.includes(weekdayName)) {
              appointments.push({
                id: `work-room-${assignment.templateId}-${dateStr}`,
                date: dateStr,
                startAt: `${dateStr}T${assignment.startTime}:00`,
                endAt: `${dateStr}T${assignment.endTime}:00`,
                start: assignment.startTime,
                end: assignment.endTime,
                title: ` Trabajo - ${companyName} (${assignment.room?.name})`,
                clientName: 'No disponible para reservas',
                service: 'Horario laboral',
                status: 'work-schedule',
                color: companyColor,
                opacity: 0.2,
                isWorkSchedule: true,
              });
            }
          });
        }
      }
    });
    
    return appointments;
  }, [isProfessional, allCompanySchedules]);

  //  CRITICAL FIX (TDZ): mapPersonalAgendaToCalendar MUST be declared BEFORE
  // the appointments useMemo that references it. const is not hoisted — declaring
  // it after causes "Cannot access 'de' before initialization" in production (Terser).
  const mapPersonalAgendaToCalendar = useCallback(
    (e) => {
      const st = typeof e.startTime === 'string' ? e.startTime.substring(0, 5) : e.startTime;
      const et = typeof e.endTime === 'string' ? e.endTime.substring(0, 5) : e.endTime;
      const title = e.title || 'Evento';
      return {
        id: `pe-${e.id}-${e.date}`,
        personalEventSeriesId: e.id,
        date: e.date,
        start: st,
        end: et,
        startAt: `${e.date}T${st}:00`,
        endAt: `${e.date}T${et}:00`,
        startTime: e.startTime,
        endTime: e.endTime,
        service: title,
        title,
        client: 'Personal',
        status: 'CONFIRMED',
        isExisting: true,
        isPersonalEvent: true,
        personalPriority: e.priority,
        customColor: resolvePersonalCalendarColor(e.priority, calendarColorSettings),
      };
    },
    [calendarColorSettings]
  );

  // Combinar turnos como profesional y como cliente si es profesional
  const appointments = useMemo(() => {
    const personalMapped =
      !activeMember && personalAgendaInstances.length > 0
        ? personalAgendaInstances.map(mapPersonalAgendaToCalendar)
        : [];

    //  HELPER: Transformar appointments del backend al formato del calendario
    const transformAppointment = (apt) => {
      if (!apt) return null;
      
      //  FIX: Validar que tenga campos mínimos requeridos
      if (!apt.date) {
        logger.warn('[AgendaView] Appointment sin date', apt);
        return null;
      }
      
      // Si ya tiene el formato correcto, retornar tal cual
      if (apt.start && apt.end && apt.startAt && apt.endAt) return apt;
      
      //  FIX: Transformar formato backend (date + startTime + endTime) a formato calendario (date + start + end)
      const normalizeTime = (time) => {
        if (!time) return '00:00';
        // Si es objeto Time de Java, convertir a string
        if (typeof time === 'object' && time.hour !== undefined) {
          const h = String(time.hour).padStart(2, '0');
          const m = String(time.minute || 0).padStart(2, '0');
          return `${h}:${m}`;
        }
        // Si tiene formato HH:mm:ss, quitar segundos
        if (typeof time === 'string' && time.split(':').length === 3) {
          return time.substring(0, 5);
        }
        // Si tiene formato HH:mm, dejarlo
        return String(time);
      };
      
      const startNormalized = normalizeTime(apt.startTime || apt.start);
      const endNormalized = normalizeTime(apt.endTime || apt.end);
      
      const result = {
        // Agregar campos que el calendario espera
        start: startNormalized,
        end: endNormalized,
        // Construir ISO completo para compatibilidad
        startAt: `${apt.date}T${startNormalized}:00`,
        endAt: `${apt.date}T${endNormalized}:00`,
        //  CRÍTICO: Preservar TODOS los campos originales AL FINAL (no sobrescribir)
        ...apt,
        //  Mantener campos de tiempo porque ...apt puede sobrescribirlos
        startTime: apt.startTime,
        endTime: apt.endTime,
      };

      // ── Modo privado: marcar el slot para renderizado anónimo ─────────────
      // El backend ya devuelve los datos anonimizados (serviceName="Turno privado", etc.)
      // pero además marcamos isPrivateSlot para bloquear el modal y usar estilo gris.
      if (activeMember?.isPrivate) {
        result.isPrivateSlot = true;
      }

      // ── Indicador visual para turnos de gestión familiar ─────────────────
      if (!result.isPrivateSlot && apt.bookedForFamilyMemberName) {
        const bookedByMe = !apt.bookedByUserId || String(apt.bookedByUserId) === String(user?.id);
        if (bookedByMe) {
          // Soy el tutor que reservó para un familiar
          result.familyTag = `Para ${apt.bookedForFamilyMemberName}`;
        } else {
          // Soy el familiar con cuenta propia (cuenta fantasma)
          result.familyTag = `Reservado por ${apt.bookedByUserName || 'tutor'}`;
          result.isGhostAppointment = true;
        }
      }

      // PO §26 — colores por tipo (no pisar horarios laborales, disponibles para reservar ni preview)
      const isWork = result.isWorkSchedule || result.status === 'work-schedule';
      if (
        !result.isPrivateSlot &&
        !isWork &&
        !result.isPersonalEvent &&
        !result.isPreview &&
        result.status !== 'AVAILABLE' &&
        result.status !== 'available-slot'
      ) {
        result.customColor = resolveAppointmentCalendarColor(result, calendarColorSettings);
      }

      return result;
    };
    
    // ── Modo "ver calendario de familiar" ──────────────────────────────────
    if (activeMember) {
      const familyAppts = Array.isArray(familyMemberAppointments) ? familyMemberAppointments : [];
      return familyAppts.map(transformAppointment).filter(Boolean);
    }

    if (isProfessional) {
      // Si es profesional, combinar:
      // 1. Turnos como profesional (appointments gestionados)
      // 2. Turnos como cliente (appointments solicitados)
      // 3. Horarios de trabajo (informativos, muy transparentes)
      const combined = combineAndDeduplicateAppointments(
        professionalAppointments,
        ClientAppointments,
        { priority: 'professional' }
      );
      
      // Agregar horarios de trabajo al final
      const filteredCombined = combined
        .map(transformAppointment)
        .filter(Boolean);
      return [...workScheduleAppointments, ...filteredCombined, ...personalMapped];
    } else {
      // Si solo es cliente, mostrar solo turnos confirmados/pendientes
      const clientAppts = Array.isArray(ClientAppointments) ? ClientAppointments : [];
      const transformed = clientAppts
        .map(transformAppointment)
        .filter(Boolean);
      return [...transformed, ...personalMapped];
    }
  }, [
    activeMember,
    familyMemberAppointments,
    isProfessional,
    professionalAppointments,
    ClientAppointments,
    workScheduleAppointments,
    personalAgendaInstances,
    mapPersonalAgendaToCalendar,
    calendarColorSettings,
  ]);

  // Convertir schedule del profesional a lista por weekday
  const availability = useMemo(() => {
    if (!Array.isArray(schedule) || schedule.length === 0) return [];

    return schedule
      .filter((s) => s.isActive)
      .map((s) => ({
        weekday: s.weekday, // 1=Lun, 2=Mar, ..., 7=Dom
        startTime: s.startTime,
        endTime: s.endTime,
      }));
  }, [schedule]);

  /** Objeto { 1..7: { start, end } } que espera generateCalendarSlots */
  const scheduleObject = useMemo(() => {
    if (activeMember) return {};
    if (!isProfessional) {
      const o = {};
      for (let d = 1; d <= 7; d += 1) {
        o[d] = { start: '00:00', end: '24:00' };
      }
      return o;
    }
    const o = {};
    availability.forEach((s) => {
      o[s.weekday] = { start: s.startTime, end: s.endTime };
    });
    return o;
  }, [activeMember, isProfessional, availability]);

  const refreshCalendarData = useCallback(async () => {
    await loadAppointmentsCoordinated();
    await loadPersonalAgendaInstances();
  }, [loadAppointmentsCoordinated, loadPersonalAgendaInstances]);

  /**
   * Click en cualquier slot del calendario.
   * SIEMPRE hace fetch completo del appointment para tener clientNames,
   * maxCapacity y currentParticipants — luego abre el mismo AppointmentDetailModal
   * independientemente del rol del viewer.
   */
  const handleEventClick = async (event) => {
    // Ignorar bloques informativos de horario laboral (no son turnos)
    if (event?.isWorkSchedule) return;
    // Ignorar slots disponibles (status AVAILABLE sin reserva real)
    if (event?.status === 'AVAILABLE' || event?.status === 'available-slot') return;
    // Modo privado: no se puede abrir el detalle del turno
    if (event?.isPrivateSlot) return;

    if (event?.isPersonalEvent && event.personalEventSeriesId) {
      setPersonalModalMode('edit');
      setPersonalModalEventId(event.personalEventSeriesId);
      setPersonalModalInitial({ date: null, startTime: null, endTime: null });
      setPersonalModalOpen(true);
      return;
    }

    const appointmentId = event.id || event.appointmentId;
    if (!appointmentId) return;

    // Datos básicos como fallback inmediato mientras carga
    const fallbackData = {
      ...event,
      start: event.start || event.startTime,
      end: event.end || event.endTime,
      roomNumber: event.roomNumber || event.roomName,
    };

    try {
      let fullAppointment = null;

      if (isProfessional) {
        try {
          // Profesional: primero intenta con la API de profesional
          fullAppointment = await professionalAPI.getAppointmentById(appointmentId);
        } catch {
          // Si falla (p.ej. el prof va como cliente a ese turno), intenta con la API de cliente
          fullAppointment = await clientAPI.getAppointmentById(appointmentId);
        }
      } else {
        // Cliente puro: usa la API de cliente
        fullAppointment = await clientAPI.getAppointmentById(appointmentId);
      }

      setSelectedAppointment({
        ...fullAppointment,
        start: fullAppointment.startTime,
        end: fullAppointment.endTime,
        roomNumber: fullAppointment.roomName,
      });
      setShowDetailModal(true);
    } catch (error) {
      logger.error('[AgendaView] Error fetching appointment details:', error);
      // Fallback: mostrar lo que tenemos del evento del calendario
      setSelectedAppointment(fallbackData);
      setShowDetailModal(true);
    }
  };
  
  // Manejar cancelación de turno
  const handleCancelAppointment = async (appointment, cancellationReason) => {
    try {
      logger.debug('[AgendaView] Canceling appointment', { id: appointment.id });
      
      // Llamar al API para cancelar
      await cancelAppointment(appointment.id, cancellationReason);
      
      showToast('Turno cancelado exitosamente', 'success');
      
      await refreshCalendarData();
    } catch (error) {
      logger.error('[AgendaView] Error canceling appointment:', error);
      showToast(error.message || 'Error al cancelar el turno', 'error');
      throw error; // Re-throw para que el modal lo maneje
    }
  };
  
  // Manejar cambio de turno
  const handleRescheduleAppointment = (appointment) => {
    logger.debug('[AgendaView] Reschedule appointment', { id: appointment?.id });
    setRescheduleAppointment(appointment);
    setRescheduleModalOpen(true);
  };

  const containerStyle = {
    width: '100%',
    position: 'relative',
    //  FIX: NO usar position fixed, dejar que el layout fluya naturalmente
    // El navbar y subheader están en el flujo normal, el calendario debe ir debajo
    display: 'flex',
    flexDirection: 'column',
    //  FIX: Altura calculada considerando navbar (70px) + subheader (~50px)
    // Si hay subheader visible, será 100vh - 120px, sino 100vh - 70px
    height: 'calc(100vh - 120px)', // Aproximación segura para el caso con subheader
    minHeight: '500px',
    overflow: 'hidden',
    padding: '1rem',
    boxSizing: 'border-box',
  };

  // Sólo se puede gestionar si el familiar es dependiente (gestión completa) y no está en modo privado
  const canManageFamilyCalendar = activeMember ? (activeMember.isDependent && !activeMember.isPrivate) : true;

  const handleCalendarSlotClick = (slotData, type) => {
    if (!activeMember && type === 'available') {
      setPersonalModalMode('create');
      setPersonalModalEventId(null);
      setPersonalModalInitial({
        date: slotData.date || null,
        startTime: slotData.startTime || slotData.start || null,
        endTime: slotData.endTime || slotData.end || null,
      });
      setPersonalModalOpen(true);
      return;
    }
    if (type === 'booked') {
      handleEventClick(slotData);
    }
  };

  return (
    <main style={containerStyle} aria-label="Mi agenda">
      <h1 className="sr-only">Mi agenda</h1>

      {/* Banner de teléfono post-OAuth — solo aparece si el usuario se registró con Google y no tiene teléfono */}
      {showPhoneBanner && (
        <PhoneBanner
          onSave={handlePhoneSave}
          onDismiss={handlePhoneBannerDismiss}
        />
      )}

      {/* Feedback in-app modal — se dispara si el cliente tiene un turno completado sin calificar */}
      {feedbackModalOpen && feedbackAppointment && (
        <FeedbackModal
          appointment={feedbackAppointment}
          googleReviewUrl={feedbackGoogleUrl}
          onClose={() => setFeedbackModalOpen(false)}
          onSuccess={() => setFeedbackModalOpen(false)}
        />
      )}

      {/* Overlay de carga inicial — se muestra solo la primera vez que cargan los turnos */}
      {loadingInitial && (
        <div className="av-loading-overlay">
          <LoadingSpinner size="lg" />
        </div>
      )}

      {/* ── Banner: viendo calendario de familiar ── */}
      {activeMember && (
        <div className={`av-family-banner ${activeMember.isDependent ? 'av-family-banner--dependent' : activeMember.isPrivate ? 'av-family-banner--private' : 'av-family-banner--readonly'}`}>
          <span>
            {activeMember.isDependent ? <CheckCircle className="vinda-icon" size={14} /> : activeMember.isPrivate ? <Lock className="vinda-icon" size={14} /> : <Eye className="vinda-icon" size={14} />}&nbsp;
            Estás viendo el calendario de&nbsp;
            <strong>{activeMember.fullName}</strong>
            {activeMember.isDependent
              ? ' — podés reservar y cancelar turnos a su nombre.'
              : activeMember.isPrivate
                ? ' — modo privado, solo ves los horarios ocupados sin detalles.'
                : ' — solo lectura, no podés gestionar sus turnos.'}
          </span>
          <button
            className="av-family-banner__back-btn"
            onClick={() => {
              selectActiveMember(null);
            }}
          >
            <X className="vinda-icon" size={14} /> Volver a mi calendario
          </button>
        </div>
      )}

      {/* Leyenda solo para profesionales */}
      {isProfessional && allCompanySchedules.length > 0 && (
        <div className="av-pro-legend">
          <div className="av-pro-legend__title">Tu calendario como cliente:</div>
          <div className="av-pro-legend__item">
            <div className="av-pro-legend__swatch av-pro-legend__swatch--work"></div>
            <span>Horarios de trabajo (bloqueados)</span>
          </div>
          <div className="av-pro-legend__item">
            <div className="av-pro-legend__swatch av-pro-legend__swatch--booking"></div>
            <span>Tus reservas como cliente</span>
          </div>
        </div>
      )}

      {/* ── Empty state banner: cliente sin turnos (primera apertura únicamente) ── */}
      {/* [UX-LOCK] CEO 2026-05-09: visible solo si nunca se mostró antes (localStorage flag).
          Post-first-open: el calendario queda limpio sin banner. "+ Evento personal" sigue visible.
          Si no hay turnos Y ya se vio el banner → silencio (no mostrar estado alternativo).
          Invariante R-46: localStorage flag seteado en useEffect al montar; nunca se borra
          programáticamente → existencia de key = usuario ya vio el banner. */}
      {!loadingInitial && !isProfessional && !activeMember && appointments.length === 0 && showEmptyStateBanner && (
        <div className="av-empty-state">
          <div className="av-empty-state__icon"></div>
          <h3 className="av-empty-state__title">
            ¡Todavía no tenés turnos!
          </h3>
          <p className="av-empty-state__text">
            Encontrá un servicio cerca tuyo y reservá tu primer turno en minutos.
          </p>
          <a href="/search" className="av-empty-state__cta">
            Buscar servicios
          </a>
        </div>
      )}

      {!activeMember && (
        <div className="av-personal-actions">
          <button
            type="button"
            onClick={() => {
              setPersonalModalMode('create');
              setPersonalModalEventId(null);
              setPersonalModalInitial({
                date: new Date().toISOString().split('T')[0],
                startTime: '09:00',
                endTime: '10:00',
              });
              setPersonalModalOpen(true);
            }}
            className="av-personal-actions__btn"
          >
            + Evento personal
          </button>
          <span className="av-personal-actions__hint">
            También podés tocar un horario vacío en la grilla para crear uno.
          </span>
        </div>
      )}
      
      {/*  Wrapper para el calendario con flex: 1 para ocupar el espacio restante */}
      <div className="av-calendar-container">
        <AdvancedCalendar
          appointments={appointments}
          schedule={scheduleObject}
          defaultView="week"
          expandAppointmentsAcrossAllDates
          canCreate={!activeMember}
          canEdit={false}
          canDelete={false}
          showToolbar={true}
          showModal={false}
          containerHeight="100%"
          startHour={0}
          endHour={24}
          onEventClick={handleEventClick}
          onSlotClick={activeMember ? handleEventClick : handleCalendarSlotClick}
          onCancelAppointment={canManageFamilyCalendar ? handleCancelAppointment : undefined}
          onRescheduleAppointment={canManageFamilyCalendar ? handleRescheduleAppointment : undefined}
          storageKeyPrefix={activeMember ? `family_${activeMember.id}_` : 'client_'}
          viewContext={activeMember ? 'family' : 'client'}
        />
      </div>
      
      {/* Modal unificado de detalles — mismo para todos los roles */}
      {showDetailModal && selectedAppointment && (
        <AppointmentDetailModal
          appointment={selectedAppointment}
          onClose={() => {
            setShowDetailModal(false);
            setSelectedAppointment(null);
          }}
          onEdit={null}
          onCancel={null}
        />
      )}

      <PersonalEventModal
        open={personalModalOpen}
        onClose={() => {
          setPersonalModalOpen(false);
          setPersonalModalEventId(null);
        }}
        mode={personalModalMode}
        eventId={personalModalEventId}
        initialDate={personalModalInitial.date}
        initialStartTime={personalModalInitial.startTime}
        initialEndTime={personalModalInitial.endTime}
        onSuccess={refreshCalendarData}
      />

      <ClientRescheduleModal
        isOpen={rescheduleModalOpen}
        onClose={() => {
          setRescheduleModalOpen(false);
          setRescheduleAppointment(null);
        }}
        appointment={rescheduleAppointment}
        onSuccess={refreshCalendarData}
      />
    </main>
  );
};

export default AgendaView;

