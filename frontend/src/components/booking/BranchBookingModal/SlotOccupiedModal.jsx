import React from 'react';
import { createPortal } from 'react-dom';
import { XCircle } from 'lucide-react';

/**
 * Modal cuando el slot se ocupó justo antes de confirmar
 * Bug 3b: Uses Portal to render outside parent modal DOM tree,
 * avoiding overflow:auto clipping issues
 */
const SlotOccupiedModal = ({ message, alternatives, onAlternativeSelect, onBack }) => {
  const modalContent = (
    <div className="modal-overlay" onClick={onBack}>
      <div className="modal-content modal-slot-occupied" onClick={(e) => e.stopPropagation()}>
        <div className="modal-icon modal-icon-error"><XCircle className="vinda-icon" size={32} /></div>

        <h3 className="modal-title">Ese horario se ocupó recién</h3>

        <p className="modal-text">{message}</p>

        {alternatives && alternatives.length > 0 && (
          <div className="modal-alternatives">
            <p className="alternatives-label">Alternativas sugeridas:</p>
            <div className="alternatives-buttons">
              {alternatives.map((alt, idx) => (
                <button
                  key={idx}
                  className="btn-alternative"
                  onClick={() => onAlternativeSelect(alt)}
                >
                  {alt.time}
                </button>
              ))}
            </div>
          </div>
        )}

        <div className="modal-actions">
          <button
            className="btn-primary"
            onClick={onBack}
          >
            Volver a disponibilidad
          </button>
        </div>
      </div>
    </div>
  );

  // Portal to document.body to escape parent modal's overflow clipping
  return createPortal(modalContent, document.body);
};

export default SlotOccupiedModal;

