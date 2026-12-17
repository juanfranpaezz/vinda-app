import React from 'react';

const DEFAULT_CHIPS = [
  'Reservar turno',
  'Ver mis turnos',
  'Cancelar turno',
];

/**
 * Horizontal scrollable row of quick-reply chips below the chat input.
 * Clicking a chip sends it as a user message.
 */
const QuickReplyChips = ({ chips = DEFAULT_CHIPS, onChipClick, disabled = false }) => {
  if (!chips || chips.length === 0) return null;

  return (
    <div className="vindaai-chips">
      {chips.map((chip) => (
        <button
          key={chip}
          className="vindaai-chips__chip"
          onClick={() => onChipClick?.(chip)}
          disabled={disabled}
          type="button"
        >
          {chip}
        </button>
      ))}
    </div>
  );
};

export default QuickReplyChips;
