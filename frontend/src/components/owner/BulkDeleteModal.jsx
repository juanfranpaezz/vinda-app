import React, { useState } from 'react';
import { Trash2, AlertTriangle, Search } from 'lucide-react';
import Button from '../ui/Button';
import Input from '../ui/Input';
import { showToast } from '../../utils/showToast';
import * as scheduleSetAPI from '../../services/api/scheduleSetAPI';
import './Modal.css';
import './BulkDeleteModal.css';

/**
 * Modal para eliminación masiva de bloques de horario.
 * Soporta múltiples criterios de selección.
 */
const BulkDeleteModal = ({ 
  isOpen, 
  onClose, 
  professionalId,
  companyId,
  scheduleSets = [], // Lista de conjuntos disponibles
  onSuccess 
}) => {
  const [loading, setLoading] = useState(false);
  const [criteriaType, setCriteriaType] = useState('scheduleSet');

  // Criterio: Por conjunto completo
  const [selectedSetId, setSelectedSetId] = useState('');

  // Criterio: Por rango de fechas
  const [dateFrom, setDateFrom] = useState('');
  const [dateUntil, setDateUntil] = useState('');

  // Criterio: Por días de la semana
  const [selectedWeekdays, setSelectedWeekdays] = useState([]);

  // Criterio: Por horario específico
  const [specificStartTime, setSpecificStartTime] = useState('');

  // Preview
  const [preview, setPreview] = useState(null);

  const daysOfWeek = [
    { value: 1, label: 'Lun' },
    { value: 2, label: 'Mar' },
    { value: 3, label: 'Mié' },
    { value: 4, label: 'Jue' },
    { value: 5, label: 'Vie' },
    { value: 6, label: 'Sáb' },
    { value: 7, label: 'Dom' },
  ];

  const handleWeekdayToggle = (day) => {
    setSelectedWeekdays(prev =>
      prev.includes(day)
        ? prev.filter(d => d !== day)
        : [...prev, day].sort()
    );
  };

  const handlePreview = () => {
    // Por ahora, preview simplificado
    const selectedSet = scheduleSets.find(s => s.id === parseInt(selectedSetId));
    
    if (criteriaType === 'scheduleSet' && selectedSet) {
      setPreview({
        blocksToDelete: selectedSet.totalBlocks,
        description: `Se eliminarán todos los bloques del conjunto "${selectedSet.name}"`,
      });
    } else if (criteriaType === 'dateRange' && dateFrom && dateUntil) {
      setPreview({
        blocksToDelete: '?',
        description: `Se eliminarán bloques entre ${dateFrom} y ${dateUntil}`,
      });
    } else if (criteriaType === 'weekdays' && selectedWeekdays.length > 0) {
      const daysNames = selectedWeekdays.map(d => 
        daysOfWeek.find(day => day.value === d)?.label
      ).join(', ');
      setPreview({
        blocksToDelete: '?',
        description: `Se eliminarán bloques de los días: ${daysNames}`,
      });
    } else if (criteriaType === 'specificTime' && specificStartTime) {
      setPreview({
        blocksToDelete: '?',
        description: `Se eliminarán bloques que inicien a las ${specificStartTime}`,
      });
    } else {
      showToast('Complete los criterios de eliminación', 'warning');
    }
  };

  const handleDelete = async () => {
    if (!preview) {
      showToast('Primero genere una vista previa', 'warning');
      return;
    }

    if (!confirm(`¿Está seguro de eliminar los bloques seleccionados?\n\nEsta acción no se puede deshacer.`)) {
      return;
    }

    setLoading(true);

    try {
      const criteria = {
        professionalId,
        companyId,
      };

      switch (criteriaType) {
        case 'scheduleSet':
          criteria.scheduleSetId = parseInt(selectedSetId);
          break;
        case 'dateRange':
          criteria.dateFrom = dateFrom;
          criteria.dateUntil = dateUntil;
          break;
        case 'weekdays':
          criteria.weekdays = selectedWeekdays;
          break;
        case 'specificTime':
          criteria.specificStartTime = specificStartTime;
          break;
      }

      const result = await scheduleSetAPI.bulkDeleteScheduleBlocks(professionalId, criteria);
      
      showToast(`Eliminados ${result.deletedCount} bloques exitosamente`, 'success');
      onSuccess();
      onClose();
    } catch (error) {
      showToast(`Error: ${error.message}`, 'error');
    } finally {
      setLoading(false);
    }
  };

  if (!isOpen) return null;

  return (
    <div className="modal-overlay" onClick={onClose}>
      <div className="modal-content bulk-delete-modal" onClick={e => e.stopPropagation()}>
        <div className="modal-header">
          <h2><Trash2 className="vinda-icon" size={24} /> Eliminar Horarios en Bloque</h2>
          <button className="modal-close" onClick={onClose}>×</button>
        </div>

        <div className="modal-body">
          <p className="warning-text">
            <AlertTriangle className="vinda-icon" size={18} style={{ verticalAlign: 'middle', marginRight: '0.35rem' }} /> Esta acción eliminará permanentemente los bloques seleccionados. Tenga cuidado.
          </p>

          <div className="criteria-selector">
            <h3>Seleccionar criterio de eliminación:</h3>

            {/* Por Conjunto Completo */}
            <div className="criteria-option">
              <label>
                <input
                  type="radio"
                  name="criteria"
                  value="scheduleSet"
                  checked={criteriaType === 'scheduleSet'}
                  onChange={(e) => setCriteriaType(e.target.value)}
                />
                <strong>Por conjunto completo</strong>
              </label>

              {criteriaType === 'scheduleSet' && (
                <div className="criteria-content">
                  <select
                    value={selectedSetId}
                    onChange={(e) => setSelectedSetId(e.target.value)}
                    className="select-input"
                  >
                    <option value="">-- Seleccionar conjunto --</option>
                    {scheduleSets.map(set => (
                      <option key={set.id} value={set.id}>
                        {set.name} ({set.totalBlocks} bloques)
                      </option>
                    ))}
                  </select>
                </div>
              )}
            </div>

            {/* Por Rango de Fechas */}
            <div className="criteria-option">
              <label>
                <input
                  type="radio"
                  name="criteria"
                  value="dateRange"
                  checked={criteriaType === 'dateRange'}
                  onChange={(e) => setCriteriaType(e.target.value)}
                />
                <strong>Por rango de fechas</strong>
              </label>

              {criteriaType === 'dateRange' && (
                <div className="criteria-content date-range">
                  <Input
                    label="Desde"
                    type="date"
                    value={dateFrom}
                    onChange={(e) => setDateFrom(e.target.value)}
                  />
                  <Input
                    label="Hasta"
                    type="date"
                    value={dateUntil}
                    onChange={(e) => setDateUntil(e.target.value)}
                    min={dateFrom}
                  />
                </div>
              )}
            </div>

            {/* Por Días de la Semana */}
            <div className="criteria-option">
              <label>
                <input
                  type="radio"
                  name="criteria"
                  value="weekdays"
                  checked={criteriaType === 'weekdays'}
                  onChange={(e) => setCriteriaType(e.target.value)}
                />
                <strong>Por día de la semana</strong>
              </label>

              {criteriaType === 'weekdays' && (
                <div className="criteria-content">
                  <div className="weekdays-selector">
                    {daysOfWeek.map(day => (
                      <button
                        key={day.value}
                        className={`weekday-button ${selectedWeekdays.includes(day.value) ? 'selected' : ''}`}
                        onClick={() => handleWeekdayToggle(day.value)}
                      >
                        {day.label}
                      </button>
                    ))}
                  </div>
                </div>
              )}
            </div>

            {/* Por Horario Específico */}
            <div className="criteria-option">
              <label>
                <input
                  type="radio"
                  name="criteria"
                  value="specificTime"
                  checked={criteriaType === 'specificTime'}
                  onChange={(e) => setCriteriaType(e.target.value)}
                />
                <strong>Por horario específico</strong>
              </label>

              {criteriaType === 'specificTime' && (
                <div className="criteria-content">
                  <Input
                    label="Bloques que inicien a las:"
                    type="time"
                    value={specificStartTime}
                    onChange={(e) => setSpecificStartTime(e.target.value)}
                  />
                  <p className="help-text">
                    Ej: Si selecciona "10:00", se eliminarán todos los bloques que inicien a las 10:00
                  </p>
                </div>
              )}
            </div>
          </div>

          {/* Vista Previa */}
          {preview && (
            <div className="preview-box danger">
              <h4> Vista Previa de Eliminación</h4>
              <div className="preview-content">
                <p className="preview-count">
                  <AlertTriangle className="vinda-icon" size={16} style={{ verticalAlign: 'middle', marginRight: '0.25rem' }} /> Se eliminarán aproximadamente <strong>{preview.blocksToDelete} bloques</strong>
                </p>
                <p className="preview-description">{preview.description}</p>
              </div>
              <p className="warning-note">
                <strong>Advertencia:</strong> Esta acción no se puede deshacer
              </p>
            </div>
          )}
        </div>

        <div className="modal-footer">
          <div className="footer-actions">
            <Button variant="secondary" onClick={onClose} disabled={loading}>
              Cancelar
            </Button>
            <Button variant="secondary" onClick={handlePreview} disabled={loading}>
              <Search className="vinda-icon" size={16} /> Vista Previa
            </Button>
            <Button 
              variant="danger" 
              onClick={handleDelete} 
              disabled={loading || !preview}
            >
              {loading ? 'Eliminando...' : <><Trash2 className="vinda-icon" size={16} /> Confirmar Eliminación</>}
            </Button>
          </div>
        </div>
      </div>
    </div>
  );
};

export default BulkDeleteModal;

