import React, { useState, useEffect, useMemo, useCallback } from 'react';
import { useAuth } from '../../state/AuthContext';
import { ownerAPI } from '../../services/api/ownerAPI';
import { dynamicSlotsAPI } from '../../services/api/dynamicSlotsAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import AutocompleteSelect from './AutocompleteSelect';
import RoomScheduleViewer from './RoomScheduleViewer';
import AdvancedCalendar from '../calendar/AdvancedCalendar';
import BulkEditView from './BulkEditView';
import ProfessionalConflictModal from './ProfessionalConflictModal';
import ConfirmationSummaryModal from './ConfirmationSummaryModal';
import { createLocalDate, formatLocalDate } from '../../utils/weekdayUtils';

// Sub-components
import useRoomScheduleData from './roomSchedule/useRoomScheduleData';
import AddScheduleForm from './roomSchedule/AddScheduleForm';
import SingleScheduleForm from './roomSchedule/SingleScheduleForm';
import CalendarLegend from './roomSchedule/CalendarLegend';
import MobileDailySlotsList from './roomSchedule/MobileDailySlotsList';
import ServiceWarningModal from './roomSchedule/ServiceWarningModal';
import BatchAssignWarningModal from './roomSchedule/BatchAssignWarningModal';
// REFACTOR B-BE-1 (2026-05-30): viewer dinámico para el tab "Ver Horarios" cuando la sala
// está en modo dinámico. Reemplaza al viewer clásico (que lee AVAILABLE persistidos —
// vacío en dinámico porque ya no se filleean).
import RoomScheduleViewerDynamic from './roomSchedule/RoomScheduleViewerDynamic';
import {
  dateToWeekdayEnum,
  buildSlotsForService,
  buildRoomWindowSlots,
  DYNAMIC_PREVIEW_COLORS,
  getServicePattern,
} from './roomSchedule/roomScheduleUtils';
import './RoomScheduleModal.css';

/**
 * Modal principal para gestión de horarios de sala.
 * ARQUITECTURA SIMPLIFICADA: Trabaja con appointments directamente.
 *
 * 4 tabs:
 * 1. Ver Horarios (calendario visual)
 * 2. Agregar Horarios (formulario + preview recurrente)
 * 3. Horario Único (creación individual)
 * 4. Editar Conjunto (gestión masiva)
 *
 * State lives here and is passed down to sub-components via props + callbacks.
 */
const RoomScheduleModal = ({ isOpen, onClose, room }) => {
  const { currentCompany } = useAuth();
  const [activeTab, setActiveTab] = useState('view');
  const [refreshKey, setRefreshKey] = useState(0);

  // ── Shared data (loaded via hook) ──────────────────────────────────────────
  const {
    blockedDatesSet,
    availableProfessionals,
    professionalServices,
    availableServices,
    existingAppointments,
    reloadExistingAppointments,
  } = useRoomScheduleData({ isOpen, room, currentCompany });

  // R-46 (Bug A, 2026-05-28): Q3=B sticky warning banner REPLACED by batch prompt
  // (CEO vote Q1=Reemplazar 2026-05-28). The earlier inconsistency banner +
  // checkInconsistency effect were removed — that warning made the owner stuck
  // without an actionable path. The new flow surfaces the issue as a prompt
  // (ServiceWarningModal multi-service / multi-professional) AT save time
  // with an "Asignar y continuar" CTA. SENTINEL_SD5_BUGA_2026_05_28.

  // ── Dynamic slots form mode (Q1=A) ────────────────────────────────────────
  // [UX-LOCK] Default OFF — Q2=A 2026-05-26. See AddScheduleForm.jsx comment.
  const [isDynamicMode, setIsDynamicMode] = useState(false);
  // selectedServices: array of { serviceId, slotDurationOverrideMinutes }
  const [selectedServices, setSelectedServices] = useState([]);

  const handleDynamicModeChange = (on) => {
    setIsDynamicMode(on);
    if (!on) {
      // Reset dynamic state when toggling OFF — classic form takes over cleanly.
      setSelectedServices([]);
      // R-46 (SD-6 CEO D1=A 2026-05-29): reset preview filter to 'room' (the
      // "Disponibilidad sala" chip — bare shared window). Reemplaza el legacy
      // 'all' (superposition de todos los servicios) descartado por el CEO el
      // 2026-05-29: "el preview alterna entre chips de servicio uno por vez".
      setPreviewServiceFilter('room');
    }
  };

  const handleServiceToggle = (serviceId) => {
    setSelectedServices(prev => {
      const exists = prev.find(s => s.serviceId === serviceId);
      if (exists) {
        return prev.filter(s => s.serviceId !== serviceId);
      }
      // R-46 (H11 fix 2026-05-29): NaN-safe default override. If the service has no
      // durationMinutes (race condition on availableServices load), fall back to 45.
      // Without this guard the array can hold NaN which propagates to the number input.
      const svc = availableServices.find(s => s.id === serviceId);
      const safeDefault = Number.isFinite(svc?.durationMinutes) && svc.durationMinutes > 0
        ? svc.durationMinutes
        : 45;
      return [...prev, { serviceId, slotDurationOverrideMinutes: safeDefault }];
    });
  };

  const handleServiceDurationChange = (serviceId, minutes) => {
    // R-46 (H11 fix 2026-05-29): clamp + NaN guard. `<input type=number>` can emit
    // NaN (empty/non-numeric value); we drop it rather than persist into state.
    // Also clamp to the same [5..480] range the input declares (defense in depth).
    if (!Number.isFinite(minutes) || minutes <= 0) return;
    const clamped = Math.min(480, Math.max(5, minutes));
    setSelectedServices(prev =>
      prev.map(s => s.serviceId === serviceId ? { ...s, slotDurationOverrideMinutes: clamped } : s)
    );
  };

  // ── Tab 2: Agregar Horarios state ──────────────────────────────────────────
  const [scheduleBlocks, setScheduleBlocks] = useState([
    { weekday: 'MONDAY', startTime: '', endTime: '', isActive: false },
    { weekday: 'TUESDAY', startTime: '', endTime: '', isActive: false },
    { weekday: 'WEDNESDAY', startTime: '', endTime: '', isActive: false },
    { weekday: 'THURSDAY', startTime: '', endTime: '', isActive: false },
    { weekday: 'FRIDAY', startTime: '', endTime: '', isActive: false },
    { weekday: 'SATURDAY', startTime: '', endTime: '', isActive: false },
    { weekday: 'SUNDAY', startTime: '', endTime: '', isActive: false },
  ]);
  const [slotDurationMinutes, setSlotDurationMinutes] = useState(45);
  const [hasBreaks, setHasBreaks] = useState(false);
  const [breakDurationMinutes, setBreakDurationMinutes] = useState(5);
  const [capacity, setCapacity] = useState(1);
  const [selectedService, setSelectedService] = useState(null);
  const [globalStartTime, setGlobalStartTime] = useState('');
  const [globalEndTime, setGlobalEndTime] = useState('');
  const [selectedProfessionals, setSelectedProfessionals] = useState([]);
  const [validFrom, setValidFrom] = useState(() => formatLocalDate(new Date()));
  const [validUntil, setValidUntil] = useState(() => {
    const d = new Date();
    d.setMonth(d.getMonth() + 1);
    return formatLocalDate(d);
  });
  const [submitting, setSubmitting] = useState(false);

  // ── Dynamic preview: which window/service to render in the right-side calendar ──
  // R-46 (SD-6 CEO 2026-05-29 D1=A): the preview is a "simulador del cliente" — the
  // owner alterna entre chips uno por vez (NO comparación lado a lado, NO union
  // superpuesta). El default es la ventana sala pelada; cada chip de servicio
  // muestra cómo la subdivide ese servicio según su override de duración.
  //   - 'room' → "Disponibilidad sala": bare shared window, sin subdivisión.
  //              CEO 2026-05-29: "Cada cliente verá esto subdividido según el
  //              servicio que elija". Default + reset target.
  //   - <serviceId number> → "Así verá los horarios un cliente que reserve [svc · Xm]".
  //              Slots subdivididos según la override del servicio. Reemplaza el
  //              legacy 'all' (superposition descartada D1=A).
  // [TDZ-FIX 2026-05-29 prod hotfix v0.0.7]: this useState MUST stay declared BEFORE
  // the auto-reset useEffect below that reads `previewServiceFilter`. `const`
  // bindings are NOT hoisted (unlike `var`) — they live in the Temporal Dead Zone
  // until their declaration line. The useEffect deps array `[selectedServices,
  // previewServiceFilter]` is evaluated synchronously during render, so reading
  // the binding before this line throws "Cannot access 'previewServiceFilter'
  // before initialization" (minified as 'ie' in prod bundle). `npm run build` PASS
  // because Vite/Rollup do syntactic analysis only; TDZ is a runtime semantic.
  // DO NOT reorder these two blocks. CEO incident 2026-05-29 /dashboard/branches.
  const [previewServiceFilter, setPreviewServiceFilter] = useState('room');

  // R-46 (SD-6 CEO 2026-05-29): si el owner destildea el servicio actualmente
  // filtrado, el preview quedaría vacío silenciosamente. Reset a 'room'
  // (ventana sala pelada) en lugar de a 'all' (legacy descartado). Cubre también
  // el caso "no quedan servicios tildados" → mostrar la ventana sala como fallback
  // estable, nunca pantalla vacía.
  useEffect(() => {
    if (previewServiceFilter === 'room') return;
    const stillPresent = selectedServices.some(s => s.serviceId === previewServiceFilter);
    if (!stillPresent) {
      setPreviewServiceFilter('room');
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedServices, previewServiceFilter]);

  // ── SD7-Q4=B: dynamic-mode overlap consolidated panel (CEO 2026-05-29) ─────
  // R-46 (REFACTOR B-BE-1 2026-05-30): VESTIGIAL post-cleanup. Pre-B-BE-1 este panel
  // se abría cuando alguno de los N requests `generateRoomAppointments` por servicio
  // tenía conflicts. Post-cleanup el modo dinámico NO hace esos requests — los conflicts
  // con reservas confirmadas los maneja `createDynamicAppointment` al booking-time con
  // pessimistic lock. Mantengo el state + JSX panel para mínimo blast radius del cambio
  // (no se renderiza nunca en modo dinámico porque `setShowDynamicOverlapPanel(true)`
  // ya no se llama desde el flow). En V1.1, si V1.0-Laura no lo necesita, se puede
  // eliminar con confianza junto con el panel JSX al final del render.
  const [showDynamicOverlapPanel, setShowDynamicOverlapPanel] = useState(false);
  const [dynamicOverlapItems, setDynamicOverlapItems] = useState([]); // [{ svcName, reason, isSuccess }]

  // ── Tab 3: Horario Único state ─────────────────────────────────────────────
  const [singleDate, setSingleDate] = useState(new Date().toISOString().split('T')[0]);
  const [singleStartTime, setSingleStartTime] = useState('');
  const [singleEndTime, setSingleEndTime] = useState('');
  const [singleProfessionals, setSingleProfessionals] = useState([]);
  const [singleCapacity, setSingleCapacity] = useState(1);
  const [singleService, setSingleService] = useState(null);
  const [submittingSingle, setSubmittingSingle] = useState(false);

  // ── Service warning modal (add tab) — Bug A 2026-05-28 ────────────────────
  // 3 modos soportados (CEO Q2=Batch / Q3=esperar re-click 2026-05-28):
  //  (a) SINGLE legacy: pendingProfessionalAssignment + selectedService
  //      → 1 prof × 1 servicio (compat con flow viejo del prompt al "Agregar profesional").
  //  (b) BATCH-CLASSIC: pendingBatchProfessionals (lista) + selectedService
  //      → N profs × 1 servicio, disparado al hacer "Guardar" en modo clásico.
  //  (c) BATCH-DYNAMIC: pendingProfessionalAssignment (único prof Q1=A) + pendingBatchServices (lista)
  //      → 1 prof × N servicios, disparado al hacer "Guardar" en modo dinámico.
  const [showServiceWarningModal, setShowServiceWarningModal] = useState(false);
  const [pendingProfessionalAssignment, setPendingProfessionalAssignment] = useState(null);
  // R-46: Batch-classic = N profs sin el servicio único; usado solo cuando isDynamicMode=false.
  const [pendingBatchProfessionals, setPendingBatchProfessionals] = useState([]);
  // R-46: Batch-dynamic = N servicios incompat con el profesional único; usado solo cuando isDynamicMode=true.
  const [pendingBatchServices, setPendingBatchServices] = useState([]);
  // R-46: tras confirmar el prompt, NO re-llamamos handleCreateTemplate automatico (Q3=esperar re-click).
  // El owner clickea "Guardar" otra vez manualmente.

  // ── Conflicts: Agregar Horarios ────────────────────────────────────────────
  const [conflicts, setConflicts] = useState([]);
  const [hasBlockingConflicts, setHasBlockingConflicts] = useState(false);
  const [appointmentsToDelete, setAppointmentsToDelete] = useState(0);
  const [showConflictWarning, setShowConflictWarning] = useState(false);

  // ── Conflicts: Horario Único ───────────────────────────────────────────────
  const [singleConflicts, setSingleConflicts] = useState([]);
  const [singleHasBlockingConflicts, setSingleHasBlockingConflicts] = useState(false);
  const [singleAppointmentsToDelete, setSingleAppointmentsToDelete] = useState(0);
  const [showSingleConflictWarning, setShowSingleConflictWarning] = useState(false);

  // ── Professional conflicts ─────────────────────────────────────────────────
  const [professionalConflicts, setProfessionalConflicts] = useState([]);
  const [showProfessionalConflictModal, setShowProfessionalConflictModal] = useState(false);
  const [currentProfessionalIndex, setCurrentProfessionalIndex] = useState(0);
  const [professionalDecisions, setProfessionalDecisions] = useState({});

  const [singleProfessionalConflicts, setSingleProfessionalConflicts] = useState([]);
  const [showSingleProfessionalConflictModal, setShowSingleProfessionalConflictModal] = useState(false);
  const [currentSingleProfessionalIndex, setCurrentSingleProfessionalIndex] = useState(0);
  const [singleProfessionalDecisions, setSingleProfessionalDecisions] = useState({});

  // ── Confirmation modal ─────────────────────────────────────────────────────
  const [showConfirmationModal, setShowConfirmationModal] = useState(false);
  const [confirmationSummary, setConfirmationSummary] = useState([]);
  const [pendingBackendDecisions, setPendingBackendDecisions] = useState(null);
  const [pendingIsRecurrent, setPendingIsRecurrent] = useState(true);

  // ── REFACTOR B-BE-1 (2026-05-30): detección modo dinámico de la sala ────────
  // Para el tab "Ver Horarios" tenemos que decidir si renderizamos el viewer dinámico
  // (slots on-the-fly) o el clásico (Appointments AVAILABLE persistidos). Reglas:
  //   - assignedProfessional: traemos el primer profesional asignado a la sala.
  //   - dynamicConfig.isDynamicSlots: true → modo dinámico activo para esa company.
  // V1.0-Laura: 1 sala = 1 profesional, por eso tomamos [0]. Si V1.1 trae multi-prof
  // por sala, refinaremos a "all dynamic" (consistente con backend RoomAvailabilityServiceImpl
  // que cae en ALL_DYNAMIC vs MIXED). Mientras: el primer prof define el modo del viewer.
  const [assignedRoomProfessional, setAssignedRoomProfessional] = useState(null);
  const [isRoomDynamicMode, setIsRoomDynamicMode] = useState(false);
  const [roomModeDetected, setRoomModeDetected] = useState(false);
  useEffect(() => {
    if (!isOpen || !room?.id) {
      setAssignedRoomProfessional(null);
      setIsRoomDynamicMode(false);
      setRoomModeDetected(false);
      return;
    }
    let cancelled = false;
    const detect = async () => {
      try {
        const assignedProfs = await ownerAPI.getRoomAssignedProfessionals(room.id);
        if (cancelled) return;
        const first = Array.isArray(assignedProfs) && assignedProfs.length > 0 ? assignedProfs[0] : null;
        if (!first) {
          setAssignedRoomProfessional(null);
          setIsRoomDynamicMode(false);
          setRoomModeDetected(true);
          return;
        }
        // BUG FIX 2026-05-30 (G4 "Ver Horarios" empty state): el `id` canónico que
        // espera dynamicSlotsAPI.getConfig() es ProfessionalProfile.id, NO
        // UserAccount.id. Pre-fix, OwnerRoomScheduleController.getAssignedProfessionals
        // devolvía UserAccount.id en `id`, lo que rompía getConfig (404) y caía al
        // viewer clásico (empty). Post-fix: backend ahora devuelve ProfessionalProfile.id
        // en `id` + `userAccountId` aparte. El orden de fallbacks abajo asume el campo
        // canónico primero pero mantiene compat con respuestas legacy que pudieran
        // venir cacheadas o de despliegues mixtos. `professionalId` se mantiene como
        // ultimate fallback histórico (algunos endpoints lo usaban).
        const normalized = {
          id: first.id ?? first.professionalId ?? first.professionalProfileId,
          name: first.fullName || first.name || first.professionalName || 'Profesional',
        };
        setAssignedRoomProfessional(normalized);
        if (!normalized.id) {
          setIsRoomDynamicMode(false);
          setRoomModeDetected(true);
          return;
        }
        // R-46: getConfig devuelve { isDynamicSlots: true|false, ... } — fuente
        // canónica de la decisión (es el mismo flag que evalúa el backend en
        // RoomAvailabilityServiceImpl.classifyDynamicMode).
        const cfg = await dynamicSlotsAPI.getConfig(normalized.id);
        if (cancelled) return;
        setIsRoomDynamicMode(Boolean(cfg?.isDynamicSlots));
        setRoomModeDetected(true);
      } catch (err) {
        if (cancelled) return;
        logger.warn('[RoomScheduleModal] Failed to detect room dynamic mode; falling back to classic viewer', err);
        setAssignedRoomProfessional(null);
        setIsRoomDynamicMode(false);
        setRoomModeDetected(true);
      }
    };
    detect();
    return () => { cancelled = true; };
  }, [isOpen, room?.id, refreshKey]); // refreshKey: re-detectar tras save (el owner pudo activar/desactivar dinámico)

  // ── Sync global time → scheduleBlocks ─────────────────────────────────────
  useEffect(() => {
    if (!globalStartTime || !globalEndTime) return;
    setScheduleBlocks(prev =>
      prev.map(block => ({
        ...block,
        startTime: block.isActive ? globalStartTime : block.startTime,
        endTime: block.isActive ? globalEndTime : block.endTime,
      }))
    );
  }, [globalStartTime, globalEndTime]);

  // ── Helper to force viewer refresh ────────────────────────────────────────
  const loadTemplates = async () => {
    setRefreshKey(prev => prev + 1);
  };

  const handleDeleteBatch = async (batchId) => {
    try {
      await ownerAPI.deleteRoomAppointmentsBatch(room.id, batchId);
      showToast('Lote de horarios eliminado exitosamente', 'success');
      setRefreshKey(prev => prev + 1);
    } catch (error) {
      logger.error('[RoomScheduleModal] Error deleting batch', error);
      showToast('Error al eliminar lote: ' + error.message, 'error');
    }
  };

  // ── Conflict zone calculation ──────────────────────────────────────────────
  const calculateConflictZones = useCallback((previewApt) => {
    const result = [];
    const [pH, pM] = previewApt.start.split(':').map(Number);
    const [pEndH, pEndM] = previewApt.end.split(':').map(Number);
    const pStart = pH * 60 + pM;
    const pEnd = pEndH * 60 + pEndM;

    existingAppointments.forEach(existingApt => {
      if (previewApt.date !== existingApt.date) return;
      const [eH, eM] = existingApt.start.split(':').map(Number);
      const [eEndH, eEndM] = existingApt.end.split(':').map(Number);
      const eStart = eH * 60 + eM;
      const eEnd = eEndH * 60 + eEndM;
      if (pStart < eEnd && pEnd > eStart) {
        result.push({ startMinutes: Math.max(pStart, eStart), endMinutes: Math.min(pEnd, eEnd) });
      }
    });
    return result;
  }, [existingAppointments]);

  // ── Preview appointments (memoized) ───────────────────────────────────────
  // R-46 (H8/H9/H10 fix 2026-05-29): delegates to buildSlotsForService (pure util,
  // testeable) — see roomScheduleUtils.js. Supports both modes:
  //   - Classic: single call with global `slotDurationMinutes`.
  //   - Dynamic: one call per selected service with each `slotDurationOverrideMinutes`.
  // `previewServiceFilter` ('room' | <serviceId>) filters which view renders:
  //   'room' → buildRoomWindowSlots (ventana sala pelada, SD-6 D1=A default)
  //   <id>   → buildSlotsForService de ese servicio (cómo lo verá un cliente).
  // CEO literal 2026-05-29: see all services together by default + selector to filter.
  // ConflictZones are computed here (component-scoped, requires existingAppointments).
  const previewAppointments = useMemo(() => {
    if (!room) return [];
    const activeBlocks = scheduleBlocks.filter(b => b.isActive && b.startTime && b.endTime);
    if (activeBlocks.length === 0 || !validFrom || !validUntil) return [];

    const commonCfg = {
      activeBlocks,
      validFromStr: validFrom,
      validUntilStr: validUntil,
      globalStartTime,
      globalEndTime,
      hasBreaks,
      breakDurationMinutes,
      room,
      createLocalDate,
      formatLocalDate,
      dateToWeekdayEnum,
    };

    let raw = [];
    if (isDynamicMode) {
      // R-46 (SD-6 D1=A 2026-05-29): "Disponibilidad sala" = render the bare
      // shared window. Always available, incluso si NO hay servicios tildados —
      // así el owner ve la ventana antes de tildar el primer servicio (sin
      // pantalla vacía). Subtítulo en UI dirá "Cada cliente verá esto subdividido…".
      if (previewServiceFilter === 'room') {
        raw = buildRoomWindowSlots(commonCfg);
      } else {
        // Filtro por servicio concreto. Si NO hay servicios tildados igual rendereamos
        // ventana sala (auto-reset effect ya garantiza filter='room' en ese caso, este
        // guard es defense in depth contra race condition durante el effect cycle).
        if (!selectedServices || selectedServices.length === 0) {
          raw = buildRoomWindowSlots(commonCfg);
        } else {
          selectedServices.forEach((svcEntry, idx) => {
            // R-46 (SD-6 D1=A 2026-05-29): chips alternan UNO POR VEZ. Solo se renderea
            // el servicio que coincide con previewServiceFilter — NUNCA union de varios
            // (la legacy 'all' era superposition descartada por el CEO).
            if (previewServiceFilter !== svcEntry.serviceId) return;
            const svc = availableServices.find(s => s.id === svcEntry.serviceId);
            // R-46: NaN-guarded duration. Override → service default → 45.
            // Matches what the backend will receive on save (svcEntry.slotDurationOverrideMinutes).
            const rawOverride = svcEntry.slotDurationOverrideMinutes;
            const duration = Number.isFinite(rawOverride) && rawOverride > 0
              ? rawOverride
              : (svc?.durationMinutes ?? 45);
            raw = raw.concat(buildSlotsForService({
              ...commonCfg,
              idPrefix: `svc${svcEntry.serviceId}`,
              duration,
              applyBreaks: false, // SD-2 invariant: no global breaks in dynamic mode.
              serviceName: svc?.name || `Servicio #${svcEntry.serviceId}`,
              serviceId: svcEntry.serviceId,
              color: DYNAMIC_PREVIEW_COLORS[idx % DYNAMIC_PREVIEW_COLORS.length],
            }));
          });
        }
      }
    } else {
      raw = buildSlotsForService({
        ...commonCfg,
        idPrefix: 'classic',
        duration: slotDurationMinutes,
        applyBreaks: true,
        serviceName: null,
        serviceId: null,
        color: '#10b981',
      });
    }

    // R-46: enrich with conflict zones (component-scoped — depends on existingAppointments).
    return raw.map(apt => {
      const conflictZones = calculateConflictZones(apt);
      return { ...apt, conflictZones, hasConflict: conflictZones.length > 0 };
    });
  }, [
    scheduleBlocks, globalStartTime, globalEndTime, slotDurationMinutes,
    hasBreaks, breakDurationMinutes, room, validFrom, validUntil,
    calculateConflictZones,
    // R-46: dynamic-mode deps — without these, the preview would not re-render
    // when owner tildea/destildea services or changes a per-service duration.
    isDynamicMode, selectedServices, availableServices, previewServiceFilter,
  ]);

  const singlePreviewAppointments = useMemo(() => {
    if (!singleDate || !singleStartTime || !singleEndTime || !room) return [];
    const numProfessionals = singleProfessionals.length || 1;
    const previews = [];
    for (let i = 0; i < numProfessionals; i++) {
      const [sH, sM] = singleStartTime.split(':').map(Number);
      const [eH, eM] = singleEndTime.split(':').map(Number);
      const preview = {
        id: `single-preview-${i}`,
        date: singleDate,
        start: singleStartTime,
        end: singleEndTime,
        startMinutes: sH * 60 + sM,
        endMinutes: eH * 60 + eM,
        startAt: `${singleDate}T${singleStartTime}:00`,
        endAt: `${singleDate}T${singleEndTime}:00`,
        title: 'Nuevo turno único',
        client: null,
        service: 'Vista Previa',
        status: 'AVAILABLE',
        color: '#10b981',
        customColor: '#10b981',
        isPreview: true,
      };
      const conflictZones = calculateConflictZones(preview);
      preview.conflictZones = conflictZones;
      preview.hasConflict = conflictZones.length > 0;
      previews.push(preview);
    }
    return previews;
  }, [singleDate, singleStartTime, singleEndTime, singleProfessionals, room, calculateConflictZones]);

  // ── Schedule data for AdvancedCalendar ────────────────────────────────────
  const addScheduleData = useMemo(() => {
    const schedule = {};
    if (globalStartTime && globalEndTime) {
      [1, 2, 3, 4, 5, 6, 7].forEach(day => {
        schedule[day] = { start: globalStartTime, end: globalEndTime };
      });
    }
    return { schedule, startHour: 0, endHour: 24 };
  }, [globalStartTime, globalEndTime]);

  const singleScheduleData = useMemo(() => {
    const schedule = {};
    if (singleStartTime && singleEndTime) {
      [1, 2, 3, 4, 5, 6, 7].forEach(day => {
        schedule[day] = { start: singleStartTime, end: singleEndTime };
      });
    }
    return { schedule, startHour: 0, endHour: 24 };
  }, [singleStartTime, singleEndTime]);

  // ── Schedule blocks helpers ────────────────────────────────────────────────
  const getDayBlocks = (weekday) => scheduleBlocks.filter(b => b.weekday === weekday);

  const handleDayToggle = (weekday) => {
    setScheduleBlocks(prev => {
      const dayBlocks = prev.filter(b => b.weekday === weekday);
      const isActive = dayBlocks.some(b => b.isActive);
      if (isActive) {
        return prev.map(b => b.weekday === weekday ? { ...b, isActive: false } : b);
      }
      const hasExisting = dayBlocks.length > 0;
      if (hasExisting) {
        return prev.map(b =>
          b.weekday === weekday
            ? { ...b, isActive: true, startTime: b.startTime || globalStartTime, endTime: b.endTime || globalEndTime }
            : b
        );
      }
      return [...prev, { weekday, startTime: globalStartTime, endTime: globalEndTime, isActive: true }];
    });
  };

  // ── Service handlers ──────────────────────────────────────────────────────
  const handleServiceChange = (serviceId) => {
    const service = availableServices.find(s => s.id === parseInt(serviceId));
    setSelectedService(service || null);
    if (service) {
      setSlotDurationMinutes(service.durationMinutes);
      setCapacity(service.maxCapacity);
      showToast(`Duración: ${service.durationMinutes} min, Capacidad: ${service.maxCapacity}`, 'info');
    }
  };

  const handleSingleServiceChange = (serviceId) => {
    const service = availableServices.find(s => s.id === parseInt(serviceId));
    setSingleService(service || null);
    if (service) {
      setSingleCapacity(service.maxCapacity);
      showToast(`Capacidad: ${service.maxCapacity}`, 'info');
    }
  };

  // ── Professional handlers (add tab) ───────────────────────────────────────
  const professionalHasService = (professionalId) => {
    if (!selectedService || !professionalServices[professionalId]) return false;
    return professionalServices[professionalId].includes(selectedService.id);
  };

  const assignServiceToProfessional = async (professionalId) => {
    if (!selectedService) return false;
    try {
      await ownerAPI.assignServiceToProfessional(professionalId, selectedService.id);
      showToast('Servicio asignado al profesional correctamente', 'success');
      return true;
    } catch (error) {
      logger.error('Error assigning service', error);
      showToast('Error al asignar servicio: ' + error.message, 'error');
      return false;
    }
  };

  const handleAddProfessional = (prof) => {
    if (!selectedService) {
      if (!selectedProfessionals.find(p => p.id === prof.id)) {
        setSelectedProfessionals(prev => [...prev, prof]);
      }
      return;
    }
    if (professionalHasService(prof.id)) {
      if (!selectedProfessionals.find(p => p.id === prof.id)) {
        setSelectedProfessionals(prev => [...prev, prof]);
      }
    } else {
      setPendingProfessionalAssignment(prof);
      setShowServiceWarningModal(true);
    }
  };

  const handleConfirmProfessionalWithoutService = async () => {
    // R-46 (Bug A 2026-05-28): single-mode legacy — 1 prof × 1 servicio (modo clásico,
    // disparado al agregar el profesional al chip-list). Mantenido para back-compat
    // con el flow "agregar profesional sin el servicio" en clásico single-service.
    if (!pendingProfessionalAssignment || pendingBatchProfessionals.length > 0 || pendingBatchServices.length > 0) {
      return; // batch handlers se encargan de los otros 2 modos
    }
    const prof = pendingProfessionalAssignment;
    const success = await assignServiceToProfessional(prof.id);
    if (success && !selectedProfessionals.find(p => p.id === prof.id)) {
      setSelectedProfessionals(prev => [...prev, prof]);
    }
    setShowServiceWarningModal(false);
    setPendingProfessionalAssignment(null);
  };

  // R-46 (Bug A 2026-05-28): Batch-classic — N profs × 1 servicio.
  // Disparado por handleCreateTemplate (clásico) ANTES de enviar, juntando todos los
  // profesionales seleccionados que no tienen el servicio único.
  // Q2=B Batch: un solo modal lista a todos. Q3=esperar re-click: tras confirmar
  // exitoso → cerramos modal + toast, NO re-llamamos handleCreateTemplate auto.
  const handleConfirmBatchClassic = async () => {
    if (!selectedService) {
      setShowServiceWarningModal(false);
      setPendingBatchProfessionals([]);
      return;
    }
    const profs = pendingBatchProfessionals;
    // Promise.allSettled: NO break en error per-prof; consolidamos errores al final (Bug C-pattern).
    const results = await Promise.allSettled(
      profs.map(p => ownerAPI.assignServiceToProfessional(p.id, selectedService.id))
    );
    const failed = results
      .map((r, idx) => ({ result: r, prof: profs[idx] }))
      .filter(x => x.result.status === 'rejected');
    const succeededIds = results
      .map((r, idx) => ({ status: r.status, profId: profs[idx].id }))
      .filter(x => x.status === 'fulfilled')
      .map(x => x.profId);

    // Refrescamos professionalServices localmente para que la próxima validación
    // (al re-clickear "Guardar") no marque false-positives. Actualizamos via setter
    // del hook NO disponible — usamos workaround: forzamos un reload via el effect
    // del hook al cerrar/reabrir? mejor: confiamos en el backend y re-validamos en submit.
    // R-46: la próxima call a handleCreateTemplate volverá a chequear contra el server
    // si necesita; los profesionales ya asignados ahora cumplen el chequeo via re-fetch
    // implícito al re-abrir el modal. Por simplicidad y para que el re-click funcione,
    // mutamos el map local (no es ideal — gap documentado en E-phase).
    succeededIds.forEach(profId => {
      if (professionalServices[profId] && !professionalServices[profId].includes(selectedService.id)) {
        professionalServices[profId].push(selectedService.id);
      }
    });

    setShowServiceWarningModal(false);
    setPendingBatchProfessionals([]);
    setPendingProfessionalAssignment(null);

    if (failed.length === 0) {
      showToast(`Servicio asignado a ${profs.length} profesional${profs.length > 1 ? 'es' : ''}. Clickeá "Guardar" otra vez para crear los horarios.`, 'success');
    } else if (failed.length === profs.length) {
      showToast(`No se pudo asignar el servicio a ningún profesional: ${failed[0].result.reason?.message || 'error desconocido'}`, 'error');
    } else {
      const okCount = profs.length - failed.length;
      showToast(`Asignado a ${okCount} profesional${okCount > 1 ? 'es' : ''}. Falló para: ${failed.map(f => f.prof.name).join(', ')}. Clickeá "Guardar" para continuar con los que sí.`, 'warning');
    }
  };

  // R-46 (Bug A 2026-05-28): Batch-dynamic — 1 prof × N servicios.
  // Disparado por handleCreateTemplate (dinámico) ANTES del save, juntando los servicios
  // tildados que el profesional único no puede hacer. Tras confirmar exitoso → cerramos
  // modal + toast, owner re-clickea "Guardar" manualmente (Q3=esperar re-click).
  const handleConfirmBatchDynamic = async () => {
    const prof = pendingProfessionalAssignment;
    if (!prof) {
      setShowServiceWarningModal(false);
      setPendingBatchServices([]);
      return;
    }
    const svcs = pendingBatchServices;
    const results = await Promise.allSettled(
      svcs.map(s => ownerAPI.assignServiceToProfessional(prof.id, s.id))
    );
    const failed = results
      .map((r, idx) => ({ result: r, svc: svcs[idx] }))
      .filter(x => x.result.status === 'rejected');
    const succeededIds = results
      .map((r, idx) => ({ status: r.status, svcId: svcs[idx].id }))
      .filter(x => x.status === 'fulfilled')
      .map(x => x.svcId);

    // R-46: mutación local del map (workaround documentado en E-phase).
    if (!professionalServices[prof.id]) professionalServices[prof.id] = [];
    succeededIds.forEach(svcId => {
      if (!professionalServices[prof.id].includes(svcId)) {
        professionalServices[prof.id].push(svcId);
      }
    });

    setShowServiceWarningModal(false);
    setPendingBatchServices([]);
    setPendingProfessionalAssignment(null);

    if (failed.length === 0) {
      showToast(`Servicios asignados a ${prof.name}. Clickeá "Guardar" otra vez para crear los horarios.`, 'success');
    } else if (failed.length === svcs.length) {
      showToast(`No se pudo asignar ningún servicio a ${prof.name}: ${failed[0].result.reason?.message || 'error desconocido'}`, 'error');
    } else {
      const okCount = svcs.length - failed.length;
      showToast(`Asignados ${okCount} de ${svcs.length} servicios a ${prof.name}. Falló: ${failed.map(f => f.svc.name).join(', ')}. Clickeá "Guardar" para continuar.`, 'warning');
    }
  };

  // R-46 (Bug A 2026-05-28): router que decide qué handler invocar según el modo activo.
  // ServiceWarningModal recibe SOLO este handler y el modal interno descubre el modo
  // por la presencia de pendingServices vs selectedService.
  const handleConfirmServiceWarning = async () => {
    if (pendingBatchServices.length > 0) {
      await handleConfirmBatchDynamic();
    } else if (pendingBatchProfessionals.length > 0) {
      await handleConfirmBatchClassic();
    } else {
      await handleConfirmProfessionalWithoutService();
    }
  };

  // ── Preview handler ───────────────────────────────────────────────────────
  const handlePreview = async () => {
    const activeBlocks = scheduleBlocks.filter(b => b.isActive);
    if (activeBlocks.length === 0) {
      showToast('Tenés que seleccionar al menos un día de la semana', 'error');
      return;
    }
    const today = new Date().toISOString().split('T')[0];
    if (validFrom < today) { showToast('La fecha de inicio no puede ser anterior a hoy', 'error'); return; }
    if (validFrom >= validUntil) { showToast('La fecha de finalización debe ser posterior al día de inicio', 'error'); return; }

    try {
      const response = await ownerAPI.previewRoomAppointments(room.id, {
        professionalIds: selectedProfessionals.map(p => p.id),
        daysOfWeek: activeBlocks.map(b => b.weekday),
        startTime: globalStartTime,
        endTime: globalEndTime,
        slotDurationMinutes,
        validFrom,
        validUntil,
      });
      showToast(response.message || `Se generarán ${response.totalAppointments} turnos`, 'info');
    } catch (error) {
      logger.error('[RoomScheduleModal] Preview error', error);
      showToast('Error al generar preview: ' + error.message, 'error');
    }
  };

  // ── Create recurrent schedule ─────────────────────────────────────────────
  const handleCreateTemplate = async (forceOverwrite = false) => {
    const activeBlocks = scheduleBlocks.filter(b => b.isActive);
    if (activeBlocks.length === 0) { showToast('Tenés que seleccionar al menos un día', 'error'); return; }
    for (const block of activeBlocks) {
      if (!block.startTime || !block.endTime) {
        showToast(`El día no tiene horarios configurados`, 'error');
        return;
      }
    }

    if (isDynamicMode) {
      // Dynamic mode validation (Q1=A)
      if (selectedServices.length === 0) { showToast('Tenés que tildar al menos un servicio', 'error'); return; }
      if (selectedProfessionals.length === 0) { showToast('Tenés que seleccionar un profesional', 'error'); return; }
      // R-46: dynamic mode enforces single professional (Q1=A "un único profesional").
      const prof = selectedProfessionals[0];
      const profServiceIds = professionalServices[prof.id] || [];
      const incompatibleEntries = selectedServices.filter(s => !profServiceIds.includes(s.serviceId));
      if (incompatibleEntries.length > 0) {
        // R-46 (Bug A 2026-05-28): en vez de toast error pelado (regresión Q3=B 2026-05-26),
        // disparamos prompt batch-dynamic listando los servicios faltantes con CTA
        // "Asignar y continuar". Q1=Reemplazar Q3=esperar re-click → tras confirmar
        // exitoso el modal se cierra + toast, owner clickea Guardar otra vez manual.
        const pendingSvcs = incompatibleEntries
          .map(s => availableServices.find(av => av.id === s.serviceId))
          .filter(Boolean)
          .map(s => ({ id: s.id, name: s.name }));
        setPendingProfessionalAssignment(prof);
        setPendingBatchServices(pendingSvcs);
        setShowServiceWarningModal(true);
        return; // NO submit; el owner debe re-clickear Guardar después de confirmar el prompt.
      }
    } else {
      if (selectedProfessionals.length === 0) { showToast('Tenés que asignar al menos un profesional a estos horarios', 'error'); return; }
      // R-46 (Bug A 2026-05-28): modo clásico con servicio único — chequeo BATCH al
      // submit, no per-profesional al agregar. Q2=B Batch: si HAY profesionales que no
      // tienen el servicio, un solo modal lista a todos + CTA "Asignar y continuar".
      // Q3=esperar re-click: tras confirmar, owner re-clickea Guardar manual.
      if (selectedService) {
        const missingProfs = selectedProfessionals.filter(p => {
          const profSvcs = professionalServices[p.id] || [];
          return !profSvcs.includes(selectedService.id);
        });
        if (missingProfs.length > 0) {
          // Si es 1 solo prof y el flow viejo era SINGLE → mantener compat con el modal SINGLE.
          // (no estrictamente necesario, pero el copy del modal singular es más amigable).
          if (missingProfs.length === 1) {
            setPendingProfessionalAssignment(missingProfs[0]);
            setPendingBatchProfessionals([]);
            setPendingBatchServices([]);
          } else {
            setPendingProfessionalAssignment(null);
            setPendingBatchProfessionals(missingProfs);
            setPendingBatchServices([]);
          }
          setShowServiceWarningModal(true);
          return; // NO submit; owner re-clickea Guardar tras confirmar.
        }
      }
    }

    const today = new Date().toISOString().split('T')[0];
    if (validFrom < today) { showToast('La fecha de inicio no puede ser anterior a hoy', 'error'); return; }
    if (validFrom >= validUntil) { showToast('La fecha de finalización debe ser posterior al día de inicio', 'error'); return; }

    setSubmitting(true);
    const batchId = crypto.randomUUID();
    const batchName = `Horario ${new Date().toLocaleDateString('es-AR', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' })}`;

    // R-46 (REFACTOR B-BE-1 2026-05-30): dynamic mode persists ONLY ServiceScheduleRule[]
    // via dynamicSlotsAPI.saveScheduleRules. NO appointments AVAILABLE filler — the backend
    // calcula slots on-the-fly al booking-time desde rules + appointments confirmados.
    // Classic mode (else branch) sigue persistiendo el batch entero de appointments AVAILABLE
    // (backward compat para empresas sin dinámico activo).
    if (isDynamicMode) {
      // Q1=A: single professional only.
      const prof = selectedProfessionals[0];

      // ────────────────────────────────────────────────────────────────────────
      // Bug B fix (H8 2026-05-28): persist ServiceScheduleRule[] BEFORE creating
      // appointments. Without saveScheduleRules the dynamic-slots config is lost
      // on refresh (rules never land in DB; only appointments do). Order matters:
      // rules are the source-of-truth for the booking experience, appointments
      // are derived. If save-rules fails → abort the appointment generation
      // (consistent state takes precedence over partial success).
      // ────────────────────────────────────────────────────────────────────────
      let rulesPersisted = false;
      try {
        // Step 1: fetch current rules to discover professionalServiceId mapping +
        // preserve rules of services NOT being touched in this submission.
        const currentRules = await dynamicSlotsAPI.getScheduleRules(prof.id);
        const currentServices = currentRules?.services || [];
        const serviceIdToPsId = new Map(
          currentServices.map(s => [s.serviceId, s.professionalServiceId])
        );

        // Step 2: build new rules list for ONLY the services being submitted.
        // weekday + startTime + endTime come from activeBlocks (same for all services
        // in this submission); slotDurationOverrideMinutes is per-service.
        const newServiceEntries = selectedServices
          .map(svcEntry => {
            const psId = serviceIdToPsId.get(svcEntry.serviceId);
            if (!psId) {
              // Edge case: service was just assigned via Bug A prompt but the GET
              // above ran before the assignment landed. We log + skip rather than
              // poison the batch. The appointment loop below will still try to
              // create slots; rules will land on the next re-save.
              logger.warn(
                '[RoomScheduleModal] No professionalServiceId for serviceId',
                svcEntry.serviceId,
                '— skipping rule persist (will retry on next save).'
              );
              return null;
            }
            const scheduleRules = activeBlocks.map(b => ({
              id: null, // backend will create new; existing rules for this PS are replaced (PUT batch semantics).
              weekday: b.weekday,
              startTime: b.startTime || globalStartTime,
              endTime: b.endTime || globalEndTime,
              isActive: true,
              slotDurationOverrideMinutes: svcEntry.slotDurationOverrideMinutes ?? null,
            }));
            return { professionalServiceId: psId, scheduleRules };
          })
          .filter(Boolean);

        // Step 3: merge with rules of services NOT in selectedServices (preserve them).
        // SD-3 explicit invariant: we must NOT destroy overrides configured elsewhere.
        const touchedPsIds = new Set(newServiceEntries.map(e => e.professionalServiceId));
        const untouchedEntries = currentServices
          .filter(s => !touchedPsIds.has(s.professionalServiceId))
          .map(s => ({
            professionalServiceId: s.professionalServiceId,
            scheduleRules: (s.scheduleRules || []).map(r => ({
              id: r.id ?? null,
              weekday: r.weekday,
              startTime: r.startTime || null,
              endTime: r.endTime || null,
              isActive: r.isActive !== false, // default to true if missing (back-compat)
              // Preserve override per SD-3 fix 2026-05-28.
              slotDurationOverrideMinutes:
                r.slotDurationOverrideMinutes != null ? r.slotDurationOverrideMinutes : null,
            })),
          }));

        const payload = { services: [...newServiceEntries, ...untouchedEntries] };

        if (newServiceEntries.length > 0) {
          await dynamicSlotsAPI.saveScheduleRules(prof.id, payload);
          rulesPersisted = true;
        } else {
          // No new rules could be built (all services had no professionalServiceId).
          // We continue with appointment generation; user will see toast warning at end.
          logger.warn('[RoomScheduleModal] saveScheduleRules skipped — no mappable services.');
        }
      } catch (rulesErr) {
        logger.error('[RoomScheduleModal] saveScheduleRules failed; aborting appointment generation', rulesErr);
        setSubmitting(false);
        showToast(
          `No pudimos guardar la configuración de slots dinámicos: ${rulesErr.message || 'error desconocido'}. Los horarios no se crearon.`,
          'error'
        );
        return;
      }

      // ────────────────────────────────────────────────────────────────────────
      // REFACTOR B-BE-1 (2026-05-30): el loop por servicio se ELIMINA en modo dinámico.
      //
      // Antes (v0.0.6 b41e458f y prior): por cada servicio tildado el frontend hacía
      // POST /api/owner/rooms/{id}/appointments/generate → backend persistía Appointments
      // AVAILABLE de filler. En 3 servicios × 3 días × 4 slots = 36 rows AVAILABLE por save.
      //
      // Ahora (post B-BE-1 backend): el backend guard en AppointmentGenerationServiceImpl
      // líneas 80-121 detecta "all dynamic" y devuelve 200 OK con totalAppointmentsCreated=0
      // SIN persistir nada. Los slots se calculan on-the-fly por RoomAvailabilityService.
      // El loop frontend hacía 3 requests innecesarios que igualmente devolvían 200 con
      // appointments=null. Eliminarlo:
      //   - Reduce 3 round-trips a 0.
      //   - Elimina el panel SD7-Q4=B overlap consolidado (overlaps reales con reservas
      //     confirmadas los maneja createDynamicAppointment al booking-time con
      //     pessimistic lock + validateNoOverlapWithBuffer).
      //   - Mantiene la única persistencia real: ServiceScheduleRule[] (rules-per-service).
      //
      // M-14 contract-change-completeness: el cleanup REEMPLAZA el flow "guardar = generar
      // appointments AVAILABLE". El viewer dinámico (RoomScheduleViewerDynamic) cubre el
      // gap visual del tab "Ver Horarios" (que antes leía esos AVAILABLE).
      //
      // Backward compat: este path solo dispara cuando isDynamicMode=true. El flow clásico
      // (líneas siguientes a `if (isDynamicMode)`) NO se toca — sigue llamando
      // generateRoomAppointments como hasta ahora.
      // ────────────────────────────────────────────────────────────────────────
      setSubmitting(false);
      if (!rulesPersisted) {
        // Edge case: ningún service tenía professionalServiceId mappeable (Bug A asign
        // recién hecho + race con getScheduleRules). Reportar al owner sin marcar éxito.
        showToast(
          'No pudimos guardar las reglas de slots. Re-intentá clickeando "Guardar" otra vez.',
          'warning'
        );
        return;
      }
      const svcCount = selectedServices.length;
      showToast(
        `Configuración guardada para ${svcCount} servicio${svcCount === 1 ? '' : 's'}. Los horarios se calculan automáticamente al momento de mostrarlos.`,
        'success'
      );
      await loadTemplates();
      setRefreshKey(prev => prev + 1);
      await new Promise(resolve => setTimeout(resolve, 100));
      setActiveTab('view');
      setSelectedProfessionals([]);
      setSelectedServices([]);
      setIsDynamicMode(false);
      return;
    }

    try {
      const response = await ownerAPI.generateRoomAppointments(room.id, {
        professionalIds: selectedProfessionals.map(p => p.id),
        daysOfWeek: activeBlocks.map(b => b.weekday),
        startTime: globalStartTime,
        endTime: globalEndTime,
        slotDurationMinutes,
        hasBreaks,
        breakDurationMinutes: hasBreaks ? breakDurationMinutes : 0,
        capacity,
        validFrom,
        validUntil,
        batchId,
        batchName,
        forceOverwrite,
        serviceId: selectedService?.id || null,
      });

      if (response.hasProfessionalConflicts) {
        setProfessionalConflicts(response.professionalConflicts || []);
        setCurrentProfessionalIndex(0);
        const initialDecisions = {};
        (response.professionalConflicts || []).forEach(pc => { initialDecisions[pc.professionalId] = null; });
        setProfessionalDecisions(initialDecisions);
        setShowProfessionalConflictModal(true);
        setSubmitting(false);
        return;
      }
      if (response.hasBlockingConflicts) {
        setConflicts(response.conflicts || []);
        setHasBlockingConflicts(true);
        setAppointmentsToDelete(response.appointmentsToDelete || 0);
        showToast('No se pueden crear los turnos: hay reservas confirmadas en esos horarios', 'error');
        setSubmitting(false);
        return;
      }
      if (response.conflicts?.length > 0 && !forceOverwrite) {
        setConflicts(response.conflicts);
        setHasBlockingConflicts(false);
        setAppointmentsToDelete(response.appointmentsToDelete || 0);
        setShowConflictWarning(true);
        setSubmitting(false);
        return;
      }

      showToast(`${response.message}`, 'success');
      await loadTemplates();
      setRefreshKey(prev => prev + 1);
      await new Promise(resolve => setTimeout(resolve, 100));
      setActiveTab('view');
      setScheduleBlocks([
        { weekday: 'MONDAY', startTime: globalStartTime, endTime: globalEndTime, isActive: true },
        { weekday: 'TUESDAY', startTime: globalStartTime, endTime: globalEndTime, isActive: true },
        { weekday: 'WEDNESDAY', startTime: globalStartTime, endTime: globalEndTime, isActive: true },
        { weekday: 'THURSDAY', startTime: globalStartTime, endTime: globalEndTime, isActive: true },
        { weekday: 'FRIDAY', startTime: globalStartTime, endTime: globalEndTime, isActive: true },
        { weekday: 'SATURDAY', startTime: globalStartTime, endTime: globalEndTime, isActive: false },
        { weekday: 'SUNDAY', startTime: globalStartTime, endTime: globalEndTime, isActive: false },
      ]);
      setSelectedProfessionals([]);
      setConflicts([]);
      setShowConflictWarning(false);
    } catch (error) {
      logger.error('[RoomScheduleModal] Error creating appointments', error);
      const msg = error.message?.includes('conflicto') || error.message?.includes('ya existentes') || error.message?.includes('NO está disponible')
        ? error.message
        : `Error: ${error.message}`;
      showToast(msg, 'error');
    } finally {
      setSubmitting(false);
    }
  };

  // ── Create single appointment ─────────────────────────────────────────────
  const handleCreateSingleAppointment = async (forceOverwrite = false) => {
    if (!singleProfessionals?.length) { showToast('Tenés que seleccionar al menos un profesional', 'error'); return; }
    if (!singleDate || !singleStartTime || !singleEndTime) { showToast('Tenés que completar fecha, hora de inicio y hora de fin', 'error'); return; }
    const today = new Date().toISOString().split('T')[0];
    if (singleDate < today) { showToast('La fecha no puede ser anterior a hoy', 'error'); return; }
    if (singleStartTime >= singleEndTime) { showToast('La hora de fin debe ser posterior a la hora de inicio', 'error'); return; }

    setSubmittingSingle(true);
    try {
      const response = await ownerAPI.createSingleRoomAppointment(room.id, {
        professionalIds: singleProfessionals.map(p => p.id),
        date: singleDate,
        startTime: singleStartTime,
        endTime: singleEndTime,
        capacity: singleCapacity,
        forceOverwrite,
        serviceId: singleService?.id || null,
      });

      if (response.hasProfessionalConflicts) {
        setSingleProfessionalConflicts(response.professionalConflicts || []);
        setCurrentSingleProfessionalIndex(0);
        const initial = {};
        (response.professionalConflicts || []).forEach(pc => { initial[pc.professionalId] = null; });
        setSingleProfessionalDecisions(initial);
        setShowSingleProfessionalConflictModal(true);
        setSubmittingSingle(false);
        return;
      }
      if (response.hasBlockingConflicts) {
        setSingleConflicts(response.conflicts || []);
        setSingleHasBlockingConflicts(true);
        setSingleAppointmentsToDelete(response.appointmentsToDelete || 0);
        showToast('No se puede crear el turno: hay reservas confirmadas en ese horario', 'error');
        setSubmittingSingle(false);
        return;
      }
      if (response.conflicts?.length > 0 && !forceOverwrite) {
        setSingleConflicts(response.conflicts);
        setSingleHasBlockingConflicts(false);
        setSingleAppointmentsToDelete(response.appointmentsToDelete || 0);
        setShowSingleConflictWarning(true);
        setSubmittingSingle(false);
        return;
      }

      showToast('Horario único creado exitosamente', 'success');
      await loadTemplates();
      setRefreshKey(prev => prev + 1);
      await new Promise(resolve => setTimeout(resolve, 100));
      setActiveTab('view');
      setSingleProfessionals([]);
      setSingleCapacity(1);
      setSingleConflicts([]);
      setShowSingleConflictWarning(false);
    } catch (error) {
      logger.error('[RoomScheduleModal] Error creating single appointment', error);
      showToast(error.message?.includes('conflicto') ? error.message : `Error: ${error.message}`, 'error');
    } finally {
      setSubmittingSingle(false);
    }
  };

  // ── Professional conflict decision builders (shared logic) ─────────────────
  const buildBackendDecisions = (profConflictsList, decisionsMap) => {
    const backendDecisions = {};
    profConflictsList.forEach(profConflict => {
      const decision = decisionsMap[profConflict.professionalId];
      if (decision === 'reasignar' || decision === 'reasignar_y_eliminar_turnos') {
        const appointmentsToDelete =
          decision === 'reasignar'
            ? [...new Set(profConflict.conflicts.filter(c => c.resolvable).map(c => c.appointmentId))]
            : [...new Set(profConflict.conflicts.map(c => c.appointmentId))];

        const appointmentsToCreate = profConflict.proposedAppointments
          .filter(proposed => !profConflict.conflicts.some(
            c => !c.resolvable && c.date === proposed.date && c.proposedStartTime === proposed.start && c.proposedEndTime === proposed.end
          ))
          .map(p => ({ date: p.date, startTime: p.start, endTime: p.end }));

        const appointmentsBlocked = decision === 'reasignar'
          ? profConflict.proposedAppointments
              .filter(proposed => profConflict.conflicts.some(
                c => !c.resolvable && c.date === proposed.date && c.proposedStartTime === proposed.start && c.proposedEndTime === proposed.end
              ))
              .map(proposed => {
                const bc = profConflict.conflicts.find(c =>
                  !c.resolvable && c.date === proposed.date && c.proposedStartTime === proposed.start && c.proposedEndTime === proposed.end
                );
                return { date: proposed.date, startTime: proposed.start, endTime: proposed.end, reason: `Conflicto con ${bc?.conflictingRoomName} (con reservas)` };
              })
          : [];

        backendDecisions[profConflict.professionalId] = { action: decision, appointmentsToDelete, appointmentsToCreate, appointmentsBlocked };
      } else if (decision === 'no_asignar') {
        backendDecisions[profConflict.professionalId] = { action: 'no_asignar' };
      }
    });
    return backendDecisions;
  };

  const handleApplyProfessionalDecisions = async () => {
    const allResolved = Object.values(professionalDecisions).every(d => d !== null);
    if (!allResolved) { showToast('Tenés que tomar una decisión para todos los profesionales', 'warning'); return; }
    const backendDecisions = buildBackendDecisions(professionalConflicts, professionalDecisions);
    const hasBlocked = Object.values(backendDecisions).some(d => d.appointmentsBlocked?.length > 0);
    if (hasBlocked) {
      setConfirmationSummary(professionalConflicts.map(pc => {
        const d = backendDecisions[pc.professionalId];
        return { professionalName: pc.professionalName, action: d.action, willDelete: d.appointmentsToDelete?.length || 0, willCreate: d.appointmentsToCreate?.length || 0, willNotCreate: d.appointmentsBlocked?.length || 0, blockedAppointments: d.appointmentsBlocked || [] };
      }));
      setPendingBackendDecisions(backendDecisions);
      setPendingIsRecurrent(true);
      setShowConfirmationModal(true);
      setShowProfessionalConflictModal(false);
      return;
    }
    await executeCreateWithDecisions(backendDecisions, true);
  };

  const handleApplySingleProfessionalDecisions = async () => {
    const allResolved = Object.values(singleProfessionalDecisions).every(d => d !== null);
    if (!allResolved) { showToast('Tenés que tomar una decisión para todos los profesionales', 'warning'); return; }
    const backendDecisions = buildBackendDecisions(singleProfessionalConflicts, singleProfessionalDecisions);
    const hasBlocked = Object.values(backendDecisions).some(d => d.appointmentsBlocked?.length > 0);
    if (hasBlocked) {
      setConfirmationSummary(singleProfessionalConflicts.map(pc => {
        const d = backendDecisions[pc.professionalId];
        return { professionalName: pc.professionalName, action: d.action, willDelete: d.appointmentsToDelete?.length || 0, willCreate: d.appointmentsToCreate?.length || 0, willNotCreate: d.appointmentsBlocked?.length || 0, blockedAppointments: d.appointmentsBlocked || [] };
      }));
      setPendingBackendDecisions(backendDecisions);
      setPendingIsRecurrent(false);
      setShowConfirmationModal(true);
      setShowSingleProfessionalConflictModal(false);
      return;
    }
    await executeCreateWithDecisions(backendDecisions, false);
  };

  const executeCreateWithDecisions = async (backendDecisions, isRecurrent) => {
    isRecurrent ? setSubmitting(true) : setSubmittingSingle(true);
    try {
      let response;
      if (isRecurrent) {
        const activeBlocks = scheduleBlocks.filter(b => b.isActive);
        response = await ownerAPI.generateRoomAppointments(room.id, {
          professionalIds: selectedProfessionals.map(p => p.id),
          daysOfWeek: activeBlocks.map(b => b.weekday),
          startTime: globalStartTime,
          endTime: globalEndTime,
          slotDurationMinutes,
          hasBreaks,
          breakDurationMinutes: hasBreaks ? breakDurationMinutes : 0,
          capacity,
          validFrom,
          validUntil,
          batchId: crypto.randomUUID(),
          batchName: `Horario ${new Date().toLocaleDateString('es-AR', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' })}`,
          forceOverwrite: false,
          professionalDecisions: backendDecisions,
          serviceId: selectedService?.id || null,
        });
      } else {
        response = await ownerAPI.createSingleRoomAppointment(room.id, {
          professionalIds: singleProfessionals.map(p => p.id),
          date: singleDate,
          startTime: singleStartTime,
          endTime: singleEndTime,
          capacity: singleCapacity,
          forceOverwrite: false,
          professionalDecisions: backendDecisions,
          serviceId: singleService?.id || null,
        });
      }

      if (response.hasBlockingConflicts) {
        if (isRecurrent) { setConflicts(response.conflicts || []); setHasBlockingConflicts(true); setAppointmentsToDelete(response.appointmentsToDelete || 0); }
        else { setSingleConflicts(response.conflicts || []); setSingleHasBlockingConflicts(true); setSingleAppointmentsToDelete(response.appointmentsToDelete || 0); }
        showToast('No se pueden crear los turnos: hay reservas confirmadas en esos horarios', 'error');
        setSubmitting(false); setSubmittingSingle(false);
        return;
      }
      if (response.conflicts?.length > 0) {
        if (isRecurrent) { setConflicts(response.conflicts); setHasBlockingConflicts(false); setAppointmentsToDelete(response.appointmentsToDelete || 0); setShowConflictWarning(true); }
        else { setSingleConflicts(response.conflicts); setSingleHasBlockingConflicts(false); setSingleAppointmentsToDelete(response.appointmentsToDelete || 0); setShowSingleConflictWarning(true); }
        setSubmitting(false); setSubmittingSingle(false);
        return;
      }

      showToast(response.message || 'Horarios creados exitosamente', 'success');
      await loadTemplates();
      await reloadExistingAppointments();
      setRefreshKey(prev => prev + 1);
      await new Promise(resolve => setTimeout(resolve, 150));
      setActiveTab('view');

      if (isRecurrent) {
        setSelectedProfessionals([]);
        setConflicts([]);
        setProfessionalConflicts([]);
        setProfessionalDecisions({});
      } else {
        setSingleProfessionals([]);
        setSingleCapacity(1);
        setSingleConflicts([]);
        setSingleProfessionalConflicts([]);
        setSingleProfessionalDecisions({});
      }
      setConfirmationSummary([]);
      setPendingBackendDecisions(null);
    } catch (error) {
      logger.error('[RoomScheduleModal] Error after applying professional decisions', error);
      showToast('Error al crear horarios: ' + (error.response?.data?.message || error.message), 'error');
    } finally {
      setSubmitting(false);
      setSubmittingSingle(false);
    }
  };

  const handleConfirmFinalSummary = async () => {
    setShowConfirmationModal(false);
    await executeCreateWithDecisions(pendingBackendDecisions, pendingIsRecurrent);
  };

  // R-46 (SD7-Q4=B 2026-05-29): handler "Sobrescribir todo" — re-llama
  // handleCreateTemplate(forceOverwrite=true). Backend dedupea succeded services del
  // primer intento via batchId distinto por servicio + idempotencia del backend.
  // El loop sobre `selectedServices` re-genera para TODOS — si A ya estaba ok, el
  // backend devolverá conflicts contra el A recién creado, lo que es manejado por
  // la rama `response.conflicts?.length > 0 && !forceOverwrite` — con forceOverwrite
  // true, se sobrescribe y listo.
  const handleConfirmDynamicOverlapOverwrite = async () => {
    setShowDynamicOverlapPanel(false);
    setDynamicOverlapItems([]);
    await handleCreateTemplate(true);
  };

  const handleCancelDynamicOverlap = () => {
    setShowDynamicOverlapPanel(false);
    setDynamicOverlapItems([]);
  };

  if (!isOpen || !room) return null;

  return (
    <>
      <div className="room-schedule-modal-overlay" onClick={onClose}>
        <div className="room-schedule-modal" onClick={(e) => e.stopPropagation()}>

          {/* Header: title + tabs + close.
              R-46 (Bug A, 2026-05-28): sticky Q3=B inconsistency banner removed
              (CEO vote Q1=Reemplazar). See state-block above for rationale. */}
          <div className="modal-header-unified">
            <div className="modal-title-group">
              <h2>Gestión de Horarios - {room.name}</h2>
              <div className="modal-tabs">
                {[
                  { id: 'view', label: ' Ver Horarios' },
                  { id: 'add', label: ' Agregar Horarios' },
                  { id: 'single', label: ' Horario Único' },
                  { id: 'editSet', label: ' Editar Conjunto' },
                ].map(tab => (
                  <button
                    key={tab.id}
                    className={`tab ${activeTab === tab.id ? 'active' : ''}`}
                    onClick={() => setActiveTab(tab.id)}
                  >
                    {tab.label}
                  </button>
                ))}
              </div>
            </div>
            <button className="close-btn" onClick={onClose}></button>
          </div>

          {/* Body */}
          <div className="modal-body">
            {activeTab === 'view' && (
              <div className="full-width-viewer">
                {/* REFACTOR B-BE-1 (2026-05-30): bifurcación viewer dinámico vs clásico.
                    - Modo DINÁMICO: RoomScheduleViewerDynamic — slots on-the-fly desde
                      RoomAvailabilityServiceImpl.computeOnTheFlyAvailability.
                    - Modo CLÁSICO: RoomScheduleViewer — appointments AVAILABLE persistidos.
                    Mientras roomModeDetected=false, mostramos el clásico (es el comportamiento
                    legacy → no rompe nada para empresas sin dinámico activo). El re-render
                    al cambiar isRoomDynamicMode usa `key` distinto para forzar remount
                    (evita cacheos de useEffect del viewer con dependencias del modo viejo). */}
                {roomModeDetected && isRoomDynamicMode ? (
                  <RoomScheduleViewerDynamic
                    key={`viewer-dyn-${refreshKey}-${assignedRoomProfessional?.id || 'none'}`}
                    room={room}
                    assignedProfessional={assignedRoomProfessional}
                  />
                ) : (
                  <RoomScheduleViewer
                    key={`viewer-${refreshKey}`}
                    room={room}
                    onDeleteBatch={handleDeleteBatch}
                  />
                )}
              </div>
            )}

            {activeTab === 'editSet' && (
              <div className="full-width-viewer">
                <BulkEditView
                  roomId={room.id}
                  onSuccess={() => setRefreshKey(prev => prev + 1)}
                />
              </div>
            )}

            {(activeTab === 'add' || activeTab === 'single') && (
              <>
                {/* Left column: form */}
                <div className="config-column">
                  {activeTab === 'add' && (
                    <AddScheduleForm
                      availableServices={availableServices}
                      selectedService={selectedService}
                      onServiceChange={handleServiceChange}
                      isDynamicMode={isDynamicMode}
                      onDynamicModeChange={handleDynamicModeChange}
                      selectedServices={selectedServices}
                      onServiceToggle={handleServiceToggle}
                      onServiceDurationChange={handleServiceDurationChange}
                      slotDurationMinutes={slotDurationMinutes}
                      onSlotDurationChange={setSlotDurationMinutes}
                      hasBreaks={hasBreaks}
                      onHasBreaksChange={setHasBreaks}
                      breakDurationMinutes={breakDurationMinutes}
                      onBreakDurationChange={setBreakDurationMinutes}
                      capacity={capacity}
                      onCapacityChange={setCapacity}
                      roomCapacity={room?.capacity}
                      scheduleBlocks={scheduleBlocks}
                      globalStartTime={globalStartTime}
                      onGlobalStartTimeChange={setGlobalStartTime}
                      globalEndTime={globalEndTime}
                      onGlobalEndTimeChange={setGlobalEndTime}
                      onDayToggle={handleDayToggle}
                      getDayBlocks={getDayBlocks}
                      validFrom={validFrom}
                      onValidFromChange={setValidFrom}
                      validUntil={validUntil}
                      onValidUntilChange={setValidUntil}
                      availableProfessionals={availableProfessionals}
                      selectedProfessionals={selectedProfessionals}
                      onAddProfessional={handleAddProfessional}
                      onRemoveProfessional={(id) => setSelectedProfessionals(prev => prev.filter(p => p.id !== id))}
                      professionalServices={professionalServices}
                      submitting={submitting}
                      onPreview={handlePreview}
                      onSave={handleCreateTemplate}
                      showConflictWarning={showConflictWarning}
                      conflicts={conflicts}
                      hasBlockingConflicts={hasBlockingConflicts}
                      appointmentsToDelete={appointmentsToDelete}
                      onCancelConflict={() => { setShowConflictWarning(false); setHasBlockingConflicts(false); setConflicts([]); }}
                      onConfirmOverwrite={() => { setShowConflictWarning(false); handleCreateTemplate(true); }}
                    />
                  )}

                  {activeTab === 'single' && (
                    <SingleScheduleForm
                      availableServices={availableServices}
                      singleService={singleService}
                      onSingleServiceChange={handleSingleServiceChange}
                      singleDate={singleDate}
                      onSingleDateChange={setSingleDate}
                      singleStartTime={singleStartTime}
                      onSingleStartTimeChange={setSingleStartTime}
                      singleEndTime={singleEndTime}
                      onSingleEndTimeChange={setSingleEndTime}
                      availableProfessionals={availableProfessionals}
                      singleProfessionals={singleProfessionals}
                      onAddSingleProfessional={(prof) => setSingleProfessionals(prev => [...prev, prof])}
                      onRemoveSingleProfessional={(id) => setSingleProfessionals(prev => prev.filter(p => p.id !== id))}
                      singleCapacity={singleCapacity}
                      onSingleCapacityChange={setSingleCapacity}
                      roomCapacity={room?.capacity}
                      blockedDatesSet={blockedDatesSet}
                      submittingSingle={submittingSingle}
                      onCreateSingle={handleCreateSingleAppointment}
                      showSingleConflictWarning={showSingleConflictWarning}
                      singleConflicts={singleConflicts}
                      singleHasBlockingConflicts={singleHasBlockingConflicts}
                      singleAppointmentsToDelete={singleAppointmentsToDelete}
                      onCancelSingleConflict={() => { setShowSingleConflictWarning(false); setSingleHasBlockingConflicts(false); setSingleConflicts([]); }}
                      onConfirmSingleOverwrite={() => { setShowSingleConflictWarning(false); handleCreateSingleAppointment(true); }}
                    />
                  )}
                </div>

                {/* Right column: calendar preview */}
                <div className="calendar-column">
                  {activeTab === 'add' && (
                    <>
                      <CalendarLegend blockedDatesSet={blockedDatesSet} newSlotLabel="Nuevos turnos (preview)" />
                      {/* R-46 (SD-6 CEO 2026-05-29 D1=A): "simulador del cliente".
                          Chips alternan uno por vez — NO comparación lado a lado.
                          Chip default "Disponibilidad sala" (gris) = ventana pelada sin subdivisión.
                          Chips por servicio = cómo verá la ventana subdividida un cliente
                          que reserve ese servicio (color por servicio, mismo ciclo DYNAMIC_PREVIEW_COLORS).
                          Visible siempre en modo dinámico (>=0 servicios), porque la ventana sala
                          es válida sin servicios tildados — owner ve el techo antes de habilitar
                          el primer servicio. */}
                      {isDynamicMode && (
                        <>
                          <div
                            className="rsm-preview-service-selector"
                            role="group"
                            aria-label="Simulador del cliente — alternar entre disponibilidad de sala y vista por servicio"
                          >
                            <span className="rsm-preview-selector-label">
                              Cómo lo verá el cliente:
                            </span>
                            <button
                              type="button"
                              onClick={() => setPreviewServiceFilter('room')}
                              aria-pressed={previewServiceFilter === 'room'}
                              className={`rsm-preview-svc-chip rsm-preview-svc-chip--room ${previewServiceFilter === 'room' ? 'rsm-preview-svc-chip--active' : ''}`}
                            >
                              <span
                                aria-hidden="true"
                                className="rsm-preview-svc-chip__dot"
                                style={{ background: previewServiceFilter === 'room' ? '#fff' : '#6b7280' }}
                              />
                              Disponibilidad sala
                            </button>
                            {/* R-46 (SD7-Q6=A 2026-05-29): cap visible chips a 4.
                                Si owner tildó 5+, mostramos los primeros 4 + chip "+N más" no-clickeable
                                con tooltip que orienta al selector arriba. CEO literal: "Tenés N servicios
                                más, vé al selector arriba". Cap 4 no afecta generación de slots (sigue
                                generando para los N tildados), solo limita la UI del selector visual. */}
                            {(() => {
                              const CHIP_CAP = 4;
                              const visibleSvcs = selectedServices.slice(0, CHIP_CAP);
                              const hiddenCount = selectedServices.length - CHIP_CAP;
                              return (
                                <>
                                  {visibleSvcs.map((svcEntry, idx) => {
                                    // R-46: same color cycle as preview generation (DYNAMIC_PREVIEW_COLORS) —
                                    // visual continuity entre chip y slots coloreados en el calendario.
                                    const color = DYNAMIC_PREVIEW_COLORS[idx % DYNAMIC_PREVIEW_COLORS.length];
                                    // R-46 (SD7-Q5=A 2026-05-29): pattern visual además de color (a11y WCAG
                                    // color-blind safe). Pareo 1:1 con DYNAMIC_PREVIEW_COLORS por idx estable.
                                    const pattern = getServicePattern(idx);
                                    const patternClass = `rsm-pattern-${pattern}`;
                                    const svc = availableServices.find(s => s.id === svcEntry.serviceId);
                                    const svcName = svc?.name || `Servicio #${svcEntry.serviceId}`;
                                    const isActive = previewServiceFilter === svcEntry.serviceId;
                                    // R-46: NaN-safe duration display (matches preview generation).
                                    const rawOverride = svcEntry.slotDurationOverrideMinutes;
                                    const duration = Number.isFinite(rawOverride) && rawOverride > 0
                                      ? rawOverride
                                      : (svc?.durationMinutes ?? 45);
                                    return (
                                      <button
                                        key={svcEntry.serviceId}
                                        type="button"
                                        onClick={() => setPreviewServiceFilter(svcEntry.serviceId)}
                                        aria-pressed={isActive}
                                        // R-46 (SD7-Q5=A): patternClass se aplica solo cuando active —
                                        // el overlay blanco solo es visible sobre el background coloreado.
                                        // Inactive: el dot SÍ lleva pattern para que el color-blind owner
                                        // identifique cada servicio aún sin click.
                                        className={`rsm-preview-svc-chip ${isActive ? `rsm-preview-svc-chip--active ${patternClass}` : ''}`}
                                        // R-46: el color por servicio NO está en tokens (es per-servicio),
                                        // se aplica inline al border/background activo. Token equivalente
                                        // requeriría 5 vars custom — over-engineering por design.
                                        style={isActive ? { borderColor: color, background: color, color: '#fff' } : undefined}
                                        aria-label={`Servicio ${svcName}, duración ${duration} minutos, patrón visual ${pattern}`}
                                      >
                                        <span
                                          aria-hidden="true"
                                          className={`rsm-preview-svc-chip__dot ${patternClass}`}
                                          style={{ background: isActive ? '#fff' : color }}
                                        />
                                        {svcName} · {duration} min
                                      </button>
                                    );
                                  })}
                                  {hiddenCount > 0 && (
                                    <span
                                      className="rsm-preview-svc-chip--more"
                                      role="note"
                                      title={`Tenés ${hiddenCount} servicio${hiddenCount === 1 ? '' : 's'} más tildado${hiddenCount === 1 ? '' : 's'}. Mirá la lista completa en el selector de servicios arriba.`}
                                      aria-label={`Hay ${hiddenCount} servicios más, visibles en el selector arriba`}
                                    >
                                      +{hiddenCount} más
                                    </span>
                                  )}
                                </>
                              );
                            })()}
                          </div>
                          {/* R-46 (SD7-Q2=A 2026-05-29): subtítulo PERMANENTE "Vas a guardar N servicios: lista".
                              CEO literal voto Q2=A: "Lista dinámica de nombre + duración por servicio tildado.
                              SIEMPRE visible, no solo cuando filtra individual". Reason: redundancia textual
                              defensiva contra el "bug mental" — owner ve siempre cuántos y cuáles guarda,
                              independiente del chip activo. Visible solo cuando hay 1+ servicios tildados;
                              con 0 servicios el preview muestra solo "Disponibilidad sala" y no hay nada que
                              listar todavía. */}
                          {selectedServices.length > 0 && (
                            <p className="rsm-preview-services-summary" role="status">
                              <strong>Vas a guardar {selectedServices.length} servicio{selectedServices.length === 1 ? '' : 's'}:</strong>
                              {' '}
                              {selectedServices.map((svcEntry, idx) => {
                                const svc = availableServices.find(s => s.id === svcEntry.serviceId);
                                const svcName = svc?.name || `Servicio #${svcEntry.serviceId}`;
                                const rawOverride = svcEntry.slotDurationOverrideMinutes;
                                const duration = Number.isFinite(rawOverride) && rawOverride > 0
                                  ? rawOverride
                                  : (svc?.durationMinutes ?? 45);
                                const sep = idx === selectedServices.length - 1
                                  ? ''
                                  : (idx === selectedServices.length - 2 ? ' y ' : ', ');
                                return (
                                  <React.Fragment key={svcEntry.serviceId}>
                                    {svcName} ({duration} min){sep}
                                  </React.Fragment>
                                );
                              })}.
                            </p>
                          )}
                          {/* R-46 (SD-6 CEO 2026-05-29): subtítulo dinámico. CEO literal:
                              - 'room' → "Cada cliente verá esto subdividido según el servicio que elija"
                              - servicio → "Así verá los horarios un cliente que reserve [name · Xm]". */}
                          <p className="rsm-preview-subtitle">
                            {(() => {
                              if (previewServiceFilter === 'room') {
                                return 'Cada cliente verá esto subdividido según el servicio que elija.';
                              }
                              const svcEntry = selectedServices.find(s => s.serviceId === previewServiceFilter);
                              const svc = availableServices.find(s => s.id === previewServiceFilter);
                              if (!svc || !svcEntry) {
                                // Fallback durante race condition del effect — render seguro.
                                return 'Cada cliente verá esto subdividido según el servicio que elija.';
                              }
                              const rawOverride = svcEntry.slotDurationOverrideMinutes;
                              const dur = Number.isFinite(rawOverride) && rawOverride > 0
                                ? rawOverride
                                : (svc.durationMinutes ?? 45);
                              return `Así verá los horarios un cliente que reserve ${svc.name} · ${dur} min.`;
                            })()}
                          </p>
                          {/* R-46 (SD7-Q7=A 2026-05-29): nota permanente "Aunque veas solo X, al guardar
                              se crean los N". CEO literal voto Q7=A: aparece SOLO cuando previewServiceFilter
                              es servicio individual (NO 'room') Y hay 2+ servicios tildados (plural).
                              Reason: defensa redundante contra el "bug mental" — el chip activo sugiere
                              "solo voy a guardar esto", pero al guardar se generan los N. Texto literal
                              criollo con el nombre del servicio activo. */}
                          {previewServiceFilter !== 'room' && selectedServices.length > 1 && (() => {
                            const activeSvc = availableServices.find(s => s.id === previewServiceFilter);
                            const activeName = activeSvc?.name || 'este servicio';
                            return (
                              <p className="rsm-preview-note-multi" role="status">
                                <span className="rsm-preview-note-multi__icon" aria-hidden="true">i</span>
                                <span>
                                  Aunque veas solo <strong>{activeName}</strong>, al guardar se crean los <strong>{selectedServices.length}</strong> servicios tildados.
                                </span>
                              </p>
                            );
                          })()}
                        </>
                      )}
                      {/* R-46 (SD-6 D3=B 2026-05-29): desktop = AdvancedCalendar grid semanal.
                          Mobile (≤768px CSS) = MobileDailySlotsList con tabs día + lista vertical.
                          Ambos render simultáneo, CSS decide cuál se muestra — evita race condition
                          de hydration con matchMedia + previene flashes. */}
                      <div className="rsm-preview-desktop">
                        <AdvancedCalendar
                          appointments={[...existingAppointments, ...previewAppointments]}
                          schedule={addScheduleData.schedule}
                          startHour={addScheduleData.startHour}
                          endHour={addScheduleData.endHour}
                          defaultView="week"
                          containerHeight="100%"
                          canCreate={false}
                          canEdit={false}
                          canDelete={false}
                          showModal={false}
                          showToolbar={true}
                          slotDuration={slotDurationMinutes}
                          storageKeyPrefix={`room_${room.id}_add_`}
                          blockedDates={blockedDatesSet}
                        />
                      </div>
                      <div className="rsm-preview-mobile">
                        <MobileDailySlotsList
                          previewAppointments={previewAppointments}
                          existingAppointments={existingAppointments}
                          blockedDatesSet={blockedDatesSet}
                          selectedServices={selectedServices}
                        />
                      </div>
                      {/* R-46 (SD7-Q3=B 2026-05-29): spinner global "Creando horarios para N servicios…"
                          CEO literal voto Q3=B: spinner simple, no panel detallado por servicio.
                          Solo se monta cuando submitting && isDynamicMode — el modo clásico ya muestra
                          "Guardando..." en el botón, no necesita overlay. La calendar-column tiene
                          position: relative en CSS para que el overlay (position absolute inset:0) cubra
                          solo el preview, no el modal entero — el form sigue visible/desactivado por
                          dynamicCanSave en AddScheduleForm. */}
                      {submitting && isDynamicMode && (
                        <div className="rsm-dynamic-save-overlay" role="status" aria-live="polite">
                          <div className="rsm-dynamic-save-overlay__spinner" aria-hidden="true" />
                          <div className="rsm-dynamic-save-overlay__text">
                            Creando horarios para {selectedServices.length} servicio{selectedServices.length === 1 ? '' : 's'}…
                          </div>
                        </div>
                      )}
                    </>
                  )}

                  {activeTab === 'single' && (
                    <>
                      <CalendarLegend blockedDatesSet={blockedDatesSet} newSlotLabel="Nuevo turno (preview)" />
                      <AdvancedCalendar
                        appointments={[...existingAppointments, ...singlePreviewAppointments]}
                        schedule={singleScheduleData.schedule}
                        startHour={singleScheduleData.startHour}
                        endHour={singleScheduleData.endHour}
                        defaultView="week"
                        containerHeight="100%"
                        canCreate={false}
                        canEdit={false}
                        canDelete={false}
                        showModal={false}
                        showToolbar={true}
                        slotDuration={60}
                        storageKeyPrefix={`room_${room.id}_single_`}
                        blockedDates={blockedDatesSet}
                      />
                    </>
                  )}
                </div>
              </>
            )}
          </div>
        </div>
      </div>

      {/* Professional conflict modal — Agregar Horarios */}
      <ProfessionalConflictModal
        isOpen={showProfessionalConflictModal}
        conflicts={professionalConflicts}
        currentIndex={currentProfessionalIndex}
        decisions={professionalDecisions}
        roomName={room?.name}
        onDecisionChange={(professionalId, decision) =>
          setProfessionalDecisions(prev => ({ ...prev, [professionalId]: decision }))
        }
        onNavigate={setCurrentProfessionalIndex}
        onCancel={() => {
          setShowProfessionalConflictModal(false);
          setProfessionalConflicts([]);
          setProfessionalDecisions({});
          setSubmitting(false);
        }}
        onApply={handleApplyProfessionalDecisions}
      />

      {/* Professional conflict modal — Horario Único */}
      <ProfessionalConflictModal
        isOpen={showSingleProfessionalConflictModal}
        conflicts={singleProfessionalConflicts}
        currentIndex={currentSingleProfessionalIndex}
        decisions={singleProfessionalDecisions}
        roomName={room?.name}
        onDecisionChange={(professionalId, decision) =>
          setSingleProfessionalDecisions(prev => ({ ...prev, [professionalId]: decision }))
        }
        onNavigate={setCurrentSingleProfessionalIndex}
        onCancel={() => {
          setShowSingleProfessionalConflictModal(false);
          setSingleProfessionalConflicts([]);
          setSingleProfessionalDecisions({});
          setSubmittingSingle(false);
        }}
        onApply={handleApplySingleProfessionalDecisions}
      />

      {/* Service warning modal (modos SINGLE + BATCH-DYNAMIC).
          R-46 (Bug A 2026-05-28): el modal interno decide qué modo render según
          presence de pendingServices (BATCH-DYNAMIC: 1 prof × N servicios) o
          selectedService solo (SINGLE: 1 prof × 1 servicio). El handler unico
          handleConfirmServiceWarning routea segun los pending* states. */}
      <ServiceWarningModal
        show={showServiceWarningModal && pendingBatchProfessionals.length === 0}
        pendingProfessional={pendingProfessionalAssignment}
        selectedService={selectedService}
        pendingServices={pendingBatchServices.length > 0 ? pendingBatchServices : undefined}
        onCancel={() => {
          setShowServiceWarningModal(false);
          setPendingProfessionalAssignment(null);
          setPendingBatchServices([]);
        }}
        onConfirm={handleConfirmServiceWarning}
      />

      {/* Batch assign warning modal (modo BATCH-CLASSIC: N profs × 1 servicio).
          R-46 (Bug A 2026-05-28): separado del ServiceWarningModal porque la
          inversión (N profs vs N servicios) cambia el copy y la lista. */}
      <BatchAssignWarningModal
        show={showServiceWarningModal && pendingBatchProfessionals.length > 0}
        pendingProfessionals={pendingBatchProfessionals}
        selectedService={selectedService}
        onCancel={() => {
          setShowServiceWarningModal(false);
          setPendingBatchProfessionals([]);
        }}
        onConfirm={handleConfirmServiceWarning}
      />

      {/* Final confirmation modal */}
      <ConfirmationSummaryModal
        isOpen={showConfirmationModal}
        professionalSummaries={confirmationSummary}
        onCancel={() => {
          setShowConfirmationModal(false);
          setConfirmationSummary([]);
          setPendingBackendDecisions(null);
          setSubmitting(false);
          setSubmittingSingle(false);
        }}
        onConfirm={handleConfirmFinalSummary}
      />

      {/* SD7-Q4=B (CEO 2026-05-29): panel consolidado de overlap dinámico.
          REEMPLAZA la cascada de toasts del modo dinámico (modelo viejo
          `failedServiceReports.slice(0,3).forEach(showToast)` — verificado eliminado
          en handleCreateTemplate). CEO literal: "panel consolidado, pero
          'Sobrescribir' global, aplica a todos conflictados juntos".
          - Items pueden ser succeded (verde) o failed (warning) — full transparencia.
          - Si TODOS son success no se abre (handler de overlap solo dispara con
            failedServiceReports.length > 0).
          - "Sobrescribir todo" → handleCreateTemplate(true) re-ejecuta el batch
            entero con forceOverwrite=true. El backend maneja idempotencia por batchId. */}
      {showDynamicOverlapPanel && dynamicOverlapItems.length > 0 && (
        <div
          className="rsm-dyn-overlap-modal-overlay"
          onClick={(e) => { if (e.target === e.currentTarget) handleCancelDynamicOverlap(); }}
          role="dialog"
          aria-modal="true"
          aria-labelledby="rsm-dyn-overlap-title"
        >
          <div className="rsm-dyn-overlap-modal">
            <div className="rsm-dyn-overlap-modal__header">
              <h3 id="rsm-dyn-overlap-title">Algunos servicios entraron en conflicto</h3>
              <p>
                Hay turnos preexistentes que se solapan con los nuevos. Podés sobrescribir
                todo (eliminar los viejos y crear los nuevos) o cancelar para revisar.
              </p>
            </div>
            <div className="rsm-dyn-overlap-modal__body">
              <p className="rsm-dyn-overlap-modal__summary">
                <strong>{dynamicOverlapItems.filter(i => !i.isSuccess).length}</strong> servicio
                {dynamicOverlapItems.filter(i => !i.isSuccess).length === 1 ? ' tuvo' : 's tuvieron'} problemas;{' '}
                <strong>{dynamicOverlapItems.filter(i => i.isSuccess).length}</strong> se guardaron correctamente.
              </p>
              <ul className="rsm-dyn-overlap-modal__list">
                {dynamicOverlapItems.map((item, idx) => (
                  <li
                    key={`${item.svcName}-${idx}`}
                    className={`rsm-dyn-overlap-modal__item ${item.isSuccess ? 'rsm-dyn-overlap-modal__item--success' : ''}`}
                  >
                    <div className="rsm-dyn-overlap-modal__item-name">
                      {item.isSuccess ? 'OK' : '⚠'} {item.svcName}
                    </div>
                    <div className="rsm-dyn-overlap-modal__item-reason">{item.reason}</div>
                  </li>
                ))}
              </ul>
            </div>
            <div className="rsm-dyn-overlap-modal__actions">
              <button
                type="button"
                className="rsm-dyn-overlap-modal__btn-cancel"
                onClick={handleCancelDynamicOverlap}
                disabled={submitting}
              >
                Cancelar
              </button>
              <button
                type="button"
                className="rsm-dyn-overlap-modal__btn-overwrite"
                onClick={handleConfirmDynamicOverlapOverwrite}
                disabled={submitting || dynamicOverlapItems.filter(i => !i.isSuccess).length === 0}
              >
                {submitting ? 'Guardando…' : 'Sobrescribir todo'}
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
};

export default RoomScheduleModal;
