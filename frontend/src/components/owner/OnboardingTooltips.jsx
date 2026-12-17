import React, { useState, useEffect, useCallback } from 'react';
// NEW-03 W-B10b: privacy-mode crash protection
import { safeGetItem, safeSetItem } from '../../utils/safeLocalStorage';

const STORAGE_KEY = 'vinda_tooltips_shown';

const TOOLTIPS = [
  {
    id: 'schedule',
    title: 'Configurá tus horarios',
    body: 'Ingresá a Sucursales y definí los días y horarios de atención de tu equipo.',
    position: 'top',
  },
  {
    id: 'share',
    title: 'Compartí tu link de reservas',
    body: 'Copiá el link de tu negocio y compartilo por WhatsApp o redes para que tus clientes reserven.',
    position: 'top',
  },
  {
    id: 'agenda',
    title: 'Mirá tus turnos del día',
    body: 'En "Agenda del día" vas a ver todos los turnos organizados por profesional.',
    position: 'top',
  },
  {
    id: 'clients',
    title: 'Gestioná tus clientes',
    body: 'Desde "Clientes" podés ver el historial de cada uno, sus turnos y datos de contacto.',
    position: 'top',
  },
];

/**
 * PV-11: Sequential onboarding tooltips for OwnerSummaryPage.
 * Shows once per company (stored in localStorage).
 * After dismissal, never shows again.
 */
const OnboardingTooltips = ({ companyId }) => {
  const [currentIdx, setCurrentIdx] = useState(0);
  const [visible, setVisible] = useState(false);

  useEffect(() => {
    if (!companyId) return;
    const key = `${STORAGE_KEY}_${companyId}`;
    const alreadyShown = safeGetItem(key);
    if (!alreadyShown) {
      // Small delay so user sees the page first
      const timer = setTimeout(() => setVisible(true), 800);
      return () => clearTimeout(timer);
    }
  }, [companyId]);

  const handleNext = useCallback(() => {
    if (currentIdx < TOOLTIPS.length - 1) {
      setCurrentIdx((i) => i + 1);
    } else {
      // Last tooltip — mark as done
      const key = `${STORAGE_KEY}_${companyId}`;
      safeSetItem(key, 'true');
      setVisible(false);
    }
  }, [currentIdx, companyId]);

  const handleSkip = useCallback(() => {
    const key = `${STORAGE_KEY}_${companyId}`;
    safeSetItem(key, 'true');
    setVisible(false);
  }, [companyId]);

  if (!visible) return null;

  const tip = TOOLTIPS[currentIdx];
  const isLast = currentIdx === TOOLTIPS.length - 1;

  return (
    <div style={styles.overlay}>
      <div style={styles.card}>
        <div style={styles.stepIndicator}>
          {currentIdx + 1} / {TOOLTIPS.length}
        </div>
        <h3 style={styles.title}>{tip.title}</h3>
        <p style={styles.body}>{tip.body}</p>
        <div style={styles.footer}>
          <button type="button" style={styles.skipBtn} onClick={handleSkip}>
            Omitir
          </button>
          <button type="button" style={styles.nextBtn} onClick={handleNext}>
            {isLast ? 'Entendido' : 'Siguiente'}
          </button>
        </div>
        {/* Progress dots */}
        <div style={styles.dots}>
          {TOOLTIPS.map((_, idx) => (
            <span
              key={idx}
              style={{
                ...styles.dot,
                background: idx === currentIdx ? 'var(--color-brand, #0f3a5a)' : '#d4d4d4',
              }}
            />
          ))}
        </div>
      </div>
    </div>
  );
};

const styles = {
  overlay: {
    position: 'fixed',
    inset: 0,
    background: 'rgba(0,0,0,0.45)',
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
    zIndex: 9999,
    padding: '1rem',
    // pointer-events: none on the dark backdrop so underlying tiles remain clickable
    // (clicking the backdrop still calls handleSkip via the card's dismiss button).
    // The card itself re-enables pointer-events so buttons work normally.
    pointerEvents: 'none',
  },
  card: {
    background: '#fff',
    borderRadius: 12,
    padding: '1.5rem',
    maxWidth: 380,
    width: '100%',
    boxShadow: '0 8px 30px rgba(0,0,0,0.2)',
    animation: 'tooltipFadeIn 250ms ease',
    // Re-enable pointer events only for the card — backdrop stays non-blocking.
    pointerEvents: 'auto',
  },
  stepIndicator: {
    fontSize: '0.72rem',
    fontWeight: 600,
    color: '#9ca3af',
    marginBottom: '0.5rem',
    textTransform: 'uppercase',
    letterSpacing: '0.5px',
  },
  title: {
    margin: '0 0 0.4rem',
    fontSize: '1.05rem',
    fontWeight: 700,
    color: '#111827',
  },
  body: {
    margin: '0 0 1rem',
    fontSize: '0.875rem',
    color: '#4b5563',
    lineHeight: 1.5,
  },
  footer: {
    display: 'flex',
    justifyContent: 'space-between',
    alignItems: 'center',
    gap: '0.75rem',
  },
  skipBtn: {
    background: 'transparent',
    border: 'none',
    color: '#9ca3af',
    fontSize: '0.8125rem',
    fontWeight: 500,
    cursor: 'pointer',
    padding: '0.3rem 0.6rem',
  },
  nextBtn: {
    background: 'var(--color-brand, #0f3a5a)',
    color: '#fff',
    border: 'none',
    borderRadius: 6,
    padding: '0.5rem 1.2rem',
    fontSize: '0.8125rem',
    fontWeight: 700,
    cursor: 'pointer',
  },
  dots: {
    display: 'flex',
    justifyContent: 'center',
    gap: '0.35rem',
    marginTop: '0.75rem',
  },
  dot: {
    width: 8,
    height: 8,
    borderRadius: '50%',
    transition: 'background 200ms ease',
  },
};

export default OnboardingTooltips;
