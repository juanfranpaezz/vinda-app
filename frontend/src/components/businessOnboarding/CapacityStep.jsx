import React, { useState } from 'react';
import Input from '../ui/Input';
import Button from '../ui/Button';
import StickySummaryPanel from './StickySummaryPanel';
import ComparePlansModal from './ComparePlansModal';

/**
 * CapacityStep — Step 2 del business onboarding wizard (Pricing V4 — Fase C 2026-04-28).
 *
 * UX writing 4.2-4.4 INVESTIGATION_WIZARD aplicado EXACTO en cada bloque.
 *
 * Decisiones CEO PO Gate aplicadas:
 *   - D1=A: 1 sucursal → tooltip "si atendés online, contá 1 sala virtual" (forzar floor 1).
 *   - D3=C: SIN defaults — todos los inputs arrancan vacíos. Botón "Calcular plan" disabled
 *     hasta que TODOS estén respondidos (validación inline).
 *
 * Edge cases (UX wizard sec 5):
 *   - 5.3: 0 sucursales/profes → validación inline (rojo discreto), CTA disabled. No alert modal.
 *   - 5.9: asimetría salas — si 2+ sucursales, render N inputs separados etiquetados "Sucursal 1, 2, 3...".
 *   - 5.10: profesionales rotando → tooltip "Si Juan trabaja en las 2 sucursales, es 1 profesional".
 *
 * Layout responsive: desktop = 2-col (form izq + sticky panel der); mobile = stacked
 * (panel arriba como card collapsable o justo después del form).
 *
 * Props:
 *   - state: { sucursales, salasPorSucursal, profesionales, planeaCrecer }
 *   - setField(name, value): updater general
 *   - setSalaForBranch(idx, value): updater de salas[idx] específico (Edge 5.9)
 *   - isStep2Valid(): boolean — gate del CTA
 *   - onBack(): volver al Step 1
 *   - onNext(): calcular plan (avanza al Step 3 — Fase D)
 */
const CapacityStep = ({
  state,
  setField,
  setSalaForBranch,
  isStep2Valid,
  onBack,
  onNext,
}) => {
  const { sucursales, salasPorSucursal, profesionales, planeaCrecer } = state;
  // D-T9: estado local para el modal de comparación de planes (Edge 5.5)
  const [showComparePlansModal, setShowComparePlansModal] = useState(false);

  // ── Helpers de parsing ────────────────────────────────────────────────────
  // Input numérico: convertir string vacío → null (no 0); número válido → number
  const parseNum = (val) => {
    if (val === '' || val === null || val === undefined) return null;
    const n = parseInt(val, 10);
    return Number.isNaN(n) ? null : n;
  };

  // ── Validation states inline (Edge 5.3) ───────────────────────────────────
  // Mostrar error rojo discreto solo cuando user tocó el campo Y es inválido
  const sucursalesError =
    sucursales !== null && (sucursales < 1 || sucursales > 50)
      ? sucursales < 1
        ? 'Necesitás al menos 1 sucursal para empezar.'
        : 'Máximo 50 sucursales. ¿Tu negocio es más grande? Contactanos.'
      : null;

  const profesionalesError =
    profesionales !== null && (profesionales < 1 || profesionales > 30)
      ? profesionales < 1
        ? 'Necesitás al menos 1 profesional.'
        : null // > 30 es válido pero dispara enterprise flow en Step 3 (Fase D)
      : null;

  const salasError = (idx) => {
    const v = salasPorSucursal[idx];
    if (v == null) return null; // aún no tocó
    if (v < 1) return 'Cada sucursal necesita al menos 1 sala.';
    if (v > 30) return 'Máximo 30 salas por sucursal.';
    return null;
  };

  // ── Layout styles ─────────────────────────────────────────────────────────
  const gridStyle = {
    display: 'grid',
    gridTemplateColumns: 'minmax(0, 1fr) 320px',
    gap: '2rem',
    alignItems: 'start',
  };

  // Mobile: stack columns (sticky panel goes below form on small screens)
  const mobileMediaQuery = '@media (max-width: 900px)';

  const sectionStyle = {
    marginBottom: '2.5rem',
  };

  const blockTitleStyle = {
    fontSize: 'var(--text-lg)',
    fontWeight: 'var(--font-medium)',
    color: 'var(--color-text)',
    margin: 0,
    marginBottom: '0.5rem',
  };

  const helpTextStyle = {
    fontSize: 'var(--text-sm)',
    color: 'var(--color-text-secondary)',
    margin: 0,
    marginBottom: '1rem',
    lineHeight: 1.5,
  };

  const inputContainerStyle = {
    maxWidth: '320px',
  };

  const branchInputContainerStyle = {
    display: 'flex',
    flexDirection: 'column',
    gap: '0.5rem',
    maxWidth: '480px',
  };

  const branchInputRowStyle = {
    display: 'grid',
    gridTemplateColumns: '120px 1fr',
    gap: '0.75rem',
    alignItems: 'baseline',
  };

  const branchLabelStyle = {
    fontSize: 'var(--text-sm)',
    color: 'var(--color-text-secondary)',
    fontWeight: 'var(--font-medium)',
  };

  const tooltipStyle = {
    fontSize: 'var(--text-xs)',
    color: 'var(--color-text-tertiary)',
    fontStyle: 'italic',
    marginTop: '0.5rem',
    lineHeight: 1.4,
  };

  const checkboxRowStyle = {
    display: 'flex',
    alignItems: 'center',
    gap: '0.5rem',
    marginTop: '1rem',
    fontSize: 'var(--text-sm)',
    color: 'var(--color-text-secondary)',
    cursor: 'pointer',
  };

  const ctaRowStyle = {
    display: 'flex',
    gap: '1rem',
    justifyContent: 'flex-end',
    marginTop: '2rem',
    paddingTop: '1.5rem',
    borderTop: '1px solid var(--color-border)',
  };

  const titleStyle = {
    fontSize: 'var(--text-2xl)',
    fontWeight: 'var(--font-medium)',
    color: 'var(--color-text)',
    margin: 0,
    marginBottom: '2rem',
  };

  const valid = isStep2Valid();

  return (
    <div>
      <h2 style={titleStyle}>Contanos sobre tu negocio</h2>

      {/* Inline style block para responsive (no .css file dedicado para minimizar archivos nuevos) */}
      <style>{`
        @media (max-width: 900px) {
          .vbo-cap-grid {
            grid-template-columns: 1fr !important;
          }
          .vbo-cap-grid > aside {
            position: relative !important;
            top: auto !important;
            order: -1; /* mobile: panel ARRIBA del form para feedback inmediato */
          }
        }
      `}</style>

      <div className="vbo-cap-grid" style={gridStyle}>
        {/* ── Form column ─────────────────────────────────────────────────── */}
        <div>
          {/* ── Bloque 1: Sucursales (UX 4.2) ──────────────────────────── */}
          <section style={sectionStyle}>
            {/* [UX-LOCK] Copy EXACTO INVESTIGATION_WIZARD 4.2 — no modificar sin CEO approval */}
            <h3 style={blockTitleStyle}>¿Cuántos lugares físicos tenés donde atendés clientes?</h3>
            <p style={helpTextStyle}>
              Por ejemplo: si tenés un consultorio en Palermo y otro en Belgrano, son 2 sucursales.
              Si trabajás solo en un lugar (o a domicilio desde una sola base), es 1.
            </p>
            <div style={inputContainerStyle}>
              <Input
                label="Cantidad de sucursales"
                type="number"
                name="sucursales"
                value={sucursales ?? ''}
                onChange={(e) => setField('sucursales', parseNum(e.target.value))}
                placeholder="Ej: 1"
                error={sucursalesError}
                min={1}
                max={999}
              />
            </div>
          </section>

          {/* ── Bloque 2: Salas por sucursal (UX 4.3) ──────────────────── */}
          {/* Se renderiza solo cuando sucursales tiene valor válido — UX progresivo */}
          {typeof sucursales === 'number' && sucursales >= 1 && (
            <section style={sectionStyle}>
              {/* [UX-LOCK] Copy salas Step 2 (P11 v2) — CEO approved 2026-05-08. Sala = unidad de paralelismo
                  de turnos, NO de clientes. Cantidad de clientes por turno se define en cada servicio.
                  NO revertir a definición anterior sin CEO approval. See PO_WIZARD_UX_2026-05-08.md §P11. */}
              <h3 style={blockTitleStyle}>¿Cuántas salas tenés en total?</h3>
              <p style={helpTextStyle}>
                Una sala es un espacio donde se desarrolla un turno: puede ser un consultorio, un aula,
                un box, una sala virtual (Zoom o Meet)... Cada sala permite correr un turno a la vez.
                Si tenés varias salas, podés tener varios turnos en paralelo. Cada turno puede tener uno
                o varios clientes según el servicio (sesión individual, clase grupal, taller, etc.).
              </p>
              {/* Ejemplo visual diferenciado — mismo estilo que el tooltip existente.
                  Tip viejo de sala virtual eliminado porque el nuevo copy ya lo cubre. */}
              <p style={tooltipStyle}>
                Por ejemplo: si tenés 1 consultorio físico + 1 sala virtual, son 2 salas — corren 2 turnos
                al mismo tiempo. Si atendés desde 1 solo lugar, es 1 sala. La cantidad de clientes por turno
                la definís después en cada servicio.
              </p>

              <div style={branchInputContainerStyle}>
                {sucursales === 1 ? (
                  // 1 sucursal: 1 input simple, sin label "Sucursal 1"
                  <Input
                    label="Cantidad de salas"
                    type="number"
                    name="salas-0"
                    value={salasPorSucursal[0] ?? ''}
                    onChange={(e) => setSalaForBranch(0, parseNum(e.target.value))}
                    placeholder="Ej: 1"
                    error={salasError(0)}
                    min={1}
                    max={999}
                  />
                ) : (
                  // 2+ sucursales: N inputs separados etiquetados "Sucursal 1, 2, 3..." (Edge 5.9)
                  Array.from({ length: sucursales }).map((_, idx) => (
                    <div key={idx} style={branchInputRowStyle}>
                      <span style={branchLabelStyle}>Sucursal {idx + 1}</span>
                      <Input
                        label=""
                        type="number"
                        name={`salas-${idx}`}
                        value={salasPorSucursal[idx] ?? ''}
                        onChange={(e) => setSalaForBranch(idx, parseNum(e.target.value))}
                        placeholder="Ej: 3"
                        error={salasError(idx)}
                        min={1}
                        max={999}
                      />
                    </div>
                  ))
                )}
              </div>
            </section>
          )}

          {/* ── Bloque 3: Profesionales (UX 4.4) ───────────────────────── */}
          <section style={sectionStyle}>
            {/* [UX-LOCK] Copy EXACTO INVESTIGATION_WIZARD 4.4 — no modificar sin CEO approval */}
            <h3 style={blockTitleStyle}>¿Cuántos profesionales atienden clientes en tu negocio?</h3>
            <p style={helpTextStyle}>
              Contá solo los que dan los servicios (kinesiólogos, peluqueros, esteticistas, etc.).
              No cuentes vos si no atendés, ni a quien hace tareas administrativas o de limpieza.
            </p>
            {/* Edge 5.10: tooltip rotando profesionales */}
            <p style={tooltipStyle}>
              Tip: si Juan trabaja en las 2 sucursales, es 1 profesional, no 2. Contá personas, no horas.
            </p>

            <div style={inputContainerStyle}>
              <Input
                label="Cantidad de profesionales"
                type="number"
                name="profesionales"
                value={profesionales ?? ''}
                onChange={(e) => setField('profesionales', parseNum(e.target.value))}
                placeholder="Ej: 3"
                error={profesionalesError}
                min={1}
                max={999}
              />
            </div>

            {/* Checkbox "planeo crecer" — UX 4.4 último párrafo */}
            <label style={checkboxRowStyle}>
              <input
                type="checkbox"
                checked={!!planeaCrecer}
                onChange={(e) => setField('planeaCrecer', e.target.checked)}
              />
              <span>
                Por ahora son {profesionales ?? 'estos'}, pero planeo sumar más este año
              </span>
            </label>
          </section>

          {/* ── CTAs ────────────────────────────────────────────────────── */}
          <div style={ctaRowStyle}>
            <Button variant="secondary" onClick={onBack}>
              Volver
            </Button>
            {/* CEO Decisión 3=C: disabled hasta TODO completo */}
            <Button onClick={onNext} disabled={!valid}>
              Calcular plan
            </Button>
          </div>

          {/* D-T9: link discreto al comparador de planes (Edge 5.5 INVESTIGATION_WIZARD).
              Aparece DEBAJO del CTA para no distraer del flujo principal.
              En Step 2 el modal no tiene plan recomendado (el algoritmo no corrió aún). */}
          <div style={{ textAlign: 'center', marginTop: '1rem' }}>
            <button
              type="button"
              onClick={() => setShowComparePlansModal(true)}
              style={{
                background: 'none',
                border: 'none',
                color: 'var(--color-text-secondary)',
                cursor: 'pointer',
                fontSize: 'var(--text-xs)',
                textDecoration: 'underline',
                padding: '0.25rem',
              }}
            >
              ¿Preferís ver todos los planes ya?
            </button>
          </div>
        </div>

        {/* ── Sticky panel column (UX wizard sec 6.1 — Tesla/Samsung pattern) ─ */}
        <StickySummaryPanel
          sucursales={sucursales}
          salasPorSucursal={salasPorSucursal}
          profesionales={profesionales}
        />
      </div>

      {/* D-T9: comparador abierto desde el link del footer.
          recommendedPlan=null en Step 2 — el algoritmo no corrió aún, ninguna columna tiene highlight.
          Si el user elige un plan desde el modal durante Step 2, simplemente cerramos
          (la deducción real ocurre en Step 3). */}
      <ComparePlansModal
        isOpen={showComparePlansModal}
        onClose={() => setShowComparePlansModal(false)}
        recommendedPlan={null}
        currentSelectedPlan={null}
        billingCycle="MONTHLY"
        onSelectPlan={() => {
          // En Step 2, elegir un plan desde el modal no navega ni bloquea.
          setShowComparePlansModal(false);
        }}
      />
    </div>
  );
};

export default CapacityStep;
