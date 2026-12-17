import React from 'react';

/**
 * Stepper — wizard progress indicator (Pricing V4 — Fase C 2026-04-28).
 *
 * Patrón PatternFly enterprise: progress indicator visible siempre, usuario sabe dónde
 * está y cuánto falta (UX wizard sec 6.1). Diseño minimalista con dots numerados.
 *
 * Props:
 *   - current: 1..total — paso actual
 *   - total: cantidad total de steps (default 5 para business onboarding)
 *   - labels: array de strings — labels a mostrar bajo cada dot (opcional, recomendado)
 *
 * NO uso clickable steps — UX-LOCK: el user no puede saltar al step 4 sin completar
 * step 2 (sin capacities el plan deducido no tiene sentido). Back/forward es responsabilidad
 * del wizard container (botones explícitos).
 */
const Stepper = ({ current, total = 5, labels = [] }) => {
  const steps = Array.from({ length: total }, (_, i) => i + 1);

  const containerStyle = {
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
    gap: '0.5rem',
    marginBottom: '2rem',
    flexWrap: 'wrap',
  };

  const stepGroupStyle = {
    display: 'flex',
    flexDirection: 'column',
    alignItems: 'center',
    gap: '0.4rem',
    minWidth: '60px',
  };

  const dotStyle = (active, done) => ({
    width: '32px',
    height: '32px',
    borderRadius: '50%',
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
    fontSize: 'var(--text-sm)',
    fontWeight: 'var(--font-medium)',
    backgroundColor: done
      ? 'var(--color-primary)'
      : active
      ? 'var(--color-primary)'
      : 'var(--color-surface-raised)',
    color: done || active ? 'var(--color-text-inverse)' : 'var(--color-text-secondary)',
    border: `2px solid ${done || active ? 'var(--color-primary)' : 'var(--color-border)'}`,
    transition: 'all var(--transition-base)',
  });

  const labelStyle = (active) => ({
    fontSize: 'var(--text-xs)',
    color: active ? 'var(--color-text)' : 'var(--color-text-secondary)',
    fontWeight: active ? 'var(--font-medium)' : 'normal',
    textAlign: 'center',
    maxWidth: '90px',
    lineHeight: 1.2,
  });

  const connectorStyle = (done) => ({
    flex: '0 0 24px',
    height: '2px',
    backgroundColor: done ? 'var(--color-primary)' : 'var(--color-border)',
    marginTop: '-1.5rem', // align con centro del dot, no del label
    transition: 'background-color var(--transition-base)',
  });

  return (
    <div
      style={containerStyle}
      role="progressbar"
      aria-valuenow={current}
      aria-valuemin={1}
      aria-valuemax={total}
      aria-label={`Paso ${current} de ${total}`}
    >
      {steps.map((step, idx) => {
        const isActive = step === current;
        const isDone = step < current;
        return (
          <React.Fragment key={step}>
            <div style={stepGroupStyle}>
              <div style={dotStyle(isActive, isDone)} aria-current={isActive ? 'step' : undefined}>
                {isDone ? '✓' : step}
              </div>
              {labels[idx] && <span style={labelStyle(isActive || isDone)}>{labels[idx]}</span>}
            </div>
            {idx < total - 1 && <div style={connectorStyle(isDone)} />}
          </React.Fragment>
        );
      })}
    </div>
  );
};

export default Stepper;
