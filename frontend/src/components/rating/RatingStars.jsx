import React from 'react';

/**
 * Componente reutilizable de estrellas.
 *
 * Modos:
 *  - interactive: permite seleccionar/hover (para el modal de calificación)
 *  - display: solo muestra el valor, no interactivo (para perfiles)
 */
const RatingStars = ({
  value = 0,
  onChange,
  size = 24,
  interactive = false,
  color = '#f59e0b',
  emptyColor = '#d1d5db',
}) => {
  const [hovered, setHovered] = React.useState(0);

  const displayed = interactive && hovered > 0 ? hovered : value;

  return (
    <span style={{ display: 'inline-flex', gap: '2px', lineHeight: 1 }}>
      {[1, 2, 3, 4, 5].map((star) => {
        const filled = star <= displayed;
        return (
          <svg
            key={star}
            width={size}
            height={size}
            viewBox="0 0 24 24"
            fill={filled ? color : 'none'}
            stroke={filled ? color : emptyColor}
            strokeWidth="1.5"
            style={{
              cursor: interactive ? 'pointer' : 'default',
              transition: 'transform 0.1s',
              transform: interactive && star <= hovered ? 'scale(1.15)' : 'scale(1)',
            }}
            onClick={() => interactive && onChange?.(star)}
            onMouseEnter={() => interactive && setHovered(star)}
            onMouseLeave={() => interactive && setHovered(0)}
          >
            <polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2" />
          </svg>
        );
      })}
    </span>
  );
};

export default RatingStars;
