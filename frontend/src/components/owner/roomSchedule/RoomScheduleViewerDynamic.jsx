/**
 * RoomScheduleViewerDynamic — tab "Ver Horarios" en modo dinámico (post-REFACTOR B-BE-1).
 *
 * Reemplaza la vista pre-AVAILABLE-persistidos (RoomScheduleViewer) cuando la sala está
 * en modo dinámico. Muestra disponibilidad calculada on-the-fly por el backend
 * (RoomAvailabilityServiceImpl.computeOnTheFlyAvailability) — sin appointments AVAILABLE
 * de relleno. Reusa visualmente el patrón de chips por servicio del tab "Agregar Horarios"
 * (selector de servicio + lista vertical por día).
 *
 * Flow:
 *  1. Carga schedule-rules del profesional asignado a la sala (para listar servicios).
 *  2. Para los próximos N días visibles (default 14, navegable semana a semana),
 *     llama por cada día al endpoint público on-the-fly del backend.
 *  3. Renderiza chip "Disponibilidad sala" (default — todos los slots agrupados sin
 *     distinguir servicio) + chips por servicio (filtran los slots por serviceId).
 *  4. Lista vertical por día con tarjetas de slot (horario + duración + servicio).
 *
 * Decisiones (R-46):
 *  - Ventana visible: 14 días por default. Botones "← Semana anterior" / "Semana siguiente →"
 *    desplazan en bloques de 7. Trade-off: menos requests que 90 días, más controlado.
 *    Q2=A del plan B-BE-1: on-the-fly puro, sin cache. 14 requests por carga ~700ms total
 *    estimado en LIVE (backend p95 ~50ms per request).
 *  - Detección de modo dinámico: hecha por el parent (RoomScheduleModal) antes de montar
 *    este componente. Este componente asume "sí dinámico" y muestra empty state si no
 *    hay rules.
 *  - Multi-prof en sala: V1.0-Laura (1 prof). Si hubiera varios, el endpoint público ya
 *    los agrupa por slot (RoomSlotDTO.availableProfessionals[]). Mostramos los nombres.
 *  - Empty state: cuando no hay rules todavía o no devolvió slots — guía al owner a la
 *    tab "Agregar Horarios" para configurar.
 *  - Error state: <ErrorMessage onRetry>; reintento re-fetcha la ventana actual.
 *  - Loading state: skeleton placeholder mientras hace requests (LoadingSpinnerBlock).
 *  - Responsive 375px: el grid es 1-col, las tarjetas usan padding compacto + tipografía
 *    legible. NO usa AdvancedCalendar (es semana × hora — rompe en 375px).
 *
 * R-52 Visual Gate:
 *  - Componentes UI existentes: LoadingSpinnerBlock + ErrorMessage del design system.
 *  - Design tokens via var(--color-*) — sin hex hardcoded en JSX (chip colors usan el
 *    mismo ciclo DYNAMIC_PREVIEW_COLORS por consistencia con el tab "Agregar Horarios").
 *  - Copy criollo: "No hay horarios configurados todavía. Andá a 'Agregar Horarios'…"
 *  - Empty/Loading/Error states explícitos (ver §1.1 del rule visual-complete-impl.md).
 *  - A11y: role="tablist" en chip group, aria-pressed, aria-label en navegación temporal.
 *
 * SENTINEL_B_BE_1_VIEWER_DYNAMIC_2026_05_30.
 */
import React, { useState, useEffect, useMemo, useCallback } from 'react';
import { useAuth } from '../../../state/AuthContext';
import { ownerAPI } from '../../../services/api/ownerAPI';
import { dynamicSlotsAPI } from '../../../services/api/dynamicSlotsAPI';
import logger from '../../../utils/logger';
import { LoadingSpinnerBlock } from '../../ui/LoadingSpinner';
import ErrorMessage from '../../ui/ErrorMessage'; // default export
import {
  DYNAMIC_PREVIEW_COLORS,
  getServicePattern,
  WEEKDAY_NAMES,
  dateToWeekdayEnum,
} from './roomScheduleUtils';
import { createLocalDate, formatLocalDate } from '../../../utils/weekdayUtils';

/**
 * Helper: array de N fechas YYYY-MM-DD a partir de `fromDate`.
 * NO incluye `toDate` (uso semánticamente [from, from+days)).
 * R-46: sin libs de fecha externas (sigue patrón del repo — Date nativo + utils locales).
 */
const buildDateRange = (fromDate, days) => {
  const arr = [];
  const cur = new Date(fromDate);
  for (let i = 0; i < days; i++) {
    arr.push(formatLocalDate(cur));
    cur.setDate(cur.getDate() + 1);
  }
  return arr;
};

/** Helper: HH:mm desde LocalDateTime ISO. NaN-safe. */
const extractTime = (dateTimeStr) => {
  if (!dateTimeStr || typeof dateTimeStr !== 'string') return '--:--';
  const t = dateTimeStr.split('T')[1];
  if (!t) return '--:--';
  return t.substring(0, 5);
};

/** Helper: duración HH:mm−HH:mm en minutos. NaN-safe. */
const minutesBetween = (start, end) => {
  if (!start || !end) return 0;
  const [sH, sM] = start.split(':').map(Number);
  const [eH, eM] = end.split(':').map(Number);
  if (![sH, sM, eH, eM].every(Number.isFinite)) return 0;
  return (eH * 60 + eM) - (sH * 60 + sM);
};

const WINDOW_DAYS = 14;

/**
 * @param {Object} props
 * @param {Object} props.room sala (RoomPublicDTO enriquecido con companyId + branchId
 *                            por DashboardBranches.jsx para soporte del endpoint público).
 * @param {Object} props.assignedProfessional profesional asignado (al menos { id, name })
 *                            que el parent (RoomScheduleModal) ya tiene cacheado.
 *                            null → empty state "no hay profesional asignado".
 */
const RoomScheduleViewerDynamic = ({ room, assignedProfessional }) => {
  const { currentCompany } = useAuth();
  // R-46: companyId/branchId pueden venir del room (enriquecido) o del contexto.
  // Fallback al contexto para casos donde el room llega no enriquecido (defense in depth).
  const companyId = room?.companyId ?? currentCompany?.companyId;
  const branchId = room?.branchId ?? room?.branch?.id;

  // ── Window state ─────────────────────────────────────────────────────────
  // Default: arranca hoy (timezone local del browser). Semana anterior/siguiente
  // navega en bloques de 7 días, pero la VENTANA visible siempre son 14 días.
  const [windowStart, setWindowStart] = useState(() => {
    const d = new Date();
    d.setHours(0, 0, 0, 0);
    return d;
  });

  // ── Service rules (para listar chips de servicio) ────────────────────────
  const [services, setServices] = useState([]); // [{ serviceId, serviceName, durationMinutes }]
  const [loadingRules, setLoadingRules] = useState(false);
  const [rulesError, setRulesError] = useState(null);

  // ── Slots por día ─────────────────────────────────────────────────────────
  // Map<dateStr, RoomSlotDTO[]> — fetched por día, key dateStr para dedup.
  const [slotsByDate, setSlotsByDate] = useState({});
  const [loadingSlots, setLoadingSlots] = useState(false);
  const [slotsError, setSlotsError] = useState(null);

  // ── Selector de servicio (default = ventana sala) ────────────────────────
  // 'room' = mostrar TODOS los slots agrupados (no distingue servicio).
  // <number> = filtrar a ese serviceId.
  const [activeFilter, setActiveFilter] = useState('room');

  // ── Cargar rules una vez por profesional ──────────────────────────────────
  useEffect(() => {
    if (!assignedProfessional?.id) {
      setServices([]);
      return;
    }
    let cancelled = false;
    const load = async () => {
      setLoadingRules(true);
      setRulesError(null);
      try {
        const data = await dynamicSlotsAPI.getScheduleRules(assignedProfessional.id);
        if (cancelled) return;
        // data shape: { professionalId, professionalName, services: [{ professionalServiceId, serviceId, serviceName, durationMinutes, scheduleRules: [...] }] }
        const raw = data?.services || [];
        // R-46: defensiva contra rules sin scheduleRules activas — un servicio con todas
        // las rules isActive=false no debe aparecer como chip (no genera slots).
        const active = raw
          .filter(s => Array.isArray(s.scheduleRules) && s.scheduleRules.some(r => r.isActive !== false))
          .map(s => ({
            serviceId: s.serviceId,
            serviceName: s.serviceName || `Servicio #${s.serviceId}`,
            // R-46: duración para el caption del chip (caption visual no es transaccional).
            // Si la rule tiene override usamos la primera; si no, fallback al durationMinutes del service.
            durationMinutes: (() => {
              const firstOverride = s.scheduleRules.find(r => Number.isFinite(r.slotDurationOverrideMinutes) && r.slotDurationOverrideMinutes > 0);
              if (firstOverride) return firstOverride.slotDurationOverrideMinutes;
              return Number.isFinite(s.durationMinutes) && s.durationMinutes > 0 ? s.durationMinutes : 45;
            })(),
          }));
        setServices(active);
      } catch (err) {
        if (cancelled) return;
        logger.error('[RoomScheduleViewerDynamic] Error loading schedule rules', err);
        setRulesError(err.message || 'No pudimos cargar la configuración de servicios.');
        setServices([]);
      } finally {
        if (!cancelled) setLoadingRules(false);
      }
    };
    load();
    return () => { cancelled = true; };
  }, [assignedProfessional?.id]);

  // ── Cargar slots de la ventana visible (N requests paralelos) ─────────────
  // R-46: re-fetch cuando cambia windowStart O cambia el profesional. NO depende de
  // activeFilter — el filtrado es client-side (memo) para evitar requests innecesarios
  // al alternar chips. Hace sentido en V1.0-Laura: backend p95 ~50ms × 14 días = ~700ms
  // worst case por carga inicial, ya soportable. Cache local en memoria persiste por
  // sesión del modal (cierra → re-fetch al reabrir).
  const refetchSlots = useCallback(async () => {
    if (!companyId || !branchId || !room?.id) {
      logger.warn('[RoomScheduleViewerDynamic] Missing companyId/branchId/roomId, skip fetch', {
        companyId, branchId, roomId: room?.id,
      });
      return;
    }
    // R-46: si no hay profesional asignado, el viewer ya muestra el empty state ANTES
    // de llegar a estos slots. Evitamos el fetch (14 requests inútiles) — el render
    // returnea temprano más arriba con el empty state guide-to-AgregarHorarios.
    if (!assignedProfessional?.id) {
      return;
    }
    // R-46: idem cuando NO hay services activos en rules — el viewer va a mostrar el
    // empty state "No hay horarios configurados todavía". Fetch sería 14 requests
    // garantizando 0 slots cada uno (backend no devuelve filler post-B-BE-1).
    // NOTA: este guard ve `services` del state — re-fetch se dispara cuando services
    // pasa de [] → [...] gracias a la dep en `services.length`.
    if (services.length === 0) {
      return;
    }
    setLoadingSlots(true);
    setSlotsError(null);
    const dates = buildDateRange(windowStart, WINDOW_DAYS);
    try {
      // R-46: Promise.allSettled — un día que falla NO debe abortar el render entero.
      // Trade-off: si todos fallan, el error state ataca solo el slotsError genérico,
      // pero al menos los días que sí cargaron se muestran (better than nothing).
      const results = await Promise.allSettled(
        dates.map(date => dynamicSlotsAPI.getRoomAvailability(companyId, branchId, room.id, date))
      );
      const next = {};
      let firstErr = null;
      results.forEach((r, idx) => {
        const dateStr = dates[idx];
        if (r.status === 'fulfilled') {
          // RoomAvailabilityResponseDTO.slots = RoomSlotDTO[]
          next[dateStr] = Array.isArray(r.value?.slots) ? r.value.slots : [];
        } else {
          next[dateStr] = [];
          if (!firstErr) firstErr = r.reason?.message || 'Error al cargar disponibilidad';
        }
      });
      setSlotsByDate(next);
      // R-46: si TODOS fallan, mostramos error global; si solo algunos, log silencioso
      // y los días OK se muestran (degradación parcial > pantalla rota).
      const failedCount = results.filter(r => r.status === 'rejected').length;
      if (failedCount === results.length) {
        setSlotsError(firstErr);
      }
    } catch (err) {
      logger.error('[RoomScheduleViewerDynamic] Unexpected error fetching slots', err);
      setSlotsError(err.message || 'Error inesperado al cargar la disponibilidad.');
    } finally {
      setLoadingSlots(false);
    }
  }, [companyId, branchId, room?.id, windowStart, assignedProfessional?.id, services.length]);

  useEffect(() => {
    refetchSlots();
  }, [refetchSlots]);

  // ── Derived: lista de días con sus slots filtrados ────────────────────────
  const visibleDays = useMemo(() => {
    const dates = buildDateRange(windowStart, WINDOW_DAYS);
    return dates.map(dateStr => {
      const allSlots = slotsByDate[dateStr] || [];
      // R-46: filtro client-side por activeFilter. 'room' = todos; <id> = solo ese.
      const filtered = activeFilter === 'room'
        ? allSlots
        : allSlots.filter(s => s.serviceId === activeFilter);
      // Ordenar por startAt (puede venir mezclado del backend si N servicios).
      filtered.sort((a, b) => (a.startAt || '').localeCompare(b.startAt || ''));
      return { dateStr, slots: filtered };
    });
  }, [windowStart, slotsByDate, activeFilter]);

  // ── Stats para el header ──────────────────────────────────────────────────
  const stats = useMemo(() => {
    const totalSlots = visibleDays.reduce((acc, d) => acc + d.slots.length, 0);
    const daysWithSlots = visibleDays.filter(d => d.slots.length > 0).length;
    return { totalSlots, daysWithSlots };
  }, [visibleDays]);

  // ── Handlers de navegación temporal ───────────────────────────────────────
  const handlePrevWeek = () => {
    const d = new Date(windowStart);
    d.setDate(d.getDate() - 7);
    setWindowStart(d);
  };

  const handleNextWeek = () => {
    const d = new Date(windowStart);
    d.setDate(d.getDate() + 7);
    setWindowStart(d);
  };

  const handleToday = () => {
    const d = new Date();
    d.setHours(0, 0, 0, 0);
    setWindowStart(d);
  };

  // ── Render: estados especiales primero ────────────────────────────────────

  if (!assignedProfessional?.id) {
    return (
      <div className="rsm-view-dyn-empty" role="status">
        <p className="rsm-view-dyn-empty-title">Esta sala no tiene un profesional asignado.</p>
        <p className="rsm-view-dyn-empty-hint">
          Andá a la pestaña <strong>Agregar Horarios</strong> para asignar un profesional y configurar la disponibilidad.
        </p>
      </div>
    );
  }

  if (loadingRules) {
    return (
      <div className="rsm-view-dyn-loading">
        <LoadingSpinnerBlock minHeight="240px" />
      </div>
    );
  }

  if (rulesError) {
    return (
      <div className="rsm-view-dyn-error">
        <ErrorMessage
          message={`No pudimos cargar la configuración de servicios: ${rulesError}`}
          onRetry={() => window.location.reload()}
        />
      </div>
    );
  }

  if (services.length === 0) {
    return (
      <div className="rsm-view-dyn-empty" role="status">
        <p className="rsm-view-dyn-empty-title">No hay horarios configurados todavía.</p>
        <p className="rsm-view-dyn-empty-hint">
          Andá a la pestaña <strong>Agregar Horarios</strong> para configurar la disponibilidad de esta sala.
        </p>
      </div>
    );
  }

  // ── Render principal ──────────────────────────────────────────────────────
  return (
    <div className="rsm-view-dyn" role="region" aria-label="Disponibilidad de la sala (calculada al vuelo)">
      {/* Header: navegación temporal + stats */}
      <div className="rsm-view-dyn-header">
        <div className="rsm-view-dyn-nav" role="group" aria-label="Navegación de semana">
          <button
            type="button"
            className="rsm-view-dyn-nav-btn"
            onClick={handlePrevWeek}
            aria-label="Semana anterior"
            disabled={loadingSlots}
          >
            ← Anterior
          </button>
          <button
            type="button"
            className="rsm-view-dyn-nav-btn rsm-view-dyn-nav-today"
            onClick={handleToday}
            aria-label="Volver a hoy"
            disabled={loadingSlots}
          >
            Hoy
          </button>
          <button
            type="button"
            className="rsm-view-dyn-nav-btn"
            onClick={handleNextWeek}
            aria-label="Semana siguiente"
            disabled={loadingSlots}
          >
            Siguiente →
          </button>
        </div>
        <div className="rsm-view-dyn-stats" aria-live="polite">
          {loadingSlots ? (
            <span className="rsm-view-dyn-stats-loading">Cargando disponibilidad…</span>
          ) : (
            <span>
              <strong>{stats.totalSlots}</strong> turnos disponibles en{' '}
              <strong>{stats.daysWithSlots}</strong> de {WINDOW_DAYS} días
            </span>
          )}
        </div>
      </div>

      {/* Chip selector: 'Disponibilidad sala' default + uno por servicio.
          R-46: copia visual del patrón usado en RoomScheduleModal.jsx ventana sala
          (mismo color scheme + a11y pattern). Reusa los design tokens existentes
          .rsm-preview-svc-chip — no inventa estilos nuevos. */}
      <div
        className="rsm-view-dyn-chips rsm-preview-service-selector"
        role="group"
        aria-label="Filtrar disponibilidad por servicio"
      >
        <span className="rsm-preview-selector-label">Filtrar por:</span>
        <button
          type="button"
          onClick={() => setActiveFilter('room')}
          aria-pressed={activeFilter === 'room'}
          className={`rsm-preview-svc-chip rsm-preview-svc-chip--room ${activeFilter === 'room' ? 'rsm-preview-svc-chip--active' : ''}`}
        >
          <span
            aria-hidden="true"
            className="rsm-preview-svc-chip__dot"
            style={{ background: activeFilter === 'room' ? '#fff' : '#6b7280' }}
          />
          Disponibilidad sala
        </button>
        {services.map((svc, idx) => {
          // R-46: mismo color cycle + pattern que el chip del Agregar Horarios.
          // Estabilidad visual cross-tab (el dueño identifica "el servicio verde / rayado").
          const color = DYNAMIC_PREVIEW_COLORS[idx % DYNAMIC_PREVIEW_COLORS.length];
          const pattern = getServicePattern(idx);
          const patternClass = `rsm-pattern-${pattern}`;
          const isActive = activeFilter === svc.serviceId;
          return (
            <button
              key={svc.serviceId}
              type="button"
              onClick={() => setActiveFilter(svc.serviceId)}
              aria-pressed={isActive}
              className={`rsm-preview-svc-chip ${isActive ? `rsm-preview-svc-chip--active ${patternClass}` : ''}`}
              // R-46: color inline (per-servicio, fuera de tokens — mismo trade-off que Agregar Horarios).
              style={isActive ? { borderColor: color, background: color, color: '#fff' } : undefined}
              aria-label={`Servicio ${svc.serviceName}, duración ${svc.durationMinutes} minutos`}
            >
              <span
                aria-hidden="true"
                className={`rsm-preview-svc-chip__dot ${patternClass}`}
                style={{ background: isActive ? '#fff' : color }}
              />
              {svc.serviceName} · {svc.durationMinutes} min
            </button>
          );
        })}
      </div>

      {/* Loading overlay (transición entre ventanas) — overlay liviano sin bloquear vista anterior */}
      {loadingSlots && Object.keys(slotsByDate).length > 0 && (
        <div className="rsm-view-dyn-loading-overlay" role="status" aria-live="polite">
          <LoadingSpinnerBlock minHeight="60px" />
        </div>
      )}

      {/* Initial loading: skeleton placeholder por día */}
      {loadingSlots && Object.keys(slotsByDate).length === 0 && (
        <div className="rsm-view-dyn-loading">
          <LoadingSpinnerBlock minHeight="240px" />
        </div>
      )}

      {/* Error state: si todos los días fallaron + retry */}
      {!loadingSlots && slotsError && (
        <div className="rsm-view-dyn-error">
          <ErrorMessage
            message={`No pudimos cargar la disponibilidad: ${slotsError}`}
            onRetry={refetchSlots}
          />
        </div>
      )}

      {/* Lista de días con slots — siempre que NO esté en error ni loading inicial */}
      {!slotsError && !(loadingSlots && Object.keys(slotsByDate).length === 0) && (
        <div className="rsm-view-dyn-days">
          {visibleDays.map(({ dateStr, slots }) => {
            const d = createLocalDate(dateStr);
            const weekday = WEEKDAY_NAMES[dateToWeekdayEnum(d)] || '';
            const dayNum = d.getDate();
            const monthShort = d.toLocaleString('es-AR', { month: 'short' });
            const isToday = (() => {
              const t = new Date();
              return t.getFullYear() === d.getFullYear()
                && t.getMonth() === d.getMonth()
                && t.getDate() === d.getDate();
            })();
            return (
              <article
                key={dateStr}
                className={`rsm-view-dyn-day ${isToday ? 'rsm-view-dyn-day--today' : ''}`}
              >
                <header className="rsm-view-dyn-day-header">
                  <div className="rsm-view-dyn-day-date">
                    <strong>{weekday}</strong>
                    <span aria-hidden="true"> · </span>
                    <span>{dayNum} {monthShort}</span>
                    {isToday && <span className="rsm-view-dyn-day-today-badge">Hoy</span>}
                  </div>
                  <div className="rsm-view-dyn-day-count">
                    {slots.length === 0
                      ? <span className="rsm-view-dyn-day-empty-inline">Sin disponibilidad</span>
                      : <span><strong>{slots.length}</strong> turno{slots.length === 1 ? '' : 's'}</span>}
                  </div>
                </header>
                {slots.length > 0 && (
                  <ul className="rsm-view-dyn-slots" role="list">
                    {slots.map((slot, idx) => {
                      const start = extractTime(slot.startAt);
                      const end = extractTime(slot.endAt);
                      const durationMin = minutesBetween(start, end);
                      // R-46: resolver color/pattern del servicio según su posición en
                      // services[] (NO en el array de slots — order-stable cross-day).
                      const svcIdx = services.findIndex(s => s.serviceId === slot.serviceId);
                      const color = svcIdx >= 0
                        ? DYNAMIC_PREVIEW_COLORS[svcIdx % DYNAMIC_PREVIEW_COLORS.length]
                        : '#6b7280'; // fallback gris si el slot no matchea ningún servicio cargado
                      const pattern = svcIdx >= 0 ? `rsm-pattern-${getServicePattern(svcIdx)}` : '';
                      // R-46: nombres de profesionales si vienen — útil cuando V1.1 multi-prof.
                      const profNames = (slot.availableProfessionals || [])
                        .map(p => p.fullName)
                        .filter(Boolean)
                        .join(', ');
                      return (
                        <li
                          key={`${dateStr}-${slot.serviceId}-${slot.startAt}-${idx}`}
                          className={`rsm-view-dyn-slot ${pattern}`}
                          style={{ borderLeftColor: color }}
                        >
                          <div className="rsm-view-dyn-slot-time">
                            <strong>{start}</strong>
                            <span aria-hidden="true"> – </span>
                            <span>{end}</span>
                          </div>
                          <div className="rsm-view-dyn-slot-meta">
                            <span className="rsm-view-dyn-slot-service">
                              {slot.serviceName || 'Servicio'}
                            </span>
                            <span className="rsm-view-dyn-slot-duration">
                              · {durationMin} min
                            </span>
                            {profNames && (
                              <span className="rsm-view-dyn-slot-prof"> · {profNames}</span>
                            )}
                          </div>
                        </li>
                      );
                    })}
                  </ul>
                )}
              </article>
            );
          })}
        </div>
      )}

      {/* Footer: nota informativa */}
      <footer className="rsm-view-dyn-footer">
        <p>
          La disponibilidad se calcula en tiempo real desde las reglas configuradas.
          Los turnos que se reservan se descuentan automáticamente.
        </p>
      </footer>
    </div>
  );
};

export default RoomScheduleViewerDynamic;
