import React, { useState } from 'react';
import { professionalAPI } from '../../services/api/professionalAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import './ScheduleChangeRequestModal.css';

/**
 * Modal para que el profesional solicite cambios en una asignación aceptada.
 * 
 * Props:
 * - assignment: Objeto con la asignación
 * - onClose: Callback para cerrar modal
 * - onSuccess: Callback cuando se envía la solicitud
 */
const ScheduleChangeRequestModal = ({ assignment, onClose, onSuccess }) => {
  const [changeType, setChangeType] = useState('CANCEL');
  const [requestReason, setRequestReason] = useState('');
  const [proposedWeekday, setProposedWeekday] = useState(assignment.weekday || 1);
  const [proposedStartTime, setProposedStartTime] = useState(assignment.startTime || '09:00');
  const [proposedEndTime, setProposedEndTime] = useState(assignment.endTime || '18:00');
  const [loading, setLoading] = useState(false);

  const weekdayNames = ['Domingo', 'Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado'];

  const handleSubmit = async (e) => {
    e.preventDefault();

    if (!requestReason.trim()) {
      showToast('Por favor indica el motivo de tu solicitud', 'error');
      return;
    }

    if (changeType === 'MODIFY_TIME' && proposedStartTime >= proposedEndTime) {
      showToast('La hora de fin debe ser mayor a la de inicio', 'error');
      return;
    }

    try {
      setLoading(true);

      const requestData = {
        changeType,
        requestReason,
        ...(changeType === 'MODIFY_TIME' && {
          proposedWeekday,
          proposedStartTime,
          proposedEndTime,
        }),
        ...(changeType === 'REMOVE_DAY' && {
          proposedWeekday,
        }),
      };

      await professionalAPI.requestAssignmentChange(assignment.id, requestData);

      showToast('Solicitud enviada. El owner será notificado.', 'success');
      
      if (onSuccess) {
        onSuccess();
      }
      
      onClose();
    } catch (error) {
      logger.error('Error requesting change', error);
      showToast(
        error.response?.data?.message || 'Error al enviar la solicitud',
        'error'
      );
    } finally {
      setLoading(false);
    }
  };

  const getChangeTypeDescription = () => {
    switch (changeType) {
      case 'CANCEL':
        return 'Se cancelará toda tu asignación en esta sala';
      case 'MODIFY_TIME':
        return 'Se modificarán los horarios de tu asignación';
      case 'REMOVE_DAY':
        return 'Se removerá un día específico de tu asignación';
      default:
        return '';
    }
  };

  return (
    <div className="modal-overlay" onClick={onClose}>
      <div className="modal-content schedule-change-modal" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h2>Solicitar cambio de horario</h2>
          <button className="close-btn" onClick={onClose}></button>
        </div>

        <form onSubmit={handleSubmit} className="modal-body">
          <div className="current-assignment-info">
            <h3>Asignación actual</h3>
            <p><strong>Sala:</strong> {assignment.roomName}</p>
            <p><strong>Sucursal:</strong> {assignment.branchName}</p>
            {assignment.weekday && (
              <p><strong>Día:</strong> {weekdayNames[assignment.weekday]}</p>
            )}
            {assignment.startTime && (
              <p><strong>Horario:</strong> {assignment.startTime} - {assignment.endTime}</p>
            )}
          </div>

          <div className="form-group">
            <label>Tipo de cambio</label>
            <select
              value={changeType}
              onChange={(e) => setChangeType(e.target.value)}
              className="form-control"
            >
              <option value="CANCEL">Cancelar asignación completa</option>
              <option value="MODIFY_TIME">Modificar horarios</option>
              <option value="REMOVE_DAY">Remover un día específico</option>
            </select>
            <small className="form-hint">{getChangeTypeDescription()}</small>
          </div>

          {changeType === 'MODIFY_TIME' && (
            <div className="modify-time-section">
              <h4>Horarios propuestos</h4>
              
              <div className="form-group">
                <label>Día</label>
                <select
                  value={proposedWeekday}
                  onChange={(e) => setProposedWeekday(parseInt(e.target.value))}
                  className="form-control"
                >
                  {weekdayNames.map((name, idx) => idx > 0 && (
                    <option key={idx} value={idx}>{name}</option>
                  ))}
                </select>
              </div>

              <div className="time-inputs">
                <div className="form-group">
                  <label>Hora inicio</label>
                  <input
                    type="time"
                    value={proposedStartTime}
                    onChange={(e) => setProposedStartTime(e.target.value)}
                    className="form-control"
                    required
                  />
                </div>
                <div className="form-group">
                  <label>Hora fin</label>
                  <input
                    type="time"
                    value={proposedEndTime}
                    onChange={(e) => setProposedEndTime(e.target.value)}
                    className="form-control"
                    required
                  />
                </div>
              </div>
            </div>
          )}

          {changeType === 'REMOVE_DAY' && (
            <div className="form-group">
              <label>Día a remover</label>
              <select
                value={proposedWeekday}
                onChange={(e) => setProposedWeekday(parseInt(e.target.value))}
                className="form-control"
              >
                {weekdayNames.map((name, idx) => idx > 0 && (
                  <option key={idx} value={idx}>{name}</option>
                ))}
              </select>
            </div>
          )}

          <div className="form-group">
            <label>Motivo de la solicitud *</label>
            <textarea
              value={requestReason}
              onChange={(e) => setRequestReason(e.target.value)}
              className="form-control"
              placeholder="Explicá por qué necesitás este cambio..."
              rows="4"
              required
            />
            <small className="form-hint">
              Sé claro y específico para que el owner pueda evaluar tu solicitud
            </small>
          </div>

          <div className="modal-actions">
            <button
              type="button"
              className="btn btn-secondary"
              onClick={onClose}
              disabled={loading}
            >
              Cancelar
            </button>
            <button
              type="submit"
              className="btn btn-primary"
              disabled={loading || !requestReason.trim()}
            >
              {loading ? 'Enviando...' : 'Enviar solicitud'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};

export default ScheduleChangeRequestModal;

