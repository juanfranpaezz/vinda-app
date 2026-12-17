/**
 * MobileDailySlotsList — vista mobile (≤768px CSS) del preview de slots dinámicos.
 *
 * R-46 (SD-6 D3=B CEO 2026-05-29): en mobile la grid semanal de AdvancedCalendar
 * rompe (overflow horizontal + slots ilegibles en 375px). CEO eligió B: tabs día
 * arriba + lista vertical scrollable abajo. Render simultáneo con AdvancedCalendar
 * (CSS decide cuál se muestra) — sin matchMedia ni hooks de viewport, evita
 * hydration mismatches y flashes en cambios de tamaño.
 *
 * Lee `previewAppointments` ya generados (mismo pipeline buildSlotsForService /
 * buildRoomWindowSlots). NO regenera nada — la fuente de verdad sigue siendo
 * el chip seleccionado en el selector global.
 *
 * Estados cubiertos (R-52):
 *   - Sin días activos / sin ventana → empty state con guía corta.
 *   - Día sin slots (ventana inactiva ese día) → "Sin turnos disponibles este día".
 *   - Día con slots → tarjetas verticales con horario + duración.
 *
 * NO maneja conflictos del cliente (componente owner-facing); el preview es
 * conceptual, no transaccional.
 *
 * SENTINEL_SD6_MOBILE_DAILY_SLOTS_LIST_2026_05_29.
 */
import React, { useMemo, useState, useEffect } from 'react';
import { WEEKDAYS_ORDERED, WEEKDAY_NAMES, dateToWeekdayEnum, getServicePattern } from './roomScheduleUtils';
import { createLocalDate } from '../../../utils/weekdayUtils';

/**
 * @param {Object} props
 * @param {Array} props.previewAppointments slots generados por previewAppointments memo
 * @param {Array} props.existingAppointments turnos ya creados (no se muestran acá, solo blockedDates)
 * @param {Set<string>} props.blockedDatesSet fechas bloqueadas YYYY-MM-DD (no se muestran en lista)
 * @param {Array} props.selectedServices array de { serviceId, ... } para resolver pattern index
 *               (SD7-Q5=A 2026-05-29 — a11y patrón visual además de color).
 */
const MobileDailySlotsList = ({ previewAppointments = [], existingAppointments = [], blockedDatesSet, selectedServices = [] }) => {
  // R-46: agrupar slots por weekday (no por date) — el preview se piensa por día de la
  // semana ("¿qué ve un cliente el martes?"), no por fecha calendar. Si el rango valid
  // cubre varios martes, todos colapsan a un solo tab "Martes" mostrando los slots típicos.
  const slotsByWeekday = useMemo(() => {
    const map = Object.fromEntries(WEEKDAYS_ORDERED.map(w => [w, []]));
    previewAppointments.forEach(apt => {
      // R-46: createLocalDate evita el bug de timezone (apt.date '2026-05-29' UTC ≠
      // weekday local). Misma utilidad que usa buildSlotsForService.
      const d = createLocalDate(apt.date);
      const w = dateToWeekdayEnum(d);
      // R-46: dedupe por hora-inicio dentro del weekday — si el rango cubre 4 martes,
      // mostramos UN set típico de slots, no 4 copias. Key = start+serviceId+duration.
      const key = `${apt.start}-${apt.serviceId ?? 'room'}-${apt.endMinutes - apt.startMinutes}`;
      if (!map[w].some(s => s.__key === key)) {
        map[w].push({ ...apt, __key: key });
      }
    });
    // Ordenar slots por start dentro de cada weekday.
    Object.values(map).forEach(list => list.sort((a, b) => a.startMinutes - b.startMinutes));
    return map;
  }, [previewAppointments]);

  // R-46: tab activo = primer weekday con slots. Si NO hay slots en ningún día,
  // primer weekday por default ('MONDAY') — empty state se renderiza igual.
  const weekdaysWithSlots = WEEKDAYS_ORDERED.filter(w => slotsByWeekday[w].length > 0);
  const defaultTab = weekdaysWithSlots[0] || 'MONDAY';
  const [activeTab, setActiveTab] = useState(defaultTab);

  // R-46: auto-switch al primer weekday con slots cuando cambia la data.
  // Si el día actualmente seleccionado se queda sin slots (owner deshabilita ese día),
  // saltamos al primero disponible para evitar mostrar empty silencioso.
  useEffect(() => {
    if (slotsByWeekday[activeTab]?.length > 0) return;
    if (weekdaysWithSlots.length > 0) {
      setActiveTab(weekdaysWithSlots[0]);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [previewAppointments]);

  // Empty state global: NO previews en ningún día — owner aún no configuró la ventana.
  if (previewAppointments.length === 0) {
    return (
      <div className="rsm-mobile-empty" role="status">
        <p className="rsm-mobile-empty-title">Configurá la ventana de la sala para ver el preview.</p>
        <p className="rsm-mobile-empty-hint">Marcá días, horario y al menos un servicio para simular cómo lo verá un cliente.</p>
      </div>
    );
  }

  const slotsForTab = slotsByWeekday[activeTab] || [];

  return (
    <div className="rsm-mobile-list" role="region" aria-label="Vista previa por día (mobile)">
      {/* Tabs día — solo se muestran weekdays con slots para evitar tabs vacíos */}
      <div className="rsm-mobile-tabs" role="tablist" aria-label="Días con disponibilidad">
        {weekdaysWithSlots.map(w => (
          <button
            key={w}
            type="button"
            role="tab"
            aria-selected={activeTab === w}
            className={`rsm-mobile-tab ${activeTab === w ? 'rsm-mobile-tab--active' : ''}`}
            onClick={() => setActiveTab(w)}
          >
            {/* WEEKDAY_NAMES devuelve "Lunes", "Martes"… — abreviamos a 3 letras para 375px */}
            {WEEKDAY_NAMES[w].slice(0, 3)}
          </button>
        ))}
      </div>

      {/* Lista vertical de slots del día activo */}
      <div className="rsm-mobile-slots" role="tabpanel" aria-label={`Slots de ${WEEKDAY_NAMES[activeTab]}`}>
        {slotsForTab.length === 0 ? (
          <p className="rsm-mobile-day-empty">Este día no tiene horarios configurados.</p>
        ) : (
          slotsForTab.map(apt => {
            const durationMin = apt.endMinutes - apt.startMinutes;
            const isRoomWindow = apt.isRoomWindow === true;
            // R-46 (SD7-Q5=A 2026-05-29): resolver pattern visual del servicio según su
            // posición en selectedServices[]. RoomWindow no lleva pattern (color neutro).
            // Si serviceId no matchea (race condition / data stale), 'solid' fallback.
            let patternClass = '';
            if (!isRoomWindow && apt.serviceId != null && selectedServices.length > 0) {
              const idx = selectedServices.findIndex(s => s.serviceId === apt.serviceId);
              if (idx >= 0) {
                patternClass = `rsm-pattern-${getServicePattern(idx)}`;
              }
            }
            return (
              <article
                key={apt.id}
                className={`rsm-mobile-slot-card ${isRoomWindow ? 'rsm-mobile-slot-card--room' : ''} ${patternClass}`}
                // R-46: borde color por servicio (visual continuity con chip).
                style={{ borderLeftColor: apt.color }}
              >
                <div className="rsm-mobile-slot-time">
                  <strong>{apt.start}</strong>
                  <span aria-hidden="true">·</span>
                  <span>{apt.end}</span>
                </div>
                <div className="rsm-mobile-slot-meta">
                  {isRoomWindow
                    ? `Ventana de sala · ${durationMin} min`
                    : `${apt.service} · ${durationMin} min`}
                </div>
              </article>
            );
          })
        )}
      </div>
    </div>
  );
};

export default MobileDailySlotsList;
