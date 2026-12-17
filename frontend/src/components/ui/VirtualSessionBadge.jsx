import React, { useState } from 'react';
import { showToast } from '../../utils/showToast';
import './VirtualSessionBadge.css';

/**
 * Tarjeta reutilizable que muestra el link de una sesión virtual.
 *
 * Casos de uso:
 *   - AppointmentDetailModal: cliente ve el link de su turno virtual al abrir detalles.
 *   - AppointmentCard (chat IA): tarjeta de turno a confirmar en el chat de VINDA AI.
 *   - BookingConfirmation: post-reserva (actualmente usa su propio componente local
 *     VirtualSessionCard — candidato a migrar acá en el futuro).
 *
 * Props:
 *   url {string|null} — URL de la sesión. null = owner aún no configuró el link.
 *
 * Estado interno: linkCopiado (feedback visual "¡Copiado!" durante 2.5s).
 * El estado es self-contained; el caller no necesita manejarlo.
 */
const VirtualSessionBadge = ({ url }) => {
  const [linkCopiado, setLinkCopiado] = useState(false);

  // URL acortada para pantalla: solo host + primeros 30 chars del path.
  // Si la URL es malformada se muestran los primeros 50 caracteres.
  const urlMostrada = (() => {
    if (!url) return null;
    try {
      const parsed = new URL(url);
      const path = parsed.pathname + parsed.search;
      const pathCorto = path.length > 30 ? path.slice(0, 30) + '…' : path;
      return parsed.host + pathCorto;
    } catch {
      return url.length > 50 ? url.slice(0, 50) + '…' : url;
    }
  })();

  /**
   * Copia la URL al portapapeles y da feedback visual temporario (2.5s).
   * navigator.clipboard requiere HTTPS o localhost — ambos entornos soportados en VINDA.
   * Fallback: muestra toast con instrucción manual si falla.
   */
  const copiarLink = async () => {
    try {
      await navigator.clipboard.writeText(url);
      setLinkCopiado(true);
      setTimeout(() => setLinkCopiado(false), 2500);
    } catch {
      showToast('No se pudo copiar automáticamente. Copiá el link manualmente.', 'error');
    }
  };

  return (
    <div className="vsb-card" role="region" aria-label="Link de sesión virtual">
      <div className="vsb-card__header">
        {/* SVG cámara de video — sin emoji literal para evitar diferencias entre SO */}
        <svg
          className="vsb-card__icon"
          xmlns="http://www.w3.org/2000/svg"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth="2"
          strokeLinecap="round"
          strokeLinejoin="round"
          aria-hidden="true"
          width="20"
          height="20"
        >
          <polygon points="23 7 16 12 23 17 23 7" />
          <rect x="1" y="5" width="15" height="14" rx="2" ry="2" />
        </svg>
        <span className="vsb-card__title">Sesión virtual</span>
      </div>

      {url ? (
        <>
          <p className="vsb-card__description">
            El día de tu turno, hacé clic acá para conectarte:
          </p>
          <div className="vsb-card__link-row">
            <a
              href={url}
              target="_blank"
              rel="noopener noreferrer"
              className="vsb-card__link"
              aria-label={`Abrir sesión virtual en ${urlMostrada} (se abre en nueva pestaña)`}
            >
              {urlMostrada}
            </a>
            <button
              type="button"
              className="vsb-card__copy-btn"
              onClick={copiarLink}
              aria-label="Copiar link de la sesión al portapapeles"
            >
              {linkCopiado ? '¡Copiado!' : 'Copiar link'}
            </button>
          </div>
        </>
      ) : (
        /* Estado vacío: turno virtual pero owner aún no cargó el link */
        <p className="vsb-card__pending">
          Tu profesional todavía no cargó el link de la sesión. Te lo enviaremos por mail cuando esté listo.
        </p>
      )}
    </div>
  );
};

export default VirtualSessionBadge;
