/**
 * Calendar View Configuration
 * 
 * Configuración centralizada para vistas de calendario (Día/Semana/Mes/Año)
 * Basado en patrones de Google Calendar y Outlook
 */

export const CALENDAR_VIEWS = {
  DAY: 'day',
  WEEK: 'week',
  MONTH: 'month',
  YEAR: 'year',
  AGENDA: 'agenda',
  RESOURCES: 'resources',
};

export const VIEW_LABELS = {
  [CALENDAR_VIEWS.DAY]: 'Día',
  [CALENDAR_VIEWS.WEEK]: 'Semana',
  [CALENDAR_VIEWS.MONTH]: 'Mes',
  [CALENDAR_VIEWS.YEAR]: 'Año',
  [CALENDAR_VIEWS.AGENDA]: 'Agenda',
  [CALENDAR_VIEWS.RESOURCES]: 'Recursos',
};

export const VIEW_NAVIGATION_CONFIG = {
  [CALENDAR_VIEWS.DAY]: {
    unit: 'day',
    amount: 1,
    prevLabel: 'Día anterior',
    nextLabel: 'Día siguiente',
  },
  [CALENDAR_VIEWS.WEEK]: {
    unit: 'week',
    amount: 1,
    prevLabel: 'Semana anterior',
    nextLabel: 'Semana siguiente',
  },
  [CALENDAR_VIEWS.MONTH]: {
    unit: 'month',
    amount: 1,
    prevLabel: 'Mes anterior',
    nextLabel: 'Mes siguiente',
  },
  [CALENDAR_VIEWS.YEAR]: {
    unit: 'year',
    amount: 1,
    prevLabel: 'Año anterior',
    nextLabel: 'Año siguiente',
  },
};

// Configuración de display por vista
export const VIEW_DISPLAY_CONFIG = {
  [CALENDAR_VIEWS.DAY]: {
    showSlotDuration: false, // Ocultar en todas las vistas
    showTimeLabels: true,
    showWeekNumbers: false,
  },
  [CALENDAR_VIEWS.WEEK]: {
    showSlotDuration: false, // Ocultar en todas las vistas
    showTimeLabels: true,
    showWeekNumbers: false,
  },
  [CALENDAR_VIEWS.MONTH]: {
    showSlotDuration: false,
    showTimeLabels: false,
    showWeekNumbers: true,
  },
  [CALENDAR_VIEWS.YEAR]: {
    showSlotDuration: false,
    showTimeLabels: false,
    showWeekNumbers: false,
  },
  [CALENDAR_VIEWS.AGENDA]: {
    showSlotDuration: false,
    showTimeLabels: false,
    showWeekNumbers: false,
  },
};

// localStorage key para persistencia
export const CALENDAR_VIEW_STORAGE_KEY = 'vinda_calendar_view';

// Vista por defecto
export const DEFAULT_VIEW = CALENDAR_VIEWS.WEEK;

