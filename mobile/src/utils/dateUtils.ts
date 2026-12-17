import { format, parseISO, isAfter, isBefore } from 'date-fns';
import { es } from 'date-fns/locale/es';

const ISO_FORMAT = "yyyy-MM-dd'T'HH:mm:ss";

export function toISO(date: Date): string {
  return format(date, ISO_FORMAT);
}

export function formatAppointmentDate(dateStr: string | undefined, timeStr?: string): string {
  if (!dateStr) return '—';
  try {
    const d = typeof dateStr === 'string' && dateStr.includes('T') ? parseISO(dateStr) : parseISO(dateStr + (timeStr ? `T${timeStr}` : 'T00:00:00'));
    return format(d, "EEEE d 'de' MMMM", { locale: es });
  } catch {
    return dateStr;
  }
}

export function formatAppointmentTime(timeStr: string | undefined, endTime?: string): string {
  if (!timeStr) return '—';
  if (endTime) return `${timeStr.slice(0, 5)} - ${endTime.slice(0, 5)}`;
  return timeStr.slice(0, 5);
}

export function formatShortDate(dateStr: string | undefined): string {
  if (!dateStr) return '—';
  try {
    const d = dateStr.includes('T') ? parseISO(dateStr) : parseISO(dateStr + 'T00:00:00');
    return format(d, 'd MMM', { locale: es });
  } catch {
    return dateStr;
  }
}

export function isUpcoming(appointment: { date?: string; startTime?: string; startAt?: string; status: string }): boolean {
  if (appointment.status === 'CANCELLED' || appointment.status === 'COMPLETED' || appointment.status === 'NO_SHOW') return false;
  try {
    const at = appointment.startAt
      ? parseISO(appointment.startAt)
      : parseISO((appointment.date ?? '') + 'T' + (appointment.startTime ?? '00:00'));
    return isAfter(at, new Date());
  } catch {
    return true;
  }
}

export function isPast(appointment: { date?: string; startTime?: string; startAt?: string }): boolean {
  try {
    const at = appointment.startAt
      ? parseISO(appointment.startAt)
      : parseISO((appointment.date ?? '') + 'T' + (appointment.startTime ?? '00:00'));
    return isBefore(at, new Date());
  } catch {
    return false;
  }
}

/** Ítem de GET /client/agenda (turno o evento personal). */
export function isAgendaItemUpcoming(e: { date: string; startTime: string }): boolean {
  try {
    const st = e.startTime?.length >= 5 ? e.startTime.slice(0, 5) : e.startTime || '00:00';
    const at = parseISO(`${e.date}T${st}:00`);
    return isAfter(at, new Date());
  } catch {
    return true;
  }
}
