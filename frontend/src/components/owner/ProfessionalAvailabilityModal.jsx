import React, { useState, useEffect } from 'react';
import * as professionalManagementAPI from '../../services/api/professionalManagementAPI';
import SchedulePatternWizard from './SchedulePatternWizard';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import './Modal.css';
import './ProfessionalAvailabilityModal.css';
import { useScheduleOverview, clearScheduleOverviewCache } from '../../hooks/useScheduleOverview';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';

/**
 * Modal para editar la disponibilidad de horarios de un profesional.
 * 
 * Funcionalidad:
 * - Ver horarios actuales disponibles
 * - Agregar nuevos bloques de horario
 * - Eliminar bloques existentes
 * - Detecta si requiere aprobación del profesional
 * - Envía solicitud directa o crea change request
 */
const ProfessionalAvailabilityModal = ({ 
  isOpen, 
  onClose, 
  professionalId, 
  professionalName,
  companyId,
  allowsFullManagement = false 
}) => {
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);
  const [currentSchedule, setCurrentSchedule] = useState([]);
  const [modifiedSchedule, setModifiedSchedule] = useState([]);
  const [hasChanges, setHasChanges] = useState(false);
  const [isWizardOpen, setIsWizardOpen] = useState(false);

  const daysOfWeek = [
    { value: 1, label: 'Lunes' },
    { value: 2, label: 'Martes' },
    { value: 3, label: 'Miércoles' },
    { value: 4, label: 'Jueves' },
    { value: 5, label: 'Viernes' },
    { value: 6, label: 'Sábado' },
    { value: 7, label: 'Domingo' },
  ];

  useEffect(() => {
    if (isOpen && professionalId && companyId) {
      loadCurrentSchedule();
    }
  }, [isOpen, professionalId, companyId]);

  useEffect(() => {
    // Detectar cambios
    const changed = JSON.stringify(currentSchedule) !== JSON.stringify(modifiedSchedule);
    setHasChanges(changed);
  }, [currentSchedule, modifiedSchedule]);

  //  FIX: Calcular fechas para schedule overview
  const dateRange = React.useMemo(() => {
    const today = new Date();
    const futureDate = new Date();
    futureDate.setDate(today.getDate() + 30);
    return {
      startDate: today.toISOString().split('T')[0],
      endDate: futureDate.toISOString().split('T')[0],
    };
  }, []);

  //  FIX: Usar SWR hook para schedule overview
  const {
    scheduleBlocks: scheduleBlocksFromSWR,
    error: scheduleError,
    isValidating,
    mutate: revalidateSchedule,
  } = useScheduleOverview({
    professionalId,
    companyId,
    startDate: dateRange.startDate,
    endDate: dateRange.endDate,
    config: {
      staleTime: 1 * 60 * 1000, // 1 minuto (en modal de edición, datos más frescos)
      revalidateInterval: 0, // No revalidar automáticamente en modal
    },
  });

  //  FIX: Sincronizar schedule blocks desde SWR
  useEffect(() => {
    if (scheduleBlocksFromSWR && scheduleBlocksFromSWR.length > 0) {
      setCurrentSchedule(scheduleBlocksFromSWR);
      setModifiedSchedule(scheduleBlocksFromSWR);
      setLoading(false);
    }
  }, [scheduleBlocksFromSWR]);

  //  FIX: Manejar errores de SWR
  useEffect(() => {
    if (scheduleError) {
      setError('Error al cargar los horarios actuales');
      setLoading(false);
    }
  }, [scheduleError]);

  //  FIX: Mantener loadCurrentSchedule para compatibilidad, pero ahora usa SWR
  const loadCurrentSchedule = async () => {
    setLoading(true);
    setError(null);
    // Los datos se cargan automáticamente con useScheduleOverview
    // Solo forzar revalidación si es necesario
    await revalidateSchedule();
  };

  const addScheduleBlock = () => {
    const newBlock = {
      id: `new-${Date.now()}`,
      weekday: 1,
      startTime: '09:00',
      endTime: '10:00',
      isNew: true,
    };
    setModifiedSchedule([...modifiedSchedule, newBlock]);
  };

  const removeScheduleBlock = (id) => {
    setModifiedSchedule(modifiedSchedule.filter(block => block.id !== id));
  };

  const updateScheduleBlock = (id, field, value) => {
    setModifiedSchedule(modifiedSchedule.map(block =>
      block.id === id ? { ...block, [field]: value } : block
    ));
  };

  const handleSave = async () => {
    setSaving(true);
    setError(null);

    try {
      // Preparar schedule en formato correcto (sin el flag isNew)
      const scheduleToSend = modifiedSchedule.map(block => ({
        weekday: block.weekday,
        startTime: block.startTime,
        endTime: block.endTime,
      }));

      const result = await professionalManagementAPI.updateSchedule(
        professionalId,
        companyId,
        scheduleToSend
      );

      //  FIX: Limpiar cache después de actualizar schedule
      clearScheduleOverviewCache(professionalId, companyId);

      if (result.updatedDirectly) {
        showToast('Horarios actualizados correctamente', 'success');
      } else {
        showToast('Solicitud enviada. El profesional debe aprobar los cambios.', 'success');
      }

      onClose();
    } catch (err) {
      logger.error('Error saving schedule', err);
      setError(err.response?.data?.message || 'Error al guardar los horarios');
    } finally {
      setSaving(false);
    }
  };

  const groupScheduleByDay = () => {
    const grouped = {};
    daysOfWeek.forEach(day => {
      grouped[day.value] = modifiedSchedule.filter(block => block.weekday === day.value);
    });
    return grouped;
  };

  if (!isOpen) return null;

  const groupedSchedule = groupScheduleByDay();

  return (
    <div className="modal-overlay" onClick={onClose}>
      <div 
        className="modal-content professional-availability-modal" 
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header */}
        <div className="modal-header">
          <div>
            <h2 className="modal-title">Editar Disponibilidad de Horarios</h2>
            <p className="modal-subtitle">{professionalName}</p>
          </div>
          <button className="modal-close-btn" onClick={onClose} disabled={saving}>
            ×
          </button>
        </div>

        {/* Alerta de permisos */}
        {!loading && (
          <div className={`permission-alert ${allowsFullManagement ? 'alert-success' : 'alert-warning'}`}>
            {allowsFullManagement ? (
              <>
                <span className="alert-icon"></span>
                <div className="alert-text">
                  <strong>Gestión Completa</strong>
                  <p>Los cambios se aplicarán inmediatamente sin requerir aprobación</p>
                </div>
              </>
            ) : (
              <>
                <span className="alert-icon"></span>
                <div className="alert-text">
                  <strong>Requiere Aprobación</strong>
                  <p>Los cambios serán enviados al profesional para su aprobación</p>
                </div>
              </>
            )}
          </div>
        )}

        {/* Body */}
        <div className="modal-body">
          {loading ? (
            <div className="modal-loading">
              <LoadingSpinnerBlock size="md" minHeight="180px" />
            </div>
          ) : error ? (
            <div className="modal-error">
              <p>{error}</p>
            </div>
          ) : (
            <>
              {/* Header con botón del asistente */}
              <div className="schedule-editor-header">
                <h3 className="editor-title">Editor Manual de Horarios</h3>
                <button
                  className="btn btn-secondary btn-wizard"
                  onClick={() => setIsWizardOpen(true)}
                  disabled={saving}
                >
                   Usar Asistente de Patrones
                </button>
              </div>

              {/* Lista de días con horarios */}
              <div className="schedule-editor">
                <div className="schedule-summary">
                  <div className="summary-item">
                    <span className="summary-label">Total de bloques:</span>
                    <span className="summary-value">{modifiedSchedule.length}</span>
                  </div>
                  <div className="summary-item">
                    <span className="summary-label">Días configurados:</span>
                    <span className="summary-value">
                      {Object.values(groupedSchedule).filter(blocks => blocks.length > 0).length} de 7
                    </span>
                  </div>
                </div>

                {daysOfWeek.map(day => (
                  <div key={day.value} className="day-section">
                    <div className="day-label">{day.label}</div>

                    <div className="day-blocks">
                      {groupedSchedule[day.value].length === 0 ? (
                        <div className="no-blocks">Sin horarios configurados</div>
                      ) : (
                        groupedSchedule[day.value].map(block => (
                          <div key={block.id} className="schedule-block-editor">
                            <div className="time-inputs">
                              <input
                                type="time"
                                value={block.startTime}
                                onChange={(e) => updateScheduleBlock(block.id, 'startTime', e.target.value)}
                                className="time-input"
                                disabled={saving}
                              />
                              <span className="time-separator">-</span>
                              <input
                                type="time"
                                value={block.endTime}
                                onChange={(e) => updateScheduleBlock(block.id, 'endTime', e.target.value)}
                                className="time-input"
                                disabled={saving}
                              />
                            </div>

                            <button
                              className="btn-remove"
                              onClick={() => removeScheduleBlock(block.id)}
                              disabled={saving}
                              title="Eliminar bloque"
                            >
                              
                            </button>
                          </div>
                        ))
                      )}
                    </div>
                  </div>
                ))}
              </div>

              {/* Botón agregar bloque */}
              <div className="add-block-section">
                <button
                  className="btn btn-secondary btn-add-block"
                  onClick={addScheduleBlock}
                  disabled={saving}
                >
                  + Agregar Bloque de Horario
                </button>
                <p className="add-block-hint">
                  Agrega un nuevo bloque y luego selecciona el día y horarios
                </p>
              </div>
            </>
          )}
        </div>

        {/* Footer */}
        {!loading && !error && (
          <div className="modal-footer">
            <button 
              className="btn btn-secondary" 
              onClick={onClose}
              disabled={saving}
            >
              Cancelar
            </button>
            <button
              className="btn btn-primary"
              onClick={handleSave}
              disabled={!hasChanges || saving}
            >
              {saving ? (
                <>
                  <span className="btn-spinner"></span>
                  Guardando...
                </>
              ) : allowsFullManagement ? (
                'Guardar Cambios'
              ) : (
                'Enviar Solicitud'
              )}
            </button>
          </div>
        )}

        {/* Wizard de patrones */}
        <SchedulePatternWizard
          isOpen={isWizardOpen}
          onClose={() => setIsWizardOpen(false)}
          professionalId={professionalId}
          professionalName={professionalName}
          companyId={companyId}
          onSuccess={(blocks) => {
            setModifiedSchedule(blocks);
            setIsWizardOpen(false);
          }}
        />
      </div>
    </div>
  );
};

export default ProfessionalAvailabilityModal;

