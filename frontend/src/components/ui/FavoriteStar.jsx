import React from 'react';
import './FavoriteStar.css';

/**
 * Botón de estrella reutilizable para marcar/desmarcar favoritos.
 * Se posiciona en la esquina superior derecha de una tarjeta.
 *
 * @param {object} props
 * @param {boolean} props.isFavorite - Si la entidad está marcada como favorita
 * @param {function} props.onToggle  - Callback cuando se hace click en la estrella
 * @param {boolean} [props.disabled] - Deshabilitar mientras se procesa
 */
const FavoriteStar = ({ isFavorite, onToggle, disabled = false }) => {
  const handleClick = (e) => {
    e.stopPropagation(); // No propagar el click a la tarjeta
    e.preventDefault();
    if (!disabled) onToggle();
  };

  return (
    <button
      className={`favorite-star-btn${isFavorite ? ' favorite-star-btn--active' : ''}`}
      onClick={handleClick}
      disabled={disabled}
      title={isFavorite ? 'Quitar de favoritos' : 'Guardar como favorito'}
      aria-label={isFavorite ? 'Quitar de favoritos' : 'Guardar como favorito'}
      type="button"
    >
      <span className="favorite-star-icon">
        {isFavorite ? '' : ''}
      </span>
    </button>
  );
};

export default FavoriteStar;

