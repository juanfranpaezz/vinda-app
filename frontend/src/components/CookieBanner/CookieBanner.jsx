/**
 * CookieBanner — AAIP OR-06 compliance cookie consent banner
 *
 * Layout: bottom-sheet fixed to viewport, 3-option customization panel.
 * Accessibility: full keyboard nav, ARIA roles, focus management, prefers-reduced-motion.
 * Compliance: Ley 25.326 Art 6 + Art 11 — opt-in by default for analytics/marketing.
 *
 * [UX-LOCK] Default = "Solo necesarias" behavior — analytics default FALSE per AAIP
 *           opt-in requirement (OR-06). Changing default to TRUE requires CEO approval
 *           and legal review. See .planning/W_LEGAL_1_COOKIE_BANNER_2026-04-24.md
 */
import React, { useState, useEffect, useRef, useCallback } from 'react';
import { Link } from 'react-router-dom';
import { setConsent, hasDecided, isStorageAvailable } from '../../utils/cookieConsent';
import { onConsentGranted, onConsentRevoked } from '../../utils/analytics';
import './CookieBanner.css';

/**
 * CookieBanner component.
 *
 * Props:
 *   onDecision (function) — called when user saves any preference.
 *                           Parent (App.jsx) uses this to hide the banner.
 */
export default function CookieBanner({ onDecision }) {
  const [mode, setMode] = useState('summary'); // 'summary' | 'custom'
  const [isClosing, setIsClosing] = useState(false);

  // FIX-F6: detect storage availability once on mount — value is stable for the session
  const storageAvailable = isStorageAvailable();

  // Customize mode state — analytics opt-in, marketing opt-in
  // Default: both FALSE (opt-in model per Ley 25.326 Art 6)
  const [analyticsConsent, setAnalyticsConsent] = useState(false);
  const [marketingConsent, setMarketingConsent] = useState(false);

  // Focus management: trap focus inside banner for keyboard users
  const bannerRef = useRef(null);
  const firstFocusableRef = useRef(null);

  // Focus the banner title on mount for screen readers
  useEffect(() => {
    if (firstFocusableRef.current) {
      firstFocusableRef.current.focus();
    }
  }, []);

  // Keyboard trap: keep focus within banner while it's open
  const handleKeyDown = useCallback((e) => {
    if (e.key !== 'Tab') return;
    if (!bannerRef.current) return;

    const focusable = bannerRef.current.querySelectorAll(
      'button, [href], input, select, textarea, [tabindex]:not([tabindex="-1"])'
    );
    const first = focusable[0];
    const last = focusable[focusable.length - 1];

    if (e.shiftKey) {
      if (document.activeElement === first) {
        e.preventDefault();
        last.focus();
      }
    } else {
      if (document.activeElement === last) {
        e.preventDefault();
        first.focus();
      }
    }
  }, []);

  // Escape key: dismiss as "solo necesarias"
  useEffect(() => {
    const handleEscape = (e) => {
      if (e.key === 'Escape') {
        handleNecessaryOnly();
      }
    };
    document.addEventListener('keydown', handleEscape);
    return () => document.removeEventListener('keydown', handleEscape);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  /**
   * Animate banner out, then call onDecision.
   * Provides smooth exit while still respecting prefers-reduced-motion via CSS.
   */
  const dismiss = useCallback((analytics, marketing) => {
    setConsent({ analytics, marketing });

    // Trigger re-init or opt-out of analytics based on new consent
    if (analytics) {
      onConsentGranted();
    } else {
      onConsentRevoked();
    }

    // Animate out before removing from DOM
    setIsClosing(true);
    // Match CSS animation duration (0.25s closeDown)
    setTimeout(() => {
      onDecision?.();
    }, 260);
  }, [onDecision]);

  /** Accept all cookies (analytics + marketing = true) */
  const handleAcceptAll = useCallback(() => {
    dismiss(true, true);
  }, [dismiss]);

  /** Reject all optional cookies (analytics + marketing = false) */
  const handleNecessaryOnly = useCallback(() => {
    dismiss(false, false);
  }, [dismiss]);

  /** Save customized preferences */
  const handleSaveCustom = useCallback(() => {
    dismiss(analyticsConsent, marketingConsent);
  }, [dismiss, analyticsConsent, marketingConsent]);

  /** Enter customization mode */
  const handleCustomize = useCallback(() => {
    setMode('custom');
  }, []);

  return (
    <div
      className="cookie-banner-overlay"
      role="dialog"
      aria-modal="true"
      aria-labelledby="cookie-banner-title"
      aria-describedby="cookie-banner-desc"
    >
      {/* FIX-F5: aria-labelledby references the actual H2 heading (id="cookie-banner-title").
          Preferred over aria-label: screen readers announce rendered heading text, which stays
          in sync with content changes. ARIA Authoring Practices Guide §3.8 (dialog pattern). */}
      <div
        ref={bannerRef}
        className={`cookie-banner${isClosing ? ' closing' : ''}`}
        onKeyDown={handleKeyDown}
      >
        {/* ── Header ── */}
        <div className="cookie-banner__header">
          <h2
            className="cookie-banner__title"
            tabIndex={-1}
            ref={firstFocusableRef}
            id="cookie-banner-title"
          >
            Tu privacidad en VINDA
          </h2>
          <button
            className="cookie-banner__close"
            aria-label="Cerrar — guardar solo cookies necesarias"
            onClick={handleNecessaryOnly}
          >
            ×
          </button>
        </div>

        {/* ── Description ── */}
        <p
          className="cookie-banner__description"
          id="cookie-banner-desc"
        >
          Usamos cookies <strong>necesarias</strong> para que la plataforma funcione.
          Con tu permiso, también podríamos activar analíticas para mejorar VINDA.{' '}
          <Link to="/privacy" aria-label="Ver política de privacidad completa">
            Ver política completa
          </Link>.
        </p>

        {/* ── Categorías (modo personalizar) ── */}
        {mode === 'custom' && (
          <div
            className="cookie-banner__categories"
            role="group"
            aria-label="Categorías de cookies"
          >
            {/* C03-09: three INDEPENDENT toggles — Functional (always on), Analytics (opt-in), Marketing (opt-in).
                Each persists as a separate boolean in cookieConsent.js — toggling one does NOT affect the others. */}
            {/* Functional / Necesarias — siempre activas (Art 6 ejecución contrato) */}
            <div className="cookie-category">
              <div className="cookie-category__info">
                <div className="cookie-category__name">Funcionales (necesarias)</div>
                <div className="cookie-category__desc">
                  Sesión, autenticación, preferencia de tema y almacenamiento del propio consentimiento.
                  Imprescindibles para el funcionamiento. Base legal: ejecución contrato (Art. 6 Ley 25.326).
                  No se pueden desactivar.
                </div>
              </div>
              {/* Disabled toggle — always on */}
              <label className="cookie-toggle" aria-label="Cookies funcionales (siempre activas)">
                <input
                  type="checkbox"
                  checked
                  disabled
                  aria-checked="true"
                  aria-disabled="true"
                />
                <span className="cookie-toggle__track" aria-hidden="true" />
              </label>
            </div>

            {/* Analytics — opt-in */}
            <div className="cookie-category">
              <div className="cookie-category__info">
                <div className="cookie-category__name">Analíticas</div>
                <div className="cookie-category__desc">
                  PostHog y Microsoft Clarity nos ayudan a entender cómo se usa VINDA para mejorar la experiencia. Ningún dato se vende.
                </div>
              </div>
              <label
                className="cookie-toggle"
                aria-label={`Cookies de analíticas: ${analyticsConsent ? 'activadas' : 'desactivadas'}`}
              >
                <input
                  type="checkbox"
                  checked={analyticsConsent}
                  onChange={(e) => setAnalyticsConsent(e.target.checked)}
                  aria-checked={analyticsConsent}
                />
                <span className="cookie-toggle__track" aria-hidden="true" />
              </label>
            </div>

            {/* Marketing — opt-in */}
            <div className="cookie-category">
              <div className="cookie-category__info">
                <div className="cookie-category__name">Marketing</div>
                <div className="cookie-category__desc">
                  Nos permite medir campañas propias (emails, notificaciones). No compartimos datos con redes de publicidad de terceros.
                </div>
                <span className="cookie-category__badge">Próximamente</span>
              </div>
              <label
                className="cookie-toggle"
                aria-label={`Cookies de marketing: ${marketingConsent ? 'activadas' : 'desactivadas'}`}
              >
                <input
                  type="checkbox"
                  checked={marketingConsent}
                  onChange={(e) => setMarketingConsent(e.target.checked)}
                  aria-checked={marketingConsent}
                />
                <span className="cookie-toggle__track" aria-hidden="true" />
              </label>
            </div>
          </div>
        )}

        {/* FIX-F6: inform user when localStorage is blocked — choice won't persist across sessions.
            Not shown in normal browsers. Appears in strict incognito or content-blocked contexts. */}
        {!storageAvailable && (
          <p className="cookie-banner__storage-warning" role="status" aria-live="polite">
            Tu navegador bloquea el almacenamiento local. Tu elección de cookies se guardará solo para esta sesión.
          </p>
        )}

        {/* ── Botones de acción ── */}
        <div className="cookie-banner__actions" role="group" aria-label="Opciones de consentimiento">
          {mode === 'summary' ? (
            <>
              {/* [UX-LOCK] Button order: Accept first (positive action), then optional actions.
                  Psychology: primary CTA position drives higher opt-in but must be non-deceptive
                  per AAIP — both options clearly visible and equal-sized. */}
              <button
                className="cookie-btn cookie-btn--primary"
                onClick={handleAcceptAll}
                aria-label="Aceptar todas las cookies, incluidas analíticas"
              >
                Aceptar todas
              </button>
              <button
                className="cookie-btn cookie-btn--secondary"
                onClick={handleNecessaryOnly}
                aria-label="Usar solo cookies necesarias, sin analíticas"
              >
                Solo necesarias
              </button>
              <button
                className="cookie-btn cookie-btn--ghost"
                onClick={handleCustomize}
                aria-expanded={false}
                aria-controls="cookie-categories-panel"
              >
                Personalizar
              </button>
            </>
          ) : (
            <>
              <button
                className="cookie-btn cookie-btn--secondary"
                onClick={handleNecessaryOnly}
                aria-label="Cancelar y usar solo cookies necesarias"
              >
                Cancelar
              </button>
              <button
                className="cookie-btn cookie-btn--save"
                onClick={handleSaveCustom}
                aria-label="Guardar preferencias personalizadas"
              >
                Guardar preferencias
              </button>
            </>
          )}
        </div>
      </div>
    </div>
  );
}
