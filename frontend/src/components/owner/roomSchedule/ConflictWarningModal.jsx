import React from 'react';

/**
 * Modal de conflictos de sala.
 * Handles two cases:
 *  - resolvable: show warning + option to force-overwrite
 *  - blocking: show error (no overwrite possible)
 */
const ConflictWarningModal = ({
  show,
  conflicts,
  hasBlockingConflicts,
  appointmentsToDelete,
  submitting,
  onCancel,
  onConfirmOverwrite,
}) => {
  if (!show || conflicts.length === 0) return null;

  if (hasBlockingConflicts) {
    const blockingConflicts = conflicts.filter(c => !c.resolvable);
    return (
      <div className="conflict-modal-overlay" onClick={(e) => {
        if (e.target === e.currentTarget) onCancel();
      }}>
        <div className="conflict-modal">
          <div className="conflict-modal-header error">
            <div className="conflict-modal-icon"></div>
            <div className="conflict-modal-header-text">
              <h3>No se puede continuar</h3>
              <p>Hay turnos con reservas confirmadas en estos horarios</p>
            </div>
          </div>

          <div className="conflict-modal-body">
            <div className="conflict-summary">
              <div className="conflict-summary-item">
                <span className="conflict-summary-label">Turnos con reservas confirmadas:</span>
                <span className="conflict-summary-value error">
                  {blockingConflicts.length} turno{blockingConflicts.length !== 1 ? 's' : ''}
                </span>
              </div>
            </div>

            <div className="conflict-details">
              <h4>Turnos bloqueados</h4>
              <div className="conflict-items">
                {blockingConflicts.slice(0, 10).map((conflict, idx) => (
                  <div key={idx} className="conflict-item blocking">
                    <div className="conflict-item-header">
                      <div className="conflict-item-date">{conflict.date}</div>
                      <div className="conflict-item-badge error">Confirmado</div>
                    </div>
                    <div className="conflict-item-time">
                      {conflict.startTime} - {conflict.endTime}
                    </div>
                    {conflict.professionalName && (
                      <div className="conflict-item-reason blocking">
                        Profesional: {conflict.professionalName}
                      </div>
                    )}
                    {conflict.blockingReason && (
                      <div className="conflict-item-reason blocking">
                        {conflict.blockingReason}
                      </div>
                    )}
                  </div>
                ))}
                {blockingConflicts.length > 10 && (
                  <div className="more-conflicts-notice">
                    ... y {blockingConflicts.length - 10} turno{blockingConflicts.length - 10 !== 1 ? 's' : ''} más
                  </div>
                )}
              </div>
            </div>
          </div>

          <div className="conflict-modal-actions">
            <button className="btn-error-ok" onClick={onCancel}>
               Entendido
            </button>
          </div>
        </div>
      </div>
    );
  }

  // Resolvable conflicts
  return (
    <div className="conflict-modal-overlay" onClick={(e) => {
      if (e.target === e.currentTarget) onCancel();
    }}>
      <div className="conflict-modal">
        <div className="conflict-modal-header">
          <div className="conflict-modal-icon"></div>
          <div className="conflict-modal-header-text">
            <h3>Conflicto de Horarios</h3>
            <p>Se encontraron horarios superpuestos que necesitan tu atención</p>
          </div>
        </div>

        <div className="conflict-modal-body">
          <div className="conflict-summary">
            <div className="conflict-summary-item">
              <span className="conflict-summary-label">Turnos disponibles a eliminar:</span>
              <span className="conflict-summary-value warning">
                {appointmentsToDelete} turno{appointmentsToDelete !== 1 ? 's' : ''}
              </span>
            </div>
          </div>

          <div className="conflict-details">
            <h4>Turnos que serían eliminados</h4>
            <div className="conflict-items">
              {conflicts.slice(0, 10).map((conflict, idx) => (
                <div key={idx} className="conflict-item">
                  <div className="conflict-item-header">
                    <div className="conflict-item-date">{conflict.date}</div>
                    <div className="conflict-item-badge warning">Disponible</div>
                  </div>
                  <div className="conflict-item-time">
                    {conflict.startTime} - {conflict.endTime}
                  </div>
                  {conflict.professionalName && (
                    <div className="conflict-item-reason">
                      Profesional: {conflict.professionalName}
                    </div>
                  )}
                </div>
              ))}
              {conflicts.length > 10 && (
                <div className="more-conflicts-notice">
                  ... y {conflicts.length - 10} turno{conflicts.length - 10 !== 1 ? 's' : ''} más
                </div>
              )}
            </div>
          </div>
        </div>

        <div className="conflict-modal-actions">
          <button className="btn-cancel" onClick={onCancel}>
             Cancelar
          </button>
          <button
            className="btn-confirm-delete"
            onClick={onConfirmOverwrite}
            disabled={submitting}
          >
             Eliminar y crear nuevos
          </button>
        </div>
      </div>
    </div>
  );
};

export default ConflictWarningModal;
