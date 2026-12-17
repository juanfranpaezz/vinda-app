import React from 'react';

/**
 * Skeleton loader — reemplaza spinners en estados de carga de páginas públicas.
 * Usa animación shimmer CSS pura, sin dependencias extra.
 *
 * Props:
 *   width       {string|number}  ej. "100%", 200         (default: "100%")
 *   height      {string|number}  ej. "1rem", 20          (default: "1rem")
 *   borderRadius {string|number} ej. "8px", 50%          (default: var(--radius-sm))
 *   className   {string}         clases extra             (default: "")
 *   style       {object}         estilos inline extra     (default: {})
 *   count       {number}         cuántas líneas renderizar (default: 1)
 *   gap         {string}         espacio entre líneas     (default: "0.5rem")
 */
// WAVE-C2 fix CAT05-V018 (audit 2026-04-25): borderRadius defaults moved to design tokens (--radius-sm/md/full)
const Skeleton = ({
  width = '100%',
  height = '1rem',
  borderRadius = 'var(--radius-sm)',
  className = '',
  style = {},
  count = 1,
  gap = '0.5rem',
}) => {
  const baseStyle = {
    display: 'block',
    width,
    height,
    borderRadius,
    ...style,
  };

  if (count === 1) {
    return <span className={`skeleton ${className}`} style={baseStyle} aria-hidden="true" />;
  }

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap }} aria-hidden="true">
      {Array.from({ length: count }, (_, i) => (
        <span
          key={i}
          className={`skeleton ${className}`}
          style={{
            ...baseStyle,
            /* La última línea es más corta para que se vea natural */
            width: i === count - 1 ? `calc(${typeof width === 'number' ? width + 'px' : width} * 0.75)` : width,
          }}
        />
      ))}
    </div>
  );
};

/**
 * Variante tarjeta: rectángulo skeleton de altura fija, útil para cards de resultados.
 */
export const SkeletonCard = ({ height = '120px', className = '', style = {} }) => (
  // WAVE-C2 fix CAT05-V018 (audit 2026-04-25): use --radius-sm token
  <div
    className={`skeleton ${className}`}
    style={{ width: '100%', height, borderRadius: 'var(--radius-sm)', ...style }}
    aria-hidden="true"
  />
);

/**
 * Variante avatar circular.
 */
export const SkeletonAvatar = ({ size = 40, className = '' }) => (
  // WAVE-C2 fix CAT05-V018 (audit 2026-04-25): use --radius-full for circle
  <span
    className={`skeleton ${className}`}
    style={{ display: 'inline-block', width: size, height: size, borderRadius: 'var(--radius-full)', flexShrink: 0 }}
    aria-hidden="true"
  />
);

export default Skeleton;
