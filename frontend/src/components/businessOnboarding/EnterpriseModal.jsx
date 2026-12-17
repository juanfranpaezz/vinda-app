import React, { useEffect, useRef } from 'react';
import { PLAN_CAPS } from '../../api/businessOnboardingAPI';

/**
 * EnterpriseModal — modal soft 2 CTAs para negocios que superan threshold Enterprise.
 *
 * Q-D5-4=B: modal SOFT — no bloquear self-service. CEO explícito: "También podés arrancar con Oficina
 *   ahora ($99.900) y ajustamos después". Hard block (Q-D5-4=A, opción rechazada) causaría abandono.
 *
 * Q-D5-5=A: threshold > 30 profes OR > 5 sucursales. Constantes centralizadas en businessOnboardingAPI.js
 *   (ENTERPRISE_THRESHOLD) — NO hardcodear aquí.
 *
 * Props:
 *   isOpen: boolean
 *   onClose: () => void
 *   onChooseOficina: () => void — self-serve OFICINA $99.900
 *   onContactFirst: () => void — "hablar primero" form contacto
 *   businessCapacity: { sucursales, profesionales } — para copy personalizado
 */
const EnterpriseModal = ({ isOpen, onClose, onChooseOficina, onContactFirst, businessCapacity }) => {
  const backdropRef = useRef(null);
  const firstFocusRef = useRef(null);

  // Focus trap + ESC para accesibilidad
  useEffect(() => {
    if (!isOpen) return;

    // Foco al primer CTA al abrir
    firstFocusRef.current?.focus();

    const handleKeyDown = (e) => {
      if (e.key === 'Escape') {
        onClose();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  // No renderizar el DOM cuando está cerrado (accesibilidad: evita elementos hidden en el tab order)
  if (!isOpen) return null;

  const { sucursales, profesionales } = businessCapacity ?? {};
  const oficinaPriceMonthly = PLAN_CAPS.OFICINA.priceMonthly.toLocaleString('es-AR');

  const handleBackdropClick = (e) => {
    if (e.target === backdropRef.current) {
      onClose();
    }
  };

  // ── Styles ──────────────────────────────────────────────────────────────────
  const backdropStyle = {
    position: 'fixed',
    inset: 0,
    backgroundColor: 'rgba(0, 0, 0, 0.55)',
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
    zIndex: 1000,
    padding: '1rem',
  };

  const modalStyle = {
    backgroundColor: 'var(--color-surface)',
    borderRadius: 'var(--radius-md)',
    padding: '2rem',
    maxWidth: '560px',
    width: '100%',
    boxShadow: '0 8px 32px rgba(0,0,0,0.18)',
    position: 'relative',
  };

  const closeBtnStyle = {
    position: 'absolute',
    top: '1rem',
    right: '1rem',
    background: 'none',
    border: 'none',
    fontSize: '1.25rem',
    cursor: 'pointer',
    color: 'var(--color-text-secondary)',
    lineHeight: 1,
    padding: '0.25rem',
  };

  const titleStyle = {
    fontSize: 'var(--text-xl)',
    fontWeight: 'var(--font-semibold)',
    color: 'var(--color-text)',
    marginBottom: '1rem',
    marginTop: 0,
    paddingRight: '2rem',
  };

  const bodyStyle = {
    fontSize: 'var(--text-base)',
    color: 'var(--color-text-secondary)',
    lineHeight: 1.6,
    marginBottom: '1.75rem',
  };

  const ctaRowStyle = {
    display: 'grid',
    gridTemplateColumns: '1fr 1fr',
    gap: '1rem',
    marginBottom: '1.25rem',
  };

  const ctaPrimaryStyle = {
    padding: '1rem 1.25rem',
    backgroundColor: 'var(--color-primary)',
    color: 'var(--color-text-inverse)',
    border: 'none',
    borderRadius: 'var(--radius-sm)',
    cursor: 'pointer',
    fontSize: 'var(--text-sm)',
    fontWeight: 'var(--font-medium)',
    textAlign: 'center',
    lineHeight: 1.4,
    minHeight: '44px',
    transition: 'opacity 150ms ease-out',
  };

  const ctaSecondaryStyle = {
    padding: '1rem 1.25rem',
    backgroundColor: 'transparent',
    color: 'var(--color-text)',
    border: '1px solid var(--color-border-strong)',
    borderRadius: 'var(--radius-sm)',
    cursor: 'pointer',
    fontSize: 'var(--text-sm)',
    fontWeight: 'var(--font-medium)',
    textAlign: 'center',
    lineHeight: 1.4,
    minHeight: '44px',
    transition: 'background-color 150ms ease-out',
  };

  const backLinkStyle = {
    background: 'none',
    border: 'none',
    color: 'var(--color-text-secondary)',
    cursor: 'pointer',
    fontSize: 'var(--text-sm)',
    padding: 0,
    textDecoration: 'underline',
  };

  return (
    <div
      ref={backdropRef}
      style={backdropStyle}
      onClick={handleBackdropClick}
      role="dialog"
      aria-modal="true"
      aria-labelledby="enterprise-modal-title"
    >
      <div style={modalStyle}>
        <button
          type="button"
          style={closeBtnStyle}
          onClick={onClose}
          aria-label="Cerrar"
        >
          ×
        </button>

        <h2 id="enterprise-modal-title" style={titleStyle}>
          Tu negocio es grande — tenés opciones
        </h2>

        <p style={bodyStyle}>
          {sucursales && profesionales ? (
            <>
              Con{' '}
              <strong>
                {sucursales} {sucursales === 1 ? 'sucursal' : 'sucursales'} y{' '}
                {profesionales} {profesionales === 1 ? 'profesional' : 'profesionales'}
              </strong>
              , tu negocio puede necesitar soporte dedicado, integraciones específicas
              y configuraciones a medida. Podés arrancar con el plan Oficina (${oficinaPriceMonthly}/mes)
              ahora y nos adaptamos, o hablamos primero para armar algo personalizado.
            </>
          ) : (
            <>
              Tu negocio puede necesitar soporte dedicado y configuraciones especiales.
              Podés arrancar con el plan Oficina ahora y nos adaptamos, o hablamos
              primero para armar algo personalizado.
            </>
          )}
        </p>

        <div style={ctaRowStyle}>
          {/* [UX-LOCK] CTA izquierdo = self-serve OFICINA. Q-D5-4=B: soft modal, nunca hard-block.
              La posición izquierda = opción inmediata (patrón F-scan reading order).
              INVESTIGATION_WIZARD sec 4.7: "También podés arrancar con Oficina ahora y ajustamos". */}
          <button
            ref={firstFocusRef}
            type="button"
            style={ctaPrimaryStyle}
            onClick={onChooseOficina}
          >
            Arrancar con plan OFICINA ahora →
            <br />
            <span style={{ fontSize: 'var(--text-xs)', fontWeight: 'var(--font-normal)', opacity: 0.85 }}>
              ${oficinaPriceMonthly}/mes
            </span>
          </button>

          {/* [UX-LOCK] CTA derecho = contacto primero. CEO 2026-04-28: "Hablar primero con
              el equipo de VINDA — Te contactamos en 24hs". No sacar este CTA sin CEO approval. */}
          <button
            type="button"
            style={ctaSecondaryStyle}
            onClick={onContactFirst}
          >
            Hablar primero con el equipo de VINDA ↗
            <br />
            <span style={{ fontSize: 'var(--text-xs)', color: 'var(--color-text-secondary)', opacity: 0.85 }}>
              Te contactamos en 24hs
            </span>
          </button>
        </div>

        {/* R-46: renombrado "← Cambiar mis respuestas" → "← Volver" — consistencia con PlanResultStep
            botón 3.4 (CEO 2026-05-08 P11 v2). C-phase Ola 2 item-3. */}
        <button
          type="button"
          style={backLinkStyle}
          onClick={onClose}
        >
          ← Volver
        </button>
      </div>
    </div>
  );
};

export default EnterpriseModal;
