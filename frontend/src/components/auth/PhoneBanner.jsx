import React, { useState, useCallback } from 'react';
import { X, Phone } from 'lucide-react';
import { showToast } from '../../utils/showToast';
// NEW-03 W-B10b: privacy-mode crash protection
import { safeGetItem, safeSetItem } from '../../utils/safeLocalStorage';
import './PhoneBanner.css';

const BANNER_DISMISSED_KEY = 'vinda_phone_banner_dismissed_until';
const DISMISS_DURATION_MS = 7 * 24 * 60 * 60 * 1000; // 7 días

/**
 * Banner dismissible para solicitar número de teléfono/WhatsApp post-login OAuth.
 * Muestra solo si el usuario logueó con Google y no tiene teléfono registrado.
 *
 * Props:
 *   onSave(phone: string) => Promise<void>  — callback para guardar el teléfono
 *   onDismiss() => void                      — callback opcional al cerrar
 */
const PhoneBanner = ({ onSave, onDismiss }) => {
  const [phone, setPhone] = useState('');
  const [saving, setSaving] = useState(false);
  const [visible, setVisible] = useState(true);

  const handleDismiss = useCallback(() => {
    const dismissUntil = Date.now() + DISMISS_DURATION_MS;
    safeSetItem(BANNER_DISMISSED_KEY, dismissUntil.toString());
    setVisible(false);
    onDismiss?.();
  }, [onDismiss]);

  const handleSave = useCallback(async () => {
    const trimmed = phone.trim();
    if (!trimmed) {
      showToast('Ingresá un número de teléfono válido.', 'error');
      return;
    }
    setSaving(true);
    try {
      await onSave(trimmed);
      showToast('Teléfono guardado. ¡Ahora recibirás recordatorios por WhatsApp!', 'success');
      setVisible(false);
    } catch {
      showToast('No se pudo guardar el teléfono. Podés actualizarlo desde tu perfil.', 'error');
    } finally {
      setSaving(false);
    }
  }, [phone, onSave]);

  if (!visible) return null;

  return (
    <div role="banner" className="pb-banner">
      <Phone size={18} aria-hidden className="pb-icon" />
      <span className="pb-label">
        Agregá tu WhatsApp para recibir recordatorios de tus turnos
      </span>
      <div className="pb-controls">
        <input
          type="tel"
          value={phone}
          onChange={(e) => setPhone(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && handleSave()}
          placeholder="+54 11 1234-5678"
          disabled={saving}
          aria-label="Número de teléfono WhatsApp"
          className="pb-input"
        />
        <button
          onClick={handleSave}
          disabled={saving}
          className="pb-save-btn"
        >
          {saving ? 'Guardando...' : 'Guardar'}
        </button>
      </div>
      <button
        onClick={handleDismiss}
        aria-label="Cerrar banner"
        className="pb-close-btn"
      >
        <X size={18} />
      </button>
    </div>
  );
};

/**
 * Verifica si el banner fue descartado recientemente (dentro de los 7 días).
 */
export const isPhoneBannerDismissed = () => {
  const dismissedUntil = safeGetItem(BANNER_DISMISSED_KEY);
  if (!dismissedUntil) return false;
  return Date.now() < parseInt(dismissedUntil, 10);
};

export default PhoneBanner;
