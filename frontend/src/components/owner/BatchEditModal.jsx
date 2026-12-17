import React, { useState, useEffect } from 'react';
import { Search, Pencil, CheckCircle, XCircle, AlertTriangle, Check } from 'lucide-react';
import './BatchEditModal.css';
import { ownerAPI } from '../../services/api/ownerAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';

/**
 * Modal para editar un batch de horarios con filtros y preview.
 */
const BatchEditModal = ({ batch, roomId, onClose, onSuccess }) => {
  const [loading, setLoading] = useState(false);
  const [preview, setPreview] = useState(null);
  const [showPreview, setShowPreview] = useState(false);

  // Filtros
  const [filters, setFilters] = useState({
    startDate: '',
    endDate: '',
    startTime: '',
    endTime: '',
    daysOfWeek: [],
    professionalIds: [],
    onlyAvailable: true
  });

  // Actualizaciones
  const [updates, setUpdates] = useState({
    batchName: '',
    startTime: '',
    endTime: '',
    slotDurationMinutes: '',
    breakDurationMinutes: '',
    assignedProfessionalIds: []
  });

  // Días de la semana
  const weekdays = [
    { value: 'MONDAY', label: 'Lunes' },
    { value: 'TUESDAY', label: 'Martes' },
    { value: 'WEDNESDAY', label: 'Miércoles' },
    { value: 'THURSDAY', label: 'Jueves' },
    { value: 'FRIDAY', label: 'Viernes' },
    { value: 'SATURDAY', label: 'Sábado' },
    { value: 'SUNDAY', label: 'Domingo' }
  ];

  useEffect(() => {
    if (batch) {
      //  V15: Pre-llenar con datos del batch (parseados desde configJson)
      setUpdates({
        batchName: batch.batchName || '',
        startTime: batch.startTime || '',
        endTime: batch.endTime || '',
        slotDurationMinutes: batch.slotDurationMinutes || '',
        breakDurationMinutes: batch.breakDurationMinutes || 0,
        assignedProfessionalIds: batch.professionalIds || batch.assignedProfessionalIds || []
      });
      
      // También pre-llenar filtros con rangos de vigencia del batch
      if (batch.validFrom) {
        setFilters(prev => ({
          ...prev,
          startDate: batch.validFrom
        }));
      }
      if (batch.validUntil) {
        setFilters(prev => ({
          ...prev,
          endDate: batch.validUntil
        }));
      }
      if (batch.daysOfWeek && batch.daysOfWeek.length > 0) {
        setFilters(prev => ({
          ...prev,
          daysOfWeek: batch.daysOfWeek
        }));
      }
    }
  }, [batch]);

  const handleFilterChange = (field, value) => {
    setFilters(prev => ({ ...prev, [field]: value }));
    setShowPreview(false); // Reset preview cuando cambian filtros
  };

  const handleUpdateChange = (field, value) => {
    setUpdates(prev => ({ ...prev, [field]: value }));
    setShowPreview(false); // Reset preview cuando cambian updates
  };

  const toggleWeekday = (day) => {
    setFilters(prev => ({
      ...prev,
      daysOfWeek: prev.daysOfWeek.includes(day)
        ? prev.daysOfWeek.filter(d => d !== day)
        : [...prev.daysOfWeek, day]
    }));
    setShowPreview(false);
  };

  const handlePreview = async () => {
    setLoading(true);
    try {
      const request = {
        filters: {
          ...filters,
          startDate: filters.startDate || undefined,
          endDate: filters.endDate || undefined,
          startTime: filters.startTime || undefined,
          endTime: filters.endTime || undefined,
          daysOfWeek: filters.daysOfWeek.length > 0 ? filters.daysOfWeek : undefined,
          professionalIds: filters.professionalIds.length > 0 ? filters.professionalIds : undefined
        },
        updates: {
          ...updates,
          batchName: updates.batchName || undefined,
          startTime: updates.startTime || undefined,
          endTime: updates.endTime || undefined,
          slotDurationMinutes: updates.slotDurationMinutes ? parseInt(updates.slotDurationMinutes) : undefined,
          breakDurationMinutes: updates.breakDurationMinutes ? parseInt(updates.breakDurationMinutes) : undefined,
          assignedProfessionalIds: updates.assignedProfessionalIds.length > 0 ? updates.assignedProfessionalIds : undefined
        },
        previewOnly: true
      };

      const result = await ownerAPI.previewBatchEdit(roomId, batch.batchId, request);
      setPreview(result);
      setShowPreview(true);
    } catch (error) {
      logger.error('Error getting preview', error);
      showToast('Error al obtener vista previa: ' + (error.response?.data?.message || error.message), 'error');
    } finally {
      setLoading(false);
    }
  };

  const handleSubmit = async () => {
    if (!showPreview) {
      showToast('Por favor, genera una vista previa antes de confirmar.', 'warning');
      return;
    }

    if (!preview.canProceed) {
      showToast('No se puede proceder con la edición debido a errores.', 'error');
      return;
    }

    setLoading(true);
    try {
      const request = {
        filters: {
          ...filters,
          startDate: filters.startDate || undefined,
          endDate: filters.endDate || undefined,
          startTime: filters.startTime || undefined,
          endTime: filters.endTime || undefined,
          daysOfWeek: filters.daysOfWeek.length > 0 ? filters.daysOfWeek : undefined,
          professionalIds: filters.professionalIds.length > 0 ? filters.professionalIds : undefined
        },
        updates: {
          ...updates,
          batchName: updates.batchName || undefined,
          startTime: updates.startTime || undefined,
          endTime: updates.endTime || undefined,
          slotDurationMinutes: updates.slotDurationMinutes ? parseInt(updates.slotDurationMinutes) : undefined,
          breakDurationMinutes: updates.breakDurationMinutes ? parseInt(updates.breakDurationMinutes) : undefined,
          assignedProfessionalIds: updates.assignedProfessionalIds.length > 0 ? updates.assignedProfessionalIds : undefined
        },
        previewOnly: false
      };

      await ownerAPI.editBatch(roomId, batch.batchId, request);
      showToast('Batch editado exitosamente', 'success');
      onSuccess();
      onClose();
    } catch (error) {
      logger.error('Error editing batch', error);
      showToast('Error al editar batch: ' + (error.response?.data?.message || error.message), 'error');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="batch-edit-modal-overlay" onClick={onClose}>
      <div className="batch-edit-modal" onClick={(e) => e.stopPropagation()}>
        <div className="batch-edit-modal-header">
          <h2>Editar Conjunto: {batch?.batchName}</h2>
          <button className="batch-edit-modal-close" onClick={onClose}>×</button>
        </div>

        <div className="batch-edit-modal-body">
          {/* Sección: Filtros */}
          <div className="batch-edit-section">
            <h3 className="batch-edit-section-title"><Search className="vinda-icon" size={18} /> Filtros (¿Qué turnos modificar?)</h3>
            <p className="batch-edit-section-description">
              Seleccioná los turnos que querés modificar aplicando filtros
            </p>

            <div className="batch-edit-form-grid">
              <div className="batch-edit-form-group">
                <label>Desde fecha:</label>
                <input
                  type="date"
                  value={filters.startDate}
                  onChange={(e) => handleFilterChange('startDate', e.target.value)}
                />
              </div>

              <div className="batch-edit-form-group">
                <label>Hasta fecha:</label>
                <input
                  type="date"
                  value={filters.endDate}
                  onChange={(e) => handleFilterChange('endDate', e.target.value)}
                />
              </div>

              <div className="batch-edit-form-group">
                <label>Desde hora:</label>
                <input
                  type="time"
                  value={filters.startTime}
                  onChange={(e) => handleFilterChange('startTime', e.target.value)}
                />
              </div>

              <div className="batch-edit-form-group">
                <label>Hasta hora:</label>
                <input
                  type="time"
                  value={filters.endTime}
                  onChange={(e) => handleFilterChange('endTime', e.target.value)}
                />
              </div>
            </div>

            <div className="batch-edit-form-group">
              <label>Días de la semana:</label>
              <div className="batch-edit-weekdays">
                {weekdays.map(day => (
                  <button
                    key={day.value}
                    className={`batch-edit-weekday-btn ${filters.daysOfWeek.includes(day.value) ? 'active' : ''}`}
                    onClick={() => toggleWeekday(day.value)}
                  >
                    {day.label}
                  </button>
                ))}
              </div>
            </div>

            <div className="batch-edit-form-group">
              <label>
                <input
                  type="checkbox"
                  checked={filters.onlyAvailable}
                  onChange={(e) => handleFilterChange('onlyAvailable', e.target.checked)}
                />
                Solo turnos disponibles (recomendado)
              </label>
            </div>
          </div>

          {/* Sección: Actualizaciones */}
          <div className="batch-edit-section">
            <h3 className="batch-edit-section-title"><Pencil className="vinda-icon" size={18} /> Actualizaciones (¿Cómo modificarlos?)</h3>
            <p className="batch-edit-section-description">
              Define los nuevos valores para los turnos filtrados
            </p>

            <div className="batch-edit-form-grid">
              <div className="batch-edit-form-group batch-edit-full-width">
                <label>Nuevo nombre del conjunto:</label>
                <input
                  type="text"
                  value={updates.batchName}
                  onChange={(e) => handleUpdateChange('batchName', e.target.value)}
                  placeholder={batch?.batchName}
                />
              </div>

              <div className="batch-edit-form-group">
                <label>Nueva hora inicio:</label>
                <input
                  type="time"
                  value={updates.startTime}
                  onChange={(e) => handleUpdateChange('startTime', e.target.value)}
                />
              </div>

              <div className="batch-edit-form-group">
                <label>Nueva hora fin:</label>
                <input
                  type="time"
                  value={updates.endTime}
                  onChange={(e) => handleUpdateChange('endTime', e.target.value)}
                />
              </div>

              <div className="batch-edit-form-group">
                <label>Duración turno (min):</label>
                <input
                  type="number"
                  min="15"
                  step="15"
                  value={updates.slotDurationMinutes}
                  onChange={(e) => handleUpdateChange('slotDurationMinutes', e.target.value)}
                  placeholder={batch?.slotDurationMinutes}
                />
              </div>

              <div className="batch-edit-form-group">
                <label>Descanso (min):</label>
                <input
                  type="number"
                  min="0"
                  step="5"
                  value={updates.breakDurationMinutes}
                  onChange={(e) => handleUpdateChange('breakDurationMinutes', e.target.value)}
                  placeholder={batch?.breakDurationMinutes || '0'}
                />
              </div>
            </div>
          </div>

          {/* Vista previa */}
          {showPreview && preview && (
            <div className={`batch-edit-preview ${preview.canProceed ? 'success' : 'error'}`}>
              <h3 className="batch-edit-section-title">
                {preview.canProceed ? <><CheckCircle className="vinda-icon" size={18} /> Vista Previa</> : <><XCircle className="vinda-icon" size={18} /> Errores</>}
              </h3>
              
              <p className="batch-edit-preview-message">{preview.message}</p>

              <div className="batch-edit-preview-stats">
                <div className="batch-edit-preview-stat">
                  <strong>{preview.appointmentsToModify}</strong>
                  <span>Turnos a modificar</span>
                </div>
                <div className="batch-edit-preview-stat">
                  <strong>{preview.appointmentsBooked}</strong>
                  <span>Turnos reservados</span>
                </div>
                <div className="batch-edit-preview-stat">
                  <strong>{preview.appointmentsUnchanged}</strong>
                  <span>Sin cambios</span>
                </div>
              </div>

              {preview.warnings && preview.warnings.length > 0 && (
                <div className="batch-edit-preview-warnings">
                  <h4><AlertTriangle className="vinda-icon" size={16} /> Advertencias:</h4>
                  <ul>
                    {preview.warnings.map((warning, index) => (
                      <li key={index}>{warning}</li>
                    ))}
                  </ul>
                </div>
              )}

              {preview.errors && preview.errors.length > 0 && (
                <div className="batch-edit-preview-errors">
                  <h4><XCircle className="vinda-icon" size={16} /> Errores:</h4>
                  <ul>
                    {preview.errors.map((error, index) => (
                      <li key={index}>{error}</li>
                    ))}
                  </ul>
                </div>
              )}
            </div>
          )}
        </div>

        <div className="batch-edit-modal-footer">
          <button
            className="batch-edit-btn batch-edit-btn-secondary"
            onClick={onClose}
            disabled={loading}
          >
            Cancelar
          </button>
          <button
            className="batch-edit-btn batch-edit-btn-preview"
            onClick={handlePreview}
            disabled={loading}
          >
            {loading && !showPreview ? 'Generando...' : <><Search className="vinda-icon" size={16} /> Vista Previa</>}
          </button>
          <button
            className="batch-edit-btn batch-edit-btn-primary"
            onClick={handleSubmit}
            disabled={loading || !showPreview || !preview?.canProceed}
          >
            {loading && showPreview ? 'Guardando...' : <><Check className="vinda-icon" size={16} /> Confirmar Cambios</>}
          </button>
        </div>
      </div>
    </div>
  );
};

export default BatchEditModal;

