/**
 * Utility functions for RoomScheduleModal and its sub-components.
 * Pure functions — no React, no side effects.
 */

export const WEEKDAYS_ORDERED = [
  'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY',
];

export const DAYS_LABELS = {
  MONDAY: 'L', TUESDAY: 'M', WEDNESDAY: 'M', THURSDAY: 'J',
  FRIDAY: 'V', SATURDAY: 'S', SUNDAY: 'D',
};

export const WEEKDAY_NAMES = {
  MONDAY: 'Lunes',
  TUESDAY: 'Martes',
  WEDNESDAY: 'Miércoles',
  THURSDAY: 'Jueves',
  FRIDAY: 'Viernes',
  SATURDAY: 'Sábado',
  SUNDAY: 'Domingo',
};

/** Date.getDay() (0 = Sunday) → MONDAY-SUNDAY enum */
export const dateToWeekdayEnum = (date) => {
  const map = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'];
  return map[date.getDay()];
};

/** Weekday enum → ISO number (1-7) */
export const weekdayEnumToNumber = (weekday) => {
  const map = {
    MONDAY: 1, TUESDAY: 2, WEDNESDAY: 3, THURSDAY: 4,
    FRIDAY: 5, SATURDAY: 6, SUNDAY: 7,
  };
  return map[weekday];
};

export const getWeekdayName = (weekday) => WEEKDAY_NAMES[weekday] || weekday;
export const getWeekdayNameShort = (weekday) => DAYS_LABELS[weekday] || weekday[0];

/** Duration options 5–360 min in 5-min steps */
export const generateDurationOptions = () => {
  const options = [];
  for (let i = 5; i <= 360; i += 5) {
    options.push({ value: i, label: `${i} min` });
  }
  return options;
};

/** Time options 00:00–23:55 in 5-min steps */
export const generateTimeOptions = () => {
  const options = [];
  for (let h = 0; h < 24; h++) {
    for (let m = 0; m < 60; m += 5) {
      const hour = String(h).padStart(2, '0');
      const minute = String(m).padStart(2, '0');
      options.push({ value: `${hour}:${minute}`, label: `${hour}:${minute}` });
    }
  }
  return options;
};

/** Format minutes-since-midnight as 'HH:mm' */
export const formatMinutesToTime = (minutes) => {
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
};

/** Parse 'HH:mm' string to minutes since midnight */
export const parseTimeToMinutes = (timeStr) => {
  if (!timeStr) return 0;
  const [h, m] = timeStr.split(':').map(Number);
  return h * 60 + m;
};

// ─────────────────────────────────────────────────────────────────────────────
// Dynamic preview generation (H8/H9/H10 fix 2026-05-29)
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Distinct colors for dynamic-mode preview slots — one per service in order.
 * Cycles after 5; V1.0-Laura caps dynamic batches at ~5 services. Choice:
 * green (matches classic), then blue/purple/amber/pink for visual separation.
 */
export const DYNAMIC_PREVIEW_COLORS = ['#10b981', '#3b82f6', '#a855f7', '#f59e0b', '#ec4899'];

/**
 * SD7-Q5=A (CEO 2026-05-29): patrón visual ADEMÁS de color — a11y WCAG color-blind safe.
 * Cada pattern es un identificador CSS class-name suffix; el CSS aplica el background-image
 * correspondiente. Pareo 1:1 con DYNAMIC_PREVIEW_COLORS por índice estable — el primer
 * servicio tildado siempre es 'solid', el segundo 'striped-diag', etc. Si owner agrega un
 * 6to servicio el ciclo se repite (idx 5 → 'solid', igual que idx 0). Q6=A cap a 4 chips
 * visibles ya garantiza que en V1.0-Laura no se vea el ciclado.
 *
 * Patterns (ver CSS .rsm-pattern-* en RoomScheduleModal.css):
 *   solid         → background-color sin pattern overlay (default servicio 1)
 *   striped-diag  → rayas diagonales 45° (servicio 2)
 *   dotted        → puntos pequeños (servicio 3)
 *   striped-vert  → rayas verticales (servicio 4)
 *
 * NO usar SVG ni imágenes externas — CSS puro (linear-gradient + radial-gradient).
 */
export const DYNAMIC_PREVIEW_PATTERNS = ['solid', 'striped-diag', 'dotted', 'striped-vert'];

/**
 * Devuelve el pattern name para un índice de servicio (cicla a partir del 5to).
 * Pareo determinístico: el orden de tildado define el pattern (estable como DYNAMIC_PREVIEW_COLORS).
 *
 * @param {number} idx índice del servicio en selectedServices[]
 * @returns {string} pattern name ('solid' | 'striped-diag' | 'dotted' | 'striped-vert')
 */
export const getServicePattern = (idx) => {
  // R-46: defensa NaN — idx no finite (race condition) → 'solid' fallback estable.
  if (!Number.isFinite(idx) || idx < 0) return DYNAMIC_PREVIEW_PATTERNS[0];
  return DYNAMIC_PREVIEW_PATTERNS[idx % DYNAMIC_PREVIEW_PATTERNS.length];
};

/**
 * Pure function that generates slot previews for ONE service config.
 * Used by both classic mode (one call with the global duration) and dynamic
 * mode (one call per selected service, each with its own duration).
 *
 * NaN-safe by design: invalid duration or invalid HH:mm strings result in
 * an empty array rather than a corrupted slot stream (the H11 NaN warnings
 * reported by CEO 2026-05-29 came from emitting `value={NaN}` into the calendar).
 *
 * @param {Object} cfg
 * @param {Array} cfg.activeBlocks  schedule blocks with isActive + startTime + endTime
 * @param {string} cfg.validFromStr ISO date string 'YYYY-MM-DD' (inclusive)
 * @param {string} cfg.validUntilStr ISO date string 'YYYY-MM-DD' (inclusive)
 * @param {string} cfg.globalStartTime fallback HH:mm when block.startTime is empty
 * @param {string} cfg.globalEndTime fallback HH:mm when block.endTime is empty
 * @param {number} cfg.duration slot duration in minutes (>0 finite, else 45 fallback)
 * @param {boolean} cfg.applyBreaks classic-mode only — insert `breakDurationMinutes` between slots
 * @param {boolean} cfg.hasBreaks gate for break insertion
 * @param {number} cfg.breakDurationMinutes break length
 * @param {string|null} cfg.serviceName preview label suffix; null = classic generic
 * @param {number|null} cfg.serviceId  tag on each apt for downstream filtering
 * @param {string} cfg.color hex color for the calendar block
 * @param {string} cfg.idPrefix unique prefix for apt ids (no cross-service collisions)
 * @param {Object} cfg.room source for `companyName` (room.name); falls back to 'Sala'
 * @param {Function} cfg.createLocalDate timezone-safe date parser (injected by caller)
 * @param {Function} cfg.formatLocalDate timezone-safe date formatter (injected by caller)
 * @param {Function} cfg.dateToWeekdayEnum date → weekday enum (injected by caller)
 * @returns {Array} array of appointment-shaped objects ready for AdvancedCalendar
 */
export const buildSlotsForService = (cfg) => {
  const result = [];
  // R-46: NaN guard — invalid duration would produce an infinite while-loop OR NaN times.
  // Default to 45 (matches global default) rather than crash the preview.
  const duration = Number.isFinite(cfg.duration) && cfg.duration > 0 ? cfg.duration : 45;
  if (!cfg.activeBlocks || cfg.activeBlocks.length === 0) return result;
  if (!cfg.validFromStr || !cfg.validUntilStr) return result;

  const startDate = cfg.createLocalDate(cfg.validFromStr);
  const endDate = cfg.createLocalDate(cfg.validUntilStr);

  for (let cur = new Date(startDate); cur <= endDate; cur.setDate(cur.getDate() + 1)) {
    const dayOfWeek = cfg.dateToWeekdayEnum(cur);
    const dateStr = cfg.formatLocalDate(cur);
    const block = cfg.activeBlocks.find(b => b.weekday === dayOfWeek);
    if (!block) continue;

    const [startH, startM] = (block.startTime || cfg.globalStartTime || '').split(':').map(Number);
    const [endH, endM] = (block.endTime || cfg.globalEndTime || '').split(':').map(Number);
    // R-46: NaN guard — empty globalStartTime + empty block.startTime would emit NaN slots.
    if (!Number.isFinite(startH) || !Number.isFinite(startM)
        || !Number.isFinite(endH) || !Number.isFinite(endM)) continue;

    const startMinutes = startH * 60 + startM;
    const endMinutes = endH * 60 + endM;
    let currentTime = startMinutes;
    let slotIndex = 0;

    while (currentTime + duration <= endMinutes) {
      const slotStart = formatMinutesToTime(currentTime);
      const slotEnd = formatMinutesToTime(currentTime + duration);
      const labelPrefix = cfg.serviceName
        ? `${cfg.serviceName} #${slotIndex + 1}`
        : `Nuevo turno ${slotIndex + 1}`;
      result.push({
        id: `preview-${cfg.idPrefix}-${dateStr}-${slotIndex}`,
        date: dateStr,
        start: slotStart,
        end: slotEnd,
        startMinutes: currentTime,
        endMinutes: currentTime + duration,
        startAt: `${dateStr}T${slotStart}:00`,
        endAt: `${dateStr}T${slotEnd}:00`,
        title: labelPrefix,
        client: null,
        service: cfg.serviceName || 'Vista Previa',
        serviceId: cfg.serviceId ?? null, // R-46: tag for filtering by selector
        status: 'AVAILABLE',
        color: cfg.color,
        customColor: cfg.color,
        isPreview: true,
        companyName: cfg.room?.name || 'Sala',
        branchName: cfg.serviceName ? `Vista Previa — ${cfg.serviceName}` : 'Vista Previa',
        branchAddress: `Duración: ${duration} min`,
        roomNumber: '',
        professionals: [],
      });

      currentTime += duration;
      slotIndex++;
      // R-46: breaks ONLY in classic mode (dynamic services manage their own timing, SD-2
      // invariant). Without this guard, dynamic mode would double-shift the grid.
      if (cfg.applyBreaks && cfg.hasBreaks && cfg.breakDurationMinutes > 0) {
        if (currentTime + cfg.breakDurationMinutes + duration <= endMinutes) {
          currentTime += cfg.breakDurationMinutes;
        } else {
          break;
        }
      }
    }
  }
  return result;
};

// ─────────────────────────────────────────────────────────────────────────────
// "Disponibilidad sala" preview (SD-6 2026-05-29 — CEO D1=A)
// ─────────────────────────────────────────────────────────────────────────────

/**
 * R-46 (SD-6 CEO 2026-05-29 D1=A): generate ONE slot per active block per day,
 * representing the RAW room availability window — NO subdivision by service.
 *
 * Why this exists: the dynamic-mode preview now offers a "Disponibilidad sala"
 * chip (replaces the prior "Todos (N)" superposition). CEO literal:
 *   - "el preview alterna entre chips de servicio uno por vez"
 *   - "Cada cliente verá esto subdividido según el servicio que elija"
 *
 * The room-window chip is the conceptual roof: it shows the owner the bare
 * shared window that every service will subdivide. NOT "all services
 * overlapped" — that would be the descarted D1=B coexistence semantic.
 *
 * Visually: one neutral-colored block per active day spanning startTime → endTime.
 * NaN-guarded against the same edge cases as buildSlotsForService.
 *
 * @param {Object} cfg same shape as buildSlotsForService (sin `duration` ni `applyBreaks`)
 * @returns {Array} apt-shaped objects ready for AdvancedCalendar
 */
export const buildRoomWindowSlots = (cfg) => {
  const result = [];
  if (!cfg.activeBlocks || cfg.activeBlocks.length === 0) return result;
  if (!cfg.validFromStr || !cfg.validUntilStr) return result;

  const startDate = cfg.createLocalDate(cfg.validFromStr);
  const endDate = cfg.createLocalDate(cfg.validUntilStr);
  // R-46: neutral slate-ish for "ventana sala" — visually distinct from any
  // DYNAMIC_PREVIEW_COLORS service color (green/blue/purple/amber/pink). Token
  // fallback baked because AdvancedCalendar receives a literal color string.
  const ROOM_WINDOW_COLOR = '#6b7280';

  for (let cur = new Date(startDate); cur <= endDate; cur.setDate(cur.getDate() + 1)) {
    const dayOfWeek = cfg.dateToWeekdayEnum(cur);
    const dateStr = cfg.formatLocalDate(cur);
    const block = cfg.activeBlocks.find(b => b.weekday === dayOfWeek);
    if (!block) continue;

    const [startH, startM] = (block.startTime || cfg.globalStartTime || '').split(':').map(Number);
    const [endH, endM] = (block.endTime || cfg.globalEndTime || '').split(':').map(Number);
    // R-46: NaN guard symmetric to buildSlotsForService — empty time strings emit nothing.
    if (!Number.isFinite(startH) || !Number.isFinite(startM)
        || !Number.isFinite(endH) || !Number.isFinite(endM)) continue;

    const startMinutes = startH * 60 + startM;
    const endMinutes = endH * 60 + endM;
    // R-46: invalid range (end <= start) → skip; never emit zero/negative-length blocks.
    if (endMinutes <= startMinutes) continue;

    const slotStart = formatMinutesToTime(startMinutes);
    const slotEnd = formatMinutesToTime(endMinutes);
    const durationLabel = endMinutes - startMinutes;

    result.push({
      id: `preview-room-${dateStr}`,
      date: dateStr,
      start: slotStart,
      end: slotEnd,
      startMinutes,
      endMinutes,
      startAt: `${dateStr}T${slotStart}:00`,
      endAt: `${dateStr}T${slotEnd}:00`,
      title: 'Ventana de sala',
      client: null,
      service: 'Disponibilidad sala',
      serviceId: null, // R-46: null marker distinguishes room-window from service slots
      status: 'AVAILABLE',
      color: ROOM_WINDOW_COLOR,
      customColor: ROOM_WINDOW_COLOR,
      isPreview: true,
      isRoomWindow: true, // R-46: downstream filter / styling hook (MobileDailySlotsList)
      companyName: cfg.room?.name || 'Sala',
      branchName: 'Vista previa — Disponibilidad sala',
      branchAddress: `Ventana de ${durationLabel} min · cada cliente la verá subdividida según el servicio que elija`,
      roomNumber: '',
      professionals: [],
    });
  }
  return result;
};
