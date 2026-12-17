/**
 * Utility functions for WhatsApp sharing and clipboard operations.
 * Used across booking confirmation and business public profile pages.
 */

/**
 * Appends UTM parameters to a URL string for WhatsApp owner invite sharing.
 * @param {string} url - Base URL (may already have query params)
 * @param {string} campaign - UTM campaign name (default: 'owner_invite')
 * @returns {string} URL with UTM params appended
 */
export const appendUtmParams = (url, campaign = 'owner_invite') => {
  if (!url) return url;
  const separator = url.includes('?') ? '&' : '?';
  return `${url}${separator}utm_source=whatsapp&utm_medium=share&utm_campaign=${encodeURIComponent(campaign)}`;
};

/**
 * Encodes a message and returns a wa.me share URL (no specific recipient).
 * @param {string} message - Plain text message to share
 * @param {object} [options] - Optional settings
 * @param {boolean} [options.addUtm=false] - Whether to inject UTM params into URLs found in message
 * @returns {string} Full WhatsApp share URL
 */
export const generateWhatsAppUrl = (message, { addUtm = false } = {}) => {
  let text = message;
  if (addUtm) {
    // Inject UTM params into any https?:// URL found in the message
    text = text.replace(/(https?:\/\/[^\s]+)/g, (url) => appendUtmParams(url, 'owner_invite'));
  }
  const encoded = encodeURIComponent(text);
  return `https://wa.me/?text=${encoded}`;
};

/**
 * Generates a wa.me direct link to a specific WhatsApp number with a pre-filled message.
 *
 * Phone normalization handles common Argentine formats:
 *   - 011-XXXX-XXXX, 1112345678, +54 9 11 XXXX-XXXX → 5491112345678
 *   - If phone is null/empty, returns null silently.
 *
 * @param {string|null} phone   - Raw Argentine phone number
 * @param {string}      message - Pre-filled message (will be URL-encoded)
 * @returns {string|null} wa.me URL or null if phone is invalid
 */
export const generateWhatsAppDirectUrl = (phone, message) => {
  if (!phone || !phone.trim()) return null;

  // Strip non-digits
  const digits = phone.replace(/\D/g, '');
  if (!digits) return null;

  // Normalize to WhatsApp E.164 (digits only, no +)
  let normalized;
  if (digits.startsWith('54')) {
    normalized = digits;
  } else if (digits.startsWith('011') && digits.length === 11) {
    normalized = '54911' + digits.slice(3);
  } else if (digits.startsWith('0')) {
    normalized = '549' + digits.slice(1);
  } else if (digits.startsWith('15') && digits.length === 10) {
    normalized = '54911' + digits.slice(2);
  } else if (digits.startsWith('11') && digits.length === 10) {
    normalized = '549' + digits;
  } else if (digits.length === 8) {
    normalized = '54911' + digits;
  } else if (digits.length === 10) {
    normalized = '549' + digits;
  } else {
    return null;
  }

  const encoded = message ? encodeURIComponent(message) : '';
  return encoded
    ? `https://wa.me/${normalized}?text=${encoded}`
    : `https://wa.me/${normalized}`;
};

/**
 * Generates a Spanish reminder message for professional → client WhatsApp.
 *
 * @param {object} appointment - Appointment object with clientName, businessName, date, time, serviceName, professionalName
 * @returns {string} Formatted reminder message
 */
export const generateAppointmentReminderMessage = (appointment) => {
  const {
    clientName = 'cliente',
    businessName = 'el negocio',
    appointmentDate,
    startTime,
    serviceName,
    professionalName,
  } = appointment || {};

  let msg = `Hola ${clientName}! Te recordamos tu turno en ${businessName}:\n`;
  if (appointmentDate && startTime) {
    msg += ` ${appointmentDate} a las ${startTime}\n`;
  }
  if (serviceName) {
    msg += ` ${serviceName}\n`;
  }
  if (professionalName) {
    msg += ` ${professionalName}\n`;
  }
  msg += 'Si necesitas cancelar o reprogramar, contactanos por acá.';
  return msg;
};

/**
 * Generates a share message for a booking confirmation context.
 * Appends UTM params to the URL for acquisition tracking.
 * @param {string} businessName - Display name of the business
 * @param {string} url - URL to the business or booking page
 * @returns {string} Formatted share text in Spanish
 */
export const generateBookingShareMessage = (businessName, url) => {
  const trackedUrl = appendUtmParams(url, 'owner_invite');
  return `Mirá este lugar que encontré en VINDA: ${businessName} — ${trackedUrl}`;
};

/**
 * Generates a share message for a business public profile context.
 * Appends UTM params to the URL for acquisition tracking.
 * @param {string} businessName - Display name of the business
 * @param {string} category - Primary service category (e.g. "peluquería", "gym")
 * @param {string} url - URL to the business public profile
 * @returns {string} Formatted share text in Spanish
 */
export const generateBusinessShareMessage = (businessName, category, url) => {
  const trackedUrl = appendUtmParams(url, 'owner_invite');
  if (category) {
    return `Te recomiendo ${businessName} para ${category}. Reservá acá: ${trackedUrl}`;
  }
  return `Te recomiendo ${businessName}. Reservá acá: ${trackedUrl}`;
};

/**
 * Copies text to clipboard with graceful fallback for older browsers.
 * Returns a Promise<boolean> — true on success, false on failure.
 * @param {string} text - Text to copy
 * @returns {Promise<boolean>}
 */
export const copyToClipboard = async (text) => {
  // Modern Clipboard API
  if (navigator.clipboard && window.isSecureContext) {
    try {
      await navigator.clipboard.writeText(text);
      return true;
    } catch {
      // Fall through to legacy method
    }
  }

  // Legacy fallback (document.execCommand)
  try {
    const textarea = document.createElement('textarea');
    textarea.value = text;
    textarea.style.position = 'fixed';
    textarea.style.top = '-9999px';
    textarea.style.left = '-9999px';
    document.body.appendChild(textarea);
    textarea.focus();
    textarea.select();
    const success = document.execCommand('copy');
    document.body.removeChild(textarea);
    return success;
  } catch {
    return false;
  }
};
