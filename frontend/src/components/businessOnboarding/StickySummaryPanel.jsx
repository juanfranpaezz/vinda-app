import React from 'react';

/**
 * StickySummaryPanel — panel lateral derecho que muestra config en vivo del wizard (Pricing V4 Fase C 2026-04-28).
 *
 * Patrón Tesla/Samsung sticky summary (UX wizard sec 2.1+2.2): panel sticky derecha
 * actualiza en tiempo real "Vas: X sucursales, Y salas, Z profesionales" SIN mostrar precio.
 *
 * Investigación 3.1 explícito: NO mostrar precio en vivo durante captura de datos —
 * activa "haggling mental" (user juega con números para bajar precio en vez de contestar
 * la verdad de su negocio). Precio recién en step 3 (PlanResultStep, Fase D).
 *
 * Responsive: desktop sticky derecha; mobile aparece como card collapsable arriba (handled
 * por contenedor padre via CSS grid o conditional render — este componente solo es el body).
 *
 * Props:
 *   - sucursales: number | null
 *   - salasPorSucursal: number[]   (puede tener nulls — mostrar "?" si null)
 *   - profesionales: number | null
 */
const StickySummaryPanel = ({ sucursales, salasPorSucursal = [], profesionales }) => {
  const containerStyle = {
    backgroundColor: 'var(--color-surface)',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-md)',
    padding: '1.5rem',
    boxShadow: '0 1px 3px rgba(0,0,0,0.08)',
    position: 'sticky',
    top: '1.5rem',
  };

  const titleStyle = {
    fontSize: 'var(--text-sm)',
    fontWeight: 'var(--font-medium)',
    color: 'var(--color-text-secondary)',
    textTransform: 'uppercase',
    letterSpacing: '0.5px',
    margin: 0,
    marginBottom: '1rem',
  };

  const rowStyle = {
    display: 'flex',
    justifyContent: 'space-between',
    alignItems: 'baseline',
    padding: '0.5rem 0',
    borderBottom: '1px solid var(--color-border)',
    fontSize: 'var(--text-base)',
  };

  const lastRowStyle = {
    ...rowStyle,
    borderBottom: 'none',
  };

  const labelTextStyle = {
    color: 'var(--color-text-secondary)',
  };

  const valueTextStyle = {
    color: 'var(--color-text)',
    fontWeight: 'var(--font-medium)',
  };

  const noteStyle = {
    fontSize: 'var(--text-xs)',
    color: 'var(--color-text-tertiary)',
    marginTop: '1rem',
    fontStyle: 'italic',
    lineHeight: 1.4,
  };

  // Render salas como "4+3" si hay 2+ sucursales, "4" si una sola, "?" si null
  const renderSalas = () => {
    if (!Array.isArray(salasPorSucursal) || salasPorSucursal.length === 0) return '—';
    if (salasPorSucursal.every((s) => s == null)) return '—';
    return salasPorSucursal.map((s) => (s == null ? '?' : s)).join('+');
  };

  return (
    <aside style={containerStyle} aria-labelledby="summary-title">
      <h3 id="summary-title" style={titleStyle}>Tu configuración</h3>

      <div style={rowStyle}>
        <span style={labelTextStyle}>Sucursales</span>
        <span style={valueTextStyle}>{sucursales ?? '—'}</span>
      </div>

      <div style={rowStyle}>
        <span style={labelTextStyle}>Salas</span>
        <span style={valueTextStyle}>{renderSalas()}</span>
      </div>

      <div style={lastRowStyle}>
        <span style={labelTextStyle}>Profesionales</span>
        <span style={valueTextStyle}>{profesionales ?? '—'}</span>
      </div>

      {/* Investigación 3.1: NO mostrar precio en vivo — solo en step 3 */}
      <p style={noteStyle}>
        El plan recomendado y el precio se calculan en el siguiente paso.
      </p>
    </aside>
  );
};

export default StickySummaryPanel;
