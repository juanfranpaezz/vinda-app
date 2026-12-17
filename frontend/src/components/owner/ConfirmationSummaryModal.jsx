import React from 'react';
import './ConfirmationSummaryModal.css';

/**
 * Modal de confirmación final que muestra el resumen de cambios
 * cuando hay horarios que NO se pueden crear por conflictos con reservas.
 */
const ConfirmationSummaryModal = ({
  isOpen,
  professionalSummaries, // Array: { professionalName, willDelete, willCreate, willNotCreate, blockedAppointments }
  onCancel,
  onConfirm
}) => {
  if (!isOpen || !professionalSummaries || professionalSummaries.length === 0) return null;

  const totalWillCreate = professionalSummaries.reduce((sum, p) => sum + p.willCreate, 0);
  const totalWillDelete = professionalSummaries.reduce((sum, p) => sum + p.willDelete, 0);
  const totalBlocked = professionalSummaries.reduce((sum, p) => sum + (p.blockedAppointments?.length || 0), 0);
  const professionalsNotAssigned = professionalSummaries.filter(p => p.action === 'no_asignar');

  return (
    <div className="confirmation-summary-overlay" onClick={(e) => {
      if (e.target === e.currentTarget) {
        // No cerrar automáticamente
      }
    }}>
      <div className="confirmation-summary-modal">
        {/* HEADER */}
        <div className="confirmation-header">
          <div className="confirmation-icon"></div>
          <h2>Resumen de Reasignación</h2>
        </div>

        {/* BODY */}
        <div className="confirmation-body">
          <p className="confirmation-intro">
            Se aplicarán los siguientes cambios. <strong>Algunos horarios NO se crearán</strong> debido a conflictos con reservas confirmadas:
          </p>

          {/* RESUMEN GLOBAL */}
          <div className="global-summary">
            <div className="summary-stat success">
              <div className="stat-number">{totalWillCreate}</div>
              <div className="stat-label">Horarios a crear</div>
            </div>
            <div className="summary-stat danger">
              <div className="stat-number">{totalBlocked}</div>
              <div className="stat-label">Horarios bloqueados</div>
            </div>
            <div className="summary-stat warning">
              <div className="stat-number">{totalWillDelete}</div>
              <div className="stat-label">Horarios a eliminar</div>
            </div>
          </div>

          {/* DETALLES POR PROFESIONAL */}
          <div className="professional-summaries">
            {professionalSummaries.map((prof, idx) => (
              <div key={idx} className="professional-summary-item">
                <div className="prof-summary-header">
                  <span className={`prof-summary-icon ${prof.action === 'no_asignar' ? 'not-assigned' : 'assigned'}`}>
                    {prof.action === 'no_asignar' ? '' : ''}
                  </span>
                  <h4>{prof.professionalName}</h4>
                </div>
                
                {prof.action === 'reasignar' ? (
                  <div className="prof-summary-details">
                    <div className="detail-row success">
                       Se eliminarán {prof.willDelete} horario{prof.willDelete !== 1 ? 's' : ''} disponible{prof.willDelete !== 1 ? 's' : ''}
                    </div>
                    <div className="detail-row success">
                       Se crearán {prof.willCreate} nuevo{prof.willCreate !== 1 ? 's' : ''} horario{prof.willCreate !== 1 ? 's' : ''}
                    </div>
                    
                    {prof.blockedAppointments && prof.blockedAppointments.length > 0 && (
                      <div className="blocked-section">
                        <div className="detail-row danger">
                           NO se crearán {prof.blockedAppointments.length} horario{prof.blockedAppointments.length !== 1 ? 's' : ''} por conflicto con reservas:
                        </div>
                        <ul className="blocked-list">
                          {prof.blockedAppointments.slice(0, 5).map((blocked, bidx) => (
                            <li key={bidx}>
                              <strong>{blocked.date}</strong> {blocked.startTime} - {blocked.endTime}
                              <br />
                              <span className="blocked-reason">{blocked.reason}</span>
                            </li>
                          ))}
                          {prof.blockedAppointments.length > 5 && (
                            <li className="more-blocked">
                              ... y {prof.blockedAppointments.length - 5} más
                            </li>
                          )}
                        </ul>
                      </div>
                    )}
                  </div>
                ) : (
                  <div className="prof-summary-details">
                    <div className="detail-row not-assigned">
                       NO se asignará a esta sala
                    </div>
                  </div>
                )}
              </div>
            ))}
          </div>

          {/* ADVERTENCIA FINAL */}
          {totalBlocked > 0 && (
            <div className="final-warning">
              <div className="warning-icon"></div>
              <div className="warning-text">
                <strong>Importante:</strong> Los horarios bloqueados NO se crearán. Si necesitás asignar esos horarios,
                primero tenés que cancelar las reservas confirmadas en las otras salas.
              </div>
            </div>
          )}

          {professionalsNotAssigned.length > 0 && (
            <div className="final-info">
              <div className="info-icon">ℹ</div>
              <div className="info-text">
                {professionalsNotAssigned.length} profesional{professionalsNotAssigned.length !== 1 ? 'es' : ''} no 
                se asignar{professionalsNotAssigned.length !== 1 ? 'án' : 'á'} a esta sala: {' '}
                <strong>{professionalsNotAssigned.map(p => p.professionalName).join(', ')}</strong>
              </div>
            </div>
          )}
        </div>

        {/* FOOTER */}
        <div className="confirmation-footer">
          <button className="btn-cancel-confirmation" onClick={onCancel}>
            Cancelar
          </button>
          <button className="btn-confirm-final" onClick={onConfirm}>
            Sí, aplicar cambios
          </button>
        </div>
      </div>
    </div>
  );
};

export default ConfirmationSummaryModal;

