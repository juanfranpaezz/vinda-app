/**
 * Export Utils
 * Funciones para exportar eventos a diferentes formatos
 */

import { format } from 'date-fns';

/**
 * Genera un archivo iCalendar (.ics) desde eventos
 * Compatible con Google Calendar, Outlook, Apple Calendar
 */
export const generateICS = (appointments) => {
  const now = new Date();
  const timestamp = format(now, "yyyyMMdd'T'HHmmss");

  // Header del archivo ICS
  let icsContent = [
    'BEGIN:VCALENDAR',
    'VERSION:2.0',
    'PRODID:-//Vinda//Calendar//ES',
    'CALSCALE:GREGORIAN',
    'METHOD:PUBLISH',
    'X-WR-CALNAME:Calendario Vinda',
    'X-WR-TIMEZONE:America/Argentina/Buenos_Aires',
  ].join('\r\n');

  // Agregar cada evento
  appointments.forEach(apt => {
    const eventDate = apt.date.replace(/-/g, ''); // YYYYMMDD
    const startTime = apt.start.replace(':', ''); // HHMM
    const endTime = apt.end.replace(':', ''); // HHMM

    const eventStart = `${eventDate}T${startTime}00`;
    const eventEnd = `${eventDate}T${endTime}00`;

    // UID único
    const uid = `${apt.id || apt.client.replace(/\s/g, '-')}-${eventDate}-${startTime}@vinda.com`;

    icsContent += '\r\n' + [
      'BEGIN:VEVENT',
      `UID:${uid}`,
      `DTSTAMP:${timestamp}`,
      `DTSTART:${eventStart}`,
      `DTEND:${eventEnd}`,
      `SUMMARY:${escapeICS(apt.service || 'Evento')} - ${escapeICS(apt.client)}`,
      apt.email ? `ATTENDEE:mailto:${apt.email}` : '',
      `DESCRIPTION:${escapeICS(`Cliente: ${apt.client}\\nServicio: ${apt.service}\\nEstado: ${apt.status}`)}`,
      `STATUS:${apt.status === 'Confirmado' ? 'CONFIRMED' : apt.status === 'Cancelado' ? 'CANCELLED' : 'TENTATIVE'}`,
      'END:VEVENT',
    ].filter(Boolean).join('\r\n');
  });

  icsContent += '\r\nEND:VCALENDAR';

  return icsContent;
};

/**
 * Escapa caracteres especiales para formato ICS
 */
const escapeICS = (str) => {
  if (!str) return '';
  return str
    .replace(/\\/g, '\\\\')
    .replace(/;/g, '\\;')
    .replace(/,/g, '\\,')
    .replace(/\n/g, '\\n');
};

/**
 * Descarga un string como archivo
 */
export const downloadFile = (content, filename, mimeType = 'text/calendar') => {
  const blob = new Blob([content], { type: mimeType });
  const url = URL.createObjectURL(blob);
  
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  link.click();
  
  // Cleanup
  setTimeout(() => URL.revokeObjectURL(url), 100);
};

/**
 * Exporta eventos a iCalendar y descarga
 */
export const exportToICS = (appointments, filename = 'calendario-vinda.ics') => {
  const icsContent = generateICS(appointments);
  downloadFile(icsContent, filename, 'text/calendar');
};

