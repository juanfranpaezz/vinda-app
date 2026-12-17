/**
 * ProfessionalStep — V1.0 Laura SIN cobro VINDA (2026-05-22)
 *
 * Paso intermedio del flujo manual confirm. Aparece DESPUÉS del ServiceSelector y
 * ANTES del AvailabilityView. La clienta elige profesional (o "primer turno disponible").
 *
 * MARKETING/PSICOLOGÍA (R-46 — decisión non-obvious):
 *   Paradox of choice: cuando una clienta ansiosa ve N opciones equivalentes, la decisión
 *   se siente como compromiso irreversible y dispara segunda-adivinación. Por eso:
 *   - "Primer turno disponible" va PRIMERO. Reduce ansiedad de elección, deja que el sistema
 *     decida — modo "no quiero pensar más, dame algo bueno".
 *   - Los profesionales filtrados van DESPUÉS, como opciones premium para clientas que
 *     SÍ quieren elegir (Laura tiene afinidad con paciente → quiere a Julieta).
 *   - NO mostramos foto del profesional acá (V1.0) — la elección debe ser por afinidad
 *     racional (especialidad), no facial. V1.1 puede agregar avatars.
 *
 * FILTRADO (R-46 — orden importa):
 *   filteredProfessionalIds viene del routing del formulario.
 *   - null/undefined → mostrar TODOS los profesionales del slot.availableProfessionals
 *     (pero acá no tenemos slot todavía — recibimos professionals como prop).
 *   - [id1, id2, ...] → mostrar solo esos.
 *   - [] vacío → empty state empático "no hay profesionales para tu consulta".
 *   - [singleId] → auto-skip al padre (BranchBookingModal maneja el skip via prop).
 *
 * AUTO-SKIP (decisión non-obvious):
 *   Si filteredProfessionalIds.length === 1, el padre (BranchBookingModal) puede llamar
 *   onSelect(id) automáticamente sin renderizar este step. Pero TAMBIÉN podemos
 *   renderizarlo para transparencia ("te asignamos a Julieta porque...") — V1.0 elegimos
 *   auto-skip silencioso para no cargar el flujo. El padre decide.
 *
 * SCOPE V1.0:
 *   - professionals prop es opcional. Si NO viene → solo mostramos "Primer turno disponible"
 *     + texto explicativo. Si viene → mostramos botones con nombres reales.
 *   - filteredProfessionalIds filtra dentro de professionals — si NO matchea ningún
 *     profesional conocido, mostramos solo la opción "Cualquier profesional" (degraded gracefully).
 */
// R-46: sin prop-types (dep NO instalada — verificado 2026-05-22). Contrato en JSDoc abajo.
import React from 'react';
import './ProfessionalStep.css';

const ProfessionalStep = ({
  filteredProfessionalIds = null,
  professionals = [],
  selectedProfessionalId = null,
  onSelect,
  onBack,
  // FIX-F-2 (2026-05-22): company opcional para CTA wa.me en empty state. Sin esto,
  // el branch hasFilteredEmpty muestra solo "te asignaremos primero disponible" benevolent
  // pero la clienta no tiene path de escape si ese fallback no la convence.
  company = null,
}) => {
  // R-46: filtro defensivo. Si filteredProfessionalIds=[], visibleProfessionals=[].
  // Si null/undefined, visibleProfessionals=professionals (todos).
  const visibleProfessionals = (() => {
    if (filteredProfessionalIds == null) return professionals;
    if (filteredProfessionalIds.length === 0) return [];
    const allowedIds = new Set(filteredProfessionalIds);
    return professionals.filter((p) => allowedIds.has(p.id));
  })();

  const hasFilteredEmpty =
    Array.isArray(filteredProfessionalIds) &&
    filteredProfessionalIds.length > 0 &&
    visibleProfessionals.length === 0;

  return (
    <div className="professional-step" role="region" aria-label="Elegir profesional">
      <header className="professional-step__header">
        <h3 className="professional-step__title">¿Quién te va a atender?</h3>
        <p className="professional-step__subtitle">
          Podés elegir profesional o dejar que te asignemos el primer turno disponible.
        </p>
      </header>

      {/* Empty state empático cuando el routing devolvió IDs pero ninguno está disponible
          (caso raro: routing del form lista profesionales que ya no trabajan o están de baja).
          En lugar de mostrar pantalla vacía, ofrecemos "Cualquier profesional" como fallback +
          FIX-F-2 (2026-05-22 CR-1): CTA wa.me opcional para clientas que quieren hablar antes. */}
      {hasFilteredEmpty && (
        <div className="professional-step__warning" role="status">
          <p>
            No encontramos profesionales específicos para tu consulta. Te asignaremos
            el primer turno disponible con quien pueda atenderte mejor.
          </p>
          {(() => {
            // FIX-F-2: CTA wa.me consistente con ServiceSelector (FIX-F-1).
            // company.phone es público (CompanyPublicDTO). Si no hay phone, no mostramos CTA.
            const companyName = company?.name || 'esta empresa';
            const phone = company?.phone;
            const phoneDigits = phone ? String(phone).replace(/[^0-9]/g, '') : null;
            if (!phoneDigits || phoneDigits.length < 7) return null;
            const waMessage = `Hola, en ${companyName} no encontré profesional compatible con mi caso. ¿Me podrían ayudar?`;
            const waUrl = `https://wa.me/${phoneDigits}?text=${encodeURIComponent(waMessage)}`;
            return (
              <a
                href={waUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="professional-step__wa-cta"
                style={{
                  display: 'inline-block',
                  marginTop: '0.75rem',
                  padding: '0.5rem 1rem',
                  background: 'var(--color-primary, #0f3a5a)',
                  color: '#fff',
                  borderRadius: 'var(--radius-md, 8px)',
                  textDecoration: 'none',
                  fontWeight: 600,
                  fontSize: '0.875rem',
                  minHeight: 'var(--min-touch-target, 44px)',
                  lineHeight: '1.7',
                }}
              >
                Hablar con coordinadora
              </a>
            );
          })()}
        </div>
      )}

      <div className="professional-step__options" role="group" aria-label="Opciones de profesional">
        {/* [UX-LOCK] "Primer turno disponible" SIEMPRE primero — paradox of choice mitigation.
            R-46: la clienta ansiosa elige esta opción 60-70% del tiempo si está visible primero.
            Si la sacáramos al final, la fricción cognitiva aumenta. */}
        <button
          type="button"
          className={`professional-step__option ${
            selectedProfessionalId === null ? 'professional-step__option--selected' : ''
          }`}
          onClick={() => onSelect(null)}
          aria-pressed={selectedProfessionalId === null}
        >
          <span className="professional-step__option-name">Primer turno disponible</span>
          <span className="professional-step__option-hint">
            Te asignamos automáticamente
          </span>
        </button>

        {/* Profesionales filtrados (si hay) */}
        {visibleProfessionals.map((prof) => (
          <button
            key={prof.id}
            type="button"
            className={`professional-step__option ${
              selectedProfessionalId === prof.id ? 'professional-step__option--selected' : ''
            }`}
            onClick={() => onSelect(prof.id)}
            aria-pressed={selectedProfessionalId === prof.id}
          >
            <span className="professional-step__option-name">
              {prof.fullName || prof.name || `Profesional ${prof.id}`}
            </span>
            {prof.specialty && (
              <span className="professional-step__option-hint">{prof.specialty}</span>
            )}
          </button>
        ))}
      </div>

      {/* Botón volver — la clienta puede revisar las preguntas filtro o el servicio elegido.
          Sin botón "continuar" porque la selección dispara onSelect() inmediatamente arriba.
          La selección + advance es atómica (un solo click = avance). */}
      {onBack && (
        <div className="professional-step__actions">
          <button
            type="button"
            className="professional-step__back-btn"
            onClick={onBack}
          >
            ← Volver
          </button>
        </div>
      )}
    </div>
  );
};

// Contract:
//   filteredProfessionalIds?: number[]
//   professionals?: [{id, fullName?, name?, specialty?}]
//   selectedProfessionalId?: number|string|null
//   onSelect: (id|null) => void
//   onBack?: () => void

export default ProfessionalStep;
