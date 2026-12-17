import React from 'react';
import { createPortal } from 'react-dom';

/**
 * Modal de confirmación de conflicto con agenda del usuario
 * Bug 3b: Uses Portal to render outside parent modal DOM tree,
 * avoiding overflow:auto clipping issues
 */
const ConflictModal = ({ conflictingEvent, onConfirm, onCancel }) => {
  const modalContent = (
    <div className="modal-overlay" onClick={onCancel}>
      <div className="modal-content modal-conflict" onClick={(e) => e.stopPropagation()}>
        <div className="modal-icon modal-icon-warning"></div>

        <h3 className="modal-title">Se superpone con tu agenda</h3>

        <p className="modal-text">
          Tenés <strong>"{conflictingEvent.title}"</strong> a las <strong>{conflictingEvent.startTime}</strong>
        </p>

        <p className="modal-question">¿Querés reservar igual?</p>

        <div className="modal-actions">
          <button
            className="btn-secondary"
            onClick={onCancel}
          >
            Cancelar
          </button>
          <button
            className="btn-primary btn-warning"
            onClick={onConfirm}
          >
            Reservar igual
          </button>
        </div>
      </div>
    </div>
  );

  // Portal to document.body to escape parent modal's overflow clipping
  return createPortal(modalContent, document.body);
};

export default ConflictModal;

