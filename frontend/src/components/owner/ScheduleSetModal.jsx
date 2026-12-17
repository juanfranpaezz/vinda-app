import React, { useState, useEffect, useRef } from 'react';
import { BarChart2, ArrowRight } from 'lucide-react';
import Button from '../ui/Button';
import Input from '../ui/Input';
import Select from '../ui/Select';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import * as scheduleSetAPI from '../../services/api/scheduleSetAPI';
import './Modal.css';
import './ScheduleSetModal.css';

/**
 * Modal para Crear/Editar Conjuntos de Horarios.
 * Wizard de 4 pasos que incluye metadatos + configuración de horarios.
 * 
 * Paso 0: Metadatos (nombre, descripción, vigencia)
 * Paso 1: Selección de días
 * Paso 2: Horarios por día
 * Paso 3: Duración de slots y vista previa
 */
const ScheduleSetModal = ({ 
  isOpen, 
  onClose, 
  professionalId, 
  companyId,
  editingSet = null, // Si existe, estamos editando
  onSuccess 
}) => {
  const [currentStep, setCurrentStep] = useState(0);
  const [loading, setLoading] = useState(false);

  // Paso 0: Metadatos
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [validFrom, setValidFrom] = useState('');
  const [validUntil, setValidUntil] = useState('');

  // Paso 1: Días
  const [selectedDays, setSelectedDays] = useState([1, 2, 3, 4, 5]);

  // Paso 2: Horarios
  const [dayConfigs, setDayConfigs] = useState({});
  const [uniformSchedule, setUniformSchedule] = useState(true);
  const [uniformStartTime, setUniformStartTime] = useState('09:00');
  const [uniformEndTime, setUniformEndTime] = useState('18:00');

  // Paso 3: Duración
  const [slotDuration, setSlotDuration] = useState(60);

  // Preview
  const [preview, setPreview] = useState(null);

  // Ref para que el effect de sincronización sepa cuando NO debe sobrescribir dayConfigs
  // (caso: acaba de cargar configs individuales desde editingSet)
  const skipNextSyncRef = useRef(false);

  const daysOfWeek = [
    { value: 1, label: 'LUN', fullName: 'Lunes' },
    { value: 2, label: 'MAR', fullName: 'Martes' },
    { value: 3, label: 'MIÉ', fullName: 'Miércoles' },
    { value: 4, label: 'JUE', fullName: 'Jueves' },
    { value: 5, label: 'VIE', fullName: 'Viernes' },
    { value: 6, label: 'SÁB', fullName: 'Sábado' },
    { value: 7, label: 'DOM', fullName: 'Domingo' },
  ];

  // Cargar datos si estamos editando
  useEffect(() => {
    if (editingSet) {
      setName(editingSet.name || '');
      setDescription(editingSet.description || '');
      setValidFrom(editingSet.validFrom || '');
      setValidUntil(editingSet.validUntil || '');
      setSelectedDays(editingSet.daysOfWeek || [1, 2, 3, 4, 5]);
      setSlotDuration(editingSet.slotDurationMinutes || 60);

      // Cargar dayConfigs desde scheduleBlocks de la API
      // scheduleBlocks: [{ weekday: "MONDAY", startTime: "09:00:00", endTime: "18:00:00" }]
      const WEEKDAY_TO_NUMBER = {
        MONDAY: 1, TUESDAY: 2, WEDNESDAY: 3, THURSDAY: 4,
        FRIDAY: 5, SATURDAY: 6, SUNDAY: 7,
      };
      const toHHMM = (t) => (t && typeof t === 'string' ? t.substring(0, 5) : t);

      const blocks = editingSet.scheduleBlocks;
      if (Array.isArray(blocks) && blocks.length > 0) {
        const seen = new Set();
        const loadedConfigs = {};
        blocks.forEach((block) => {
          const dayNum = WEEKDAY_TO_NUMBER[block.weekday];
          if (dayNum !== undefined && !seen.has(dayNum)) {
            seen.add(dayNum);
            loadedConfigs[dayNum] = {
              startTime: toHHMM(block.startTime),
              endTime: toHHMM(block.endTime),
            };
          }
        });

        if (Object.keys(loadedConfigs).length > 0) {
          // Detectar si todos los días tienen el mismo horario para modo uniforme
          const times = Object.values(loadedConfigs);
          const allSame =
            times.length > 0 &&
            times.every(
              (t) => t.startTime === times[0].startTime && t.endTime === times[0].endTime
            );

          setUniformSchedule(allSame);
          if (allSame) {
            setUniformStartTime(times[0].startTime);
            setUniformEndTime(times[0].endTime);
            // El effect de sincronización regenerará dayConfigs desde uniformStart/End
          } else {
            // Horarios individuales: setear directamente y marcar para que el
            // effect de sincronización no sobrescriba en el próximo ciclo
            skipNextSyncRef.current = true;
            setDayConfigs(loadedConfigs);
          }
        }
      }
    }
  }, [editingSet]);

  // Sincronizar dayConfigs con selectedDays
  useEffect(() => {
    // Si acabamos de cargar configs individuales desde editingSet, saltar este ciclo
    if (skipNextSyncRef.current) {
      skipNextSyncRef.current = false;
      return;
    }
    const newConfigs = {};
    selectedDays.forEach(day => {
      if (uniformSchedule) {
        newConfigs[day] = { startTime: uniformStartTime, endTime: uniformEndTime };
      } else {
        newConfigs[day] = dayConfigs[day] || { startTime: '09:00', endTime: '18:00' };
      }
    });
    setDayConfigs(newConfigs);
  }, [selectedDays, uniformSchedule, uniformStartTime, uniformEndTime]);

  // Generar preview en paso 3
  useEffect(() => {
    if (currentStep === 3 && selectedDays.length > 0) {
      generatePreview();
    }
  }, [currentStep, dayConfigs, slotDuration]);

  const generatePreview = async () => {
    try {
      const dayConfigsArray = selectedDays.map(day => ({
        weekday: day,
        startTime: dayConfigs[day]?.startTime || '09:00',
        endTime: dayConfigs[day]?.endTime || '18:00',
      }));

      const previewData = await scheduleSetAPI.previewScheduleSet(professionalId, {
        name,
        description,
        validFrom: validFrom || new Date().toISOString().split('T')[0],
        validUntil: validUntil || null,
        recurrenceType: 'WEEKLY',
        daysOfWeek: selectedDays,
        slotDurationMinutes: slotDuration,
        dayConfigs: dayConfigsArray,
      });

      setPreview(previewData);
    } catch (error) {
      logger.error('Error generando preview', error);
    }
  };

  const handleNext = () => {
    // Validaciones por paso
    if (currentStep === 0) {
      if (!name.trim()) {
        showToast('El nombre es obligatorio', 'error');
        return;
      }
      if (!validFrom) {
        showToast('La fecha de inicio es obligatoria', 'error');
        return;
      }
    }

    if (currentStep === 1 && selectedDays.length === 0) {
      showToast('Debe seleccionar al menos un día', 'error');
      return;
    }

    if (currentStep === 2) {
      const invalidDays = selectedDays.filter(day => {
        const config = dayConfigs[day];
        return !config || !config.startTime || !config.endTime || config.startTime >= config.endTime;
      });
      
      if (invalidDays.length > 0) {
        showToast('Todos los días deben tener horarios válidos', 'error');
        return;
      }
    }

    if (currentStep < 3) {
      setCurrentStep(currentStep + 1);
    }
  };

  const handleBack = () => {
    if (currentStep > 0) {
      setCurrentStep(currentStep - 1);
    }
  };

  const handleSubmit = async () => {
    setLoading(true);

    try {
      const dayConfigsArray = selectedDays.map(day => ({
        weekday: day,
        startTime: dayConfigs[day].startTime,
        endTime: dayConfigs[day].endTime,
      }));

      const data = {
        name,
        description,
        validFrom,
        validUntil: validUntil || null,
        recurrenceType: 'WEEKLY',
        daysOfWeek: selectedDays,
        slotDurationMinutes: slotDuration,
        dayConfigs: dayConfigsArray,
      };

      if (editingSet) {
        await scheduleSetAPI.updateScheduleSet(professionalId, editingSet.id, data);
        showToast('Conjunto actualizado exitosamente', 'success');
      } else {
        await scheduleSetAPI.createScheduleSet(professionalId, companyId, data);
        showToast('Conjunto creado exitosamente', 'success');
      }

      onSuccess();
      onClose();
    } catch (error) {
      showToast(`Error: ${error.message}`, 'error');
    } finally {
      setLoading(false);
    }
  };

  const handleQuickSelect = (preset) => {
    switch (preset) {
      case 'weekdays':
        setSelectedDays([1, 2, 3, 4, 5]);
        break;
      case 'weekdays-sat':
        setSelectedDays([1, 2, 3, 4, 5, 6]);
        break;
      case 'all':
        setSelectedDays([1, 2, 3, 4, 5, 6, 7]);
        break;
      case 'weekend':
        setSelectedDays([6, 7]);
        break;
      case 'clear':
        setSelectedDays([]);
        break;
    }
  };

  if (!isOpen) return null;

  return (
    <div className="modal-overlay" onClick={onClose}>
      <div className="modal-content schedule-set-modal" onClick={e => e.stopPropagation()}>
        <div className="modal-header">
          <h2>{editingSet ? 'Editar' : 'Nuevo'} Conjunto de Horarios</h2>
          <button className="modal-close" onClick={onClose}>×</button>
        </div>

        {/* Indicador de pasos */}
        <div className="wizard-steps">
          {['Información', 'Días', 'Horarios', 'Confirmar'].map((label, index) => (
            <div 
              key={index} 
              className={`step ${currentStep === index ? 'active' : ''} ${currentStep > index ? 'completed' : ''}`}
            >
              <div className="step-number">{index + 1}</div>
              <div className="step-label">{label}</div>
            </div>
          ))}
        </div>

        <div className="modal-body">
          {/* PASO 0: Metadatos */}
          {currentStep === 0 && (
            <div className="wizard-step">
              <h3>Información del Conjunto</h3>
              
              <Input
                label="Nombre *"
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="Ej: Horario Verano 2026"
                maxLength={100}
              />

              <Input
                label="Descripción (opcional)"
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                placeholder="Ej: Horario reducido para época estival"
                maxLength={500}
                type="textarea"
              />

              <div className="ssm-grid-2">
                <Input
                  label="Fecha de inicio *"
                  type="date"
                  value={validFrom}
                  onChange={(e) => setValidFrom(e.target.value)}
                />

                <Input
                  label="Fecha de fin (opcional)"
                  type="date"
                  value={validUntil}
                  onChange={(e) => setValidUntil(e.target.value)}
                  min={validFrom}
                />
              </div>

              <p className="help-text">
                Si no especificas fecha de fin, el conjunto estará activo indefinidamente.
              </p>
            </div>
          )}

          {/* PASO 1: Selección de Días */}
          {currentStep === 1 && (
            <div className="wizard-step">
              <h3>¿Qué días trabaja?</h3>

              <div className="days-selector">
                {daysOfWeek.map(day => (
                  <button
                    key={day.value}
                    className={`day-button ${selectedDays.includes(day.value) ? 'selected' : ''}`}
                    onClick={() => {
                      if (selectedDays.includes(day.value)) {
                        setSelectedDays(selectedDays.filter(d => d !== day.value));
                      } else {
                        setSelectedDays([...selectedDays, day.value].sort());
                      }
                    }}
                  >
                    <span className="day-label">{day.label}</span>
                    <span className="day-name">{day.fullName}</span>
                  </button>
                ))}
              </div>

              <div className="quick-selects">
                <p>Accesos rápidos:</p>
                <div className="quick-select-buttons">
                  <Button size="small" variant="secondary" onClick={() => handleQuickSelect('weekdays')}>
                    Lun-Vie
                  </Button>
                  <Button size="small" variant="secondary" onClick={() => handleQuickSelect('weekdays-sat')}>
                    Lun-Sáb
                  </Button>
                  <Button size="small" variant="secondary" onClick={() => handleQuickSelect('all')}>
                    Todos
                  </Button>
                  <Button size="small" variant="secondary" onClick={() => handleQuickSelect('weekend')}>
                    Fin de semana
                  </Button>
                  <Button size="small" variant="secondary" onClick={() => handleQuickSelect('clear')}>
                    Limpiar
                  </Button>
                </div>
              </div>

              <p className="selected-summary">
                Seleccionados: <strong>{selectedDays.length} días</strong>
              </p>
            </div>
          )}

          {/* PASO 2: Horarios */}
          {currentStep === 2 && (
            <div className="wizard-step">
              <h3>Configurá el horario de trabajo</h3>

              <div className="uniform-toggle">
                <label>
                  <input
                    type="checkbox"
                    checked={uniformSchedule}
                    onChange={(e) => setUniformSchedule(e.target.checked)}
                  />
                  Mismo horario para todos los días
                </label>
              </div>

              {uniformSchedule ? (
                <div className="uniform-schedule">
                  <div className="ssm-grid-2">
                    <Input
                      label="Desde"
                      type="time"
                      value={uniformStartTime}
                      onChange={(e) => setUniformStartTime(e.target.value)}
                    />
                    <Input
                      label="Hasta"
                      type="time"
                      value={uniformEndTime}
                      onChange={(e) => setUniformEndTime(e.target.value)}
                    />
                  </div>
                </div>
              ) : (
                <div className="individual-schedules">
                  {selectedDays.map(day => {
                    const dayInfo = daysOfWeek.find(d => d.value === day);
                    return (
                      <div key={day} className="day-schedule">
                        <label>{dayInfo.fullName}</label>
                        <div className="ssm-grid-2--sm">
                          <Input
                            type="time"
                            value={dayConfigs[day]?.startTime || '09:00'}
                            onChange={(e) => setDayConfigs({
                              ...dayConfigs,
                              [day]: { ...dayConfigs[day], startTime: e.target.value }
                            })}
                          />
                          <Input
                            type="time"
                            value={dayConfigs[day]?.endTime || '18:00'}
                            onChange={(e) => setDayConfigs({
                              ...dayConfigs,
                              [day]: { ...dayConfigs[day], endTime: e.target.value }
                            })}
                          />
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          )}

          {/* PASO 3: Duración y Preview */}
          {currentStep === 3 && (
            <div className="wizard-step">
              <h3>Duración de turnos</h3>

              <Select
                label="Duración de cada turno"
                value={slotDuration}
                onChange={(e) => setSlotDuration(parseInt(e.target.value))}
                options={[
                  { value: 15, label: '15 minutos' },
                  { value: 30, label: '30 minutos' },
                  { value: 45, label: '45 minutos' },
                  { value: 60, label: '60 minutos (1 hora)' },
                  { value: 90, label: '90 minutos (1.5 horas)' },
                  { value: 120, label: '120 minutos (2 horas)' },
                ]}
              />

              {preview && (
                <div className="preview-box">
                  <h4><BarChart2 className="vinda-icon" size={18} /> Vista Previa</h4>
                  <div className="preview-summary">
                    <p><strong>Se generarán {preview.totalBlocks} bloques de horario</strong></p>
                    <p>{preview.summary}</p>
                  </div>

                  <div className="preview-details">
                    <h5>Distribución por día:</h5>
                    <ul>
                      {Object.entries(preview.blocksByDay || {}).map(([weekday, count]) => {
                        const dayInfo = daysOfWeek.find(d => d.value === parseInt(weekday));
                        return (
                          <li key={weekday}>
                            <strong>{dayInfo?.fullName}:</strong> {count} turnos
                          </li>
                        );
                      })}
                    </ul>
                  </div>
                </div>
              )}
            </div>
          )}
        </div>

        <div className="modal-footer">
          <div className="footer-actions">
            {currentStep > 0 && (
              <Button variant="secondary" onClick={handleBack} disabled={loading}>
                ← Atrás
              </Button>
            )}
            <Button variant="secondary" onClick={onClose} disabled={loading}>
              Cancelar
            </Button>
            {currentStep < 3 ? (
              <Button onClick={handleNext} disabled={loading}>
                Siguiente <ArrowRight className="vinda-icon" size={16} />
              </Button>
            ) : (
              <Button onClick={handleSubmit} disabled={loading}>
                {loading ? 'Guardando...' : editingSet ? 'Actualizar' : 'Crear Conjunto'}
              </Button>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};

export default ScheduleSetModal;

