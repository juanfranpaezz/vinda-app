/**
 * Timezone Utils
 * Funciones para manejar conversión de zonas horarias
 */

import { toZonedTime, fromZonedTime, format as formatTz } from 'date-fns-tz';
import { parse } from 'date-fns';
import logger from './logger';

/**
 * Convierte una fecha/hora de una timezone a otra
 */
export const convertTimezone = (dateStr, timeStr, fromTz, toTz) => {
  try {
    // Combinar fecha + hora
    const dateTimeStr = `${dateStr} ${timeStr}`;
    const date = parse(dateTimeStr, 'yyyy-MM-dd HH:mm', new Date());

    // Convertir de timezone origen a UTC
    const utcDate = fromZonedTime(date, fromTz);

    // Convertir de UTC a timezone destino
    const zonedDate = toZonedTime(utcDate, toTz);

    return {
      date: formatTz(zonedDate, 'yyyy-MM-dd', { timeZone: toTz }),
      time: formatTz(zonedDate, 'HH:mm', { timeZone: toTz }),
    };
  } catch (error) {
    logger.error('Error converting timezone:', error);
    return { date: dateStr, time: timeStr };
  }
};

/**
 * Lista de timezones comunes
 */
export const COMMON_TIMEZONES = [
  { value: 'America/Argentina/Buenos_Aires', label: 'Buenos Aires (ART)' },
  { value: 'America/New_York', label: 'Nueva York (EST)' },
  { value: 'America/Los_Angeles', label: 'Los Ángeles (PST)' },
  { value: 'America/Mexico_City', label: 'Ciudad de México (CST)' },
  { value: 'America/Sao_Paulo', label: 'São Paulo (BRT)' },
  { value: 'Europe/Madrid', label: 'Madrid (CET)' },
  { value: 'Europe/London', label: 'Londres (GMT)' },
  { value: 'Asia/Tokyo', label: 'Tokio (JST)' },
  { value: 'UTC', label: 'UTC' },
];

/**
 * Obtiene la timezone del navegador
 */
export const getBrowserTimezone = () => {
  return Intl.DateTimeFormat().resolvedOptions().timeZone;
};

/**
 * Formatea una hora con indicador de timezone
 */
export const formatTimeWithTz = (time, timezone) => {
  const tzAbbr = timezone.split('/').pop().substring(0, 3).toUpperCase();
  return `${time} (${tzAbbr})`;
};

// ==================== V1.0 DUAL-DISPLAY (Laura international clients) ====================
// Backend emite wall-clock del negocio + branchTimezone IANA. El frontend convierte a la
// TZ del browser y muestra dual cuando difieren. Backend NUNCA convierte (audit trail).

/**
 * Default cuando el backend NO envía branchTimezone (legacy data).
 * V1.0 alpha-Laura: el 100% de los negocios actuales son AR.
 */
export const FALLBACK_BUSINESS_TZ = 'America/Argentina/Buenos_Aires';

/**
 * Auto-detecta la TZ IANA del browser del cliente.
 * Fallback a UTC en el caso extremo de no soporte Intl (todos los browsers desde 2018 lo soportan).
 *
 * @returns {string} IANA timezone id (ej. "America/New_York")
 */
export const detectClientTimezone = () => {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';
  } catch {
    return 'UTC';
  }
};

/**
 * Calcula la offset en minutos vs UTC de una TZ en un instante dado.
 * Helper interno usado por isSameTimezone. No exportable porque no es API estable.
 */
const _getOffsetMinutes = (date, timezone) => {
  const fmt = new Intl.DateTimeFormat('en-US', {
    timeZone: timezone,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: false,
  });
  const parts = fmt.formatToParts(date).reduce((acc, p) => {
    acc[p.type] = p.value;
    return acc;
  }, {});
  const wallClockUtc = Date.UTC(
    parseInt(parts.year, 10),
    parseInt(parts.month, 10) - 1,
    parseInt(parts.day, 10),
    // Intl con hour12:false a veces devuelve "24" en medianoche; normalizar a 0
    parseInt(parts.hour, 10) === 24 ? 0 : parseInt(parts.hour, 10),
    parseInt(parts.minute, 10),
    parseInt(parts.second, 10)
  );
  return Math.round((wallClockUtc - date.getTime()) / 60000);
};

/**
 * Compara dos TZ y dice si son funcionalmente iguales (misma offset HOY).
 * No es 100% correcto a futuro lejano (DST cambia), pero suficiente V1.0 alpha.
 * Datos null/empty → asumir mismo (evitar inducir confusión visual de dual cuando no aplica).
 *
 * @param {string} tzA - IANA tz
 * @param {string} tzB - IANA tz
 * @returns {boolean}
 */
export const isSameTimezone = (tzA, tzB) => {
  if (!tzA || !tzB) return true;
  if (tzA === tzB) return true;
  try {
    const now = new Date();
    return _getOffsetMinutes(now, tzA) === _getOffsetMinutes(now, tzB);
  } catch {
    return false;
  }
};

/**
 * Convierte un wall-clock (YYYY-MM-DD + HH:mm en la TZ del negocio) al wall-clock
 * equivalente en la TZ del cliente. Devuelve null en input inválido.
 *
 * @param {string} dateStr - 'YYYY-MM-DD'
 * @param {string} timeStr - 'HH:mm'
 * @param {string} businessTz - IANA TZ del negocio
 * @param {string} [clientTz] - IANA TZ cliente (default: auto-detect)
 * @returns {{dateLocal:string, timeLocal:string, dayDiff:number} | null}
 */
export const businessSlotToClientLocal = (
  dateStr,
  timeStr,
  businessTz,
  clientTz = detectClientTimezone()
) => {
  if (!dateStr || !timeStr) return null;
  const effectiveBusinessTz = businessTz || FALLBACK_BUSINESS_TZ;

  try {
    // Truco: usamos fromZonedTime/toZonedTime de date-fns-tz que ya está instalado.
    const date = parse(`${dateStr} ${timeStr}`, 'yyyy-MM-dd HH:mm', new Date());
    if (isNaN(date.getTime())) return null;

    // wall-clock del negocio → instante UTC real
    const realInstant = fromZonedTime(date, effectiveBusinessTz);

    // Formatear ese instante en la TZ del cliente (en-CA da formato YYYY-MM-DD)
    const fmt = new Intl.DateTimeFormat('en-CA', {
      timeZone: clientTz,
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      hour12: false,
    });
    const parts = fmt.formatToParts(realInstant).reduce((acc, p) => {
      acc[p.type] = p.value;
      return acc;
    }, {});
    const dateLocal = `${parts.year}-${parts.month}-${parts.day}`;
    const hour = parts.hour === '24' ? '00' : parts.hour;
    const timeLocal = `${hour}:${parts.minute}`;

    // dayDiff: comparación de strings YYYYMMDD (ordena cronológicamente)
    const bN = parseInt(dateStr.replaceAll('-', ''), 10);
    const cN = parseInt(dateLocal.replaceAll('-', ''), 10);
    const dayDiff = cN > bN ? 1 : cN < bN ? -1 : 0;

    return { dateLocal, timeLocal, dayDiff };
  } catch (error) {
    logger.error('Error converting business slot to client local:', error);
    return null;
  }
};

/**
 * Devuelve un label corto/criollo de la TZ.
 * Para AR (todas las variantes) devolvemos "Argentina" — más legible que "ART".
 *
 * @param {string} timezone - IANA tz
 * @returns {string}
 */
export const getShortTimezoneLabel = (timezone) => {
  if (!timezone) return '';

  // Override criollo: AR es el caso típico, "ART" se entiende menos que "Argentina"
  if (timezone === 'America/Argentina/Buenos_Aires') return 'Argentina';
  if (timezone.startsWith('America/Argentina/')) return 'Argentina';

  try {
    const fmt = new Intl.DateTimeFormat('en-US', {
      timeZone: timezone,
      timeZoneName: 'short',
    });
    const parts = fmt.formatToParts(new Date());
    const tzName = parts.find((p) => p.type === 'timeZoneName');
    if (tzName?.value) return tzName.value;
  } catch {
    /* fallback abajo */
  }

  const segments = timezone.split('/');
  const last = segments[segments.length - 1] || timezone;
  return last.replace(/_/g, ' ');
};

/**
 * Construye el string dual listo para mostrar al cliente.
 * Cuando TZs coinciden → solo la hora del negocio (sin redundancia).
 * Cuando difieren → "15:00 hora Argentina · 13:00 tu hora".
 *
 * Si el día calendario cambia entre TZ (ej: 23:00 BA → 22:00 NY puede caer otro día),
 * agrega sufijo " (día siguiente)" o " (día anterior)" para evitar confusión.
 *
 * @param {string} dateStr - 'YYYY-MM-DD' wall-clock del negocio
 * @param {string} timeStr - 'HH:mm' wall-clock del negocio
 * @param {string} businessTz - IANA TZ del negocio
 * @param {string} [clientTz] - IANA TZ cliente (default: auto-detect)
 * @returns {{display:string, isDual:boolean, businessTime:string, clientTime:string|null, dayDiff:number, businessLabel?:string, clientLabel?:string}}
 */
export const formatSlotDual = (
  dateStr,
  timeStr,
  businessTz,
  clientTz = detectClientTimezone()
) => {
  const effectiveBusinessTz = businessTz || FALLBACK_BUSINESS_TZ;
  if (!timeStr) {
    return { display: '—', isDual: false, businessTime: '', clientTime: null, dayDiff: 0 };
  }

  // Caso simple: misma TZ → no enredamos al usuario con dual
  if (isSameTimezone(effectiveBusinessTz, clientTz)) {
    return {
      display: timeStr,
      isDual: false,
      businessTime: timeStr,
      clientTime: null,
      dayDiff: 0,
    };
  }

  const conv = businessSlotToClientLocal(dateStr, timeStr, effectiveBusinessTz, clientTz);
  if (!conv) {
    return { display: timeStr, isDual: false, businessTime: timeStr, clientTime: null, dayDiff: 0 };
  }

  const businessLabel = getShortTimezoneLabel(effectiveBusinessTz);
  const clientLabel = getShortTimezoneLabel(clientTz);

  // Sufijo cuando el día calendario cambia — clave para no-shows
  const daySuffix =
    conv.dayDiff === 0 ? '' : conv.dayDiff > 0 ? ' (día siguiente)' : ' (día anterior)';

  return {
    display: `${timeStr} hora ${businessLabel} · ${conv.timeLocal} tu hora${daySuffix}`,
    isDual: true,
    businessTime: timeStr,
    clientTime: conv.timeLocal,
    dayDiff: conv.dayDiff,
    businessLabel,
    clientLabel,
  };
};

