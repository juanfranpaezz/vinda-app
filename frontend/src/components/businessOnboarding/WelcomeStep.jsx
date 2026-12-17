import React from 'react';
import Input from '../ui/Input';
import Button from '../ui/Button';
import { useAuth } from '../../state/AuthContext';

/**
 * WelcomeStep — Step 1 del business onboarding wizard (Pricing V4 — Fase C 2026-04-28).
 *
 * UX writing 4.1 INVESTIGATION_WIZARD aplicado EXACTO:
 *   "Bienvenida/o a VINDA. Antes de empezar, contanos un poco sobre tu negocio para
 *    armar tu prueba de 30 días con la configuración justa.
 *    Te lleva menos de 2 minutos. No te pedimos tarjeta de crédito."
 *
 * Único campo: nombre del negocio. Email/password se pide en Step 4 (junto con tarjeta opcional —
 * Fase D) para no pedir credentials antes de mostrar valor (precio + features). Es la diferencia
 * con UnifiedRegister.jsx (consumer) que sí pide email/password upfront.
 *
 * Edge case 5.3: validación inline (no submit-time) — si businessName vacío, CTA disabled.
 *
 * Props:
 *   - businessName: string
 *   - onChange: (value) => void
 *   - onNext: () => void
 */
const WelcomeStep = ({ businessName, onChange, onNext }) => {
  // Min 2 chars (parity con UnifiedRegister name validation) — el dueño puede tener "Mi" como nombre comercial corto pero 1 char es typo
  const isValid = typeof businessName === 'string' && businessName.trim().length >= 2;

  // CEO 2026-05-08: saludo personalizado con primer nombre del usuario logueado.
  // user.fullName puede no existir en el objeto auth actual (AuthContext guarda {id,email,role,ClientId}).
  // Fallback a "Bienvenida" sin nombre si fullName es null/vacío — género femenino siempre (CEO override P7=A).
  const { user } = useAuth();
  const primerNombre = user?.fullName?.split(' ')?.[0]?.trim() || null;
  const saludoPrincipal = primerNombre ? `Bienvenida, ${primerNombre}` : 'Bienvenida';

  const handleSubmit = (e) => {
    e.preventDefault();
    if (isValid) onNext();
  };

  const heroStyle = {
    textAlign: 'center',
    marginBottom: '2rem',
  };

  const titleStyle = {
    fontSize: 'var(--text-2xl)',
    fontWeight: 'var(--font-medium)',
    color: 'var(--color-text)',
    margin: 0,
    marginBottom: '0.75rem',
    lineHeight: 1.3,
  };

  const subtitleStyle = {
    fontSize: 'var(--text-base)',
    color: 'var(--color-text-secondary)',
    margin: 0,
    marginBottom: '0.5rem',
    lineHeight: 1.5,
  };

  const reassuranceStyle = {
    fontSize: 'var(--text-sm)',
    color: 'var(--color-text-tertiary)',
    fontStyle: 'italic',
    margin: 0,
    marginTop: '0.75rem',
  };

  const hintStyle = {
    fontSize: 'var(--text-sm)',
    color: 'var(--color-text-secondary)',
    margin: 0,
    marginTop: '0.5rem',
    lineHeight: 1.5,
  };

  const formStyle = {
    maxWidth: '480px',
    margin: '0 auto',
  };

  const ctaContainerStyle = {
    display: 'flex',
    justifyContent: 'center',
    marginTop: '1rem',
  };

  return (
    <div>
      <div style={heroStyle}>
        {/* [UX-LOCK] Saludo personalizado femenino "Bienvenida, {primerNombre}" — CEO approved 2026-05-08 P7=A.
            Fallback "Bienvenida" cuando fullName es null. NO revertir a "Bienvenida/o" sin CEO approval.
            See PO_WIZARD_UX_2026-05-08.md §P7 + C_PHASE_OLA_2_2026-05-09.md §item-2. */}
        <h2 style={titleStyle}>{saludoPrincipal}</h2>
        <p style={subtitleStyle}>
          Antes de empezar, contanos un poco sobre tu negocio para armar tu prueba de 30 días con la configuración justa.
        </p>
        {/* CEO 2026-05-08 (1.1): sacar "No te pedimos tarjeta de crédito." del reassurance.
            Queda solo "Te lleva menos de 2 minutos." — la info de tarjeta va en Step 3. */}
        <p style={reassuranceStyle}>
          Te lleva menos de 2 minutos.
        </p>
      </div>

      <form style={formStyle} onSubmit={handleSubmit} noValidate>
        {/* CEO 2026-05-08 P9=A: placeholder con ejemplos concretos de nombres de negocio */}
        <Input
          label="¿Cómo se llama tu negocio?"
          name="businessName"
          value={businessName ?? ''}
          onChange={(e) => onChange(e.target.value)}
          placeholder="Ej: Estudio Laura, Centro Aurora, Consultorio López..."
          required
          autoFocus
        />
        {/* CEO 2026-05-08 P8=B: hint permanente debajo del input con ejemplos de nombres válidos.
            Texto visible siempre, no solo en error — ayuda al usuario a entender qué escribir. */}
        <p style={hintStyle}>
          Puede ser tu nombre profesional, el nombre de tu consultorio, o tu marca comercial.
        </p>

        <div style={ctaContainerStyle}>
          {/* CTA "Empezar" — disabled hasta nombre válido (UX wizard 5.3 inline validation) */}
          <Button type="submit" disabled={!isValid}>
            Empezar
          </Button>
        </div>
      </form>
    </div>
  );
};

export default WelcomeStep;
