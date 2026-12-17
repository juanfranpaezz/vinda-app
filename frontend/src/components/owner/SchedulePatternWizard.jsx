import React, { useState, useEffect } from 'react';
import * as professionalManagementAPI from '../../services/api/professionalManagementAPI';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import './Modal.css';
import './SchedulePatternWizard.css';

/**
 * Wizard de 3 pasos para generar horarios desde un patrón recurrente.
 * 
 * Paso 1: Selección de días de trabajo
 * Paso 2: Configuración de horarios por día
 * Paso 3: Duración de turnos y pausas
 */
const SchedulePatternWizard = ({ 
  isOpen, 
  onClose, 
  professionalId, 
  professionalName,
  companyId,
  onSuccess 
}) => {
  const [currentStep, setCurrentStep] = useState(1);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  // Paso 1: Días seleccionados
  const [selectedDays, setSelectedDays] = useState([1, 2, 3, 4, 5]); // Lun-Vie por defecto

  // Paso 2: Configuración de horarios por día
  const [dayConfigs, setDayConfigs] = useState({
    1: { startTime: '09:00', endTime: '18:00' },
    2: { startTime: '09:00', endTime: '18:00' },
    3: { startTime: '09:00', endTime: '18:00' },
    4: { startTime: '09:00', endTime: '18:00' },
    5: { startTime: '09:00', endTime: '18:00' },
  });
  const [uniformSchedule, setUniformSchedule] = useState(true);
  const [uniformStartTime, setUniformStartTime] = useState('09:00');
  const [uniformEndTime, setUniformEndTime] = useState('18:00');

  // Paso 3: Configuración de turnos
  const [slotDuration, setSlotDuration] = useState(60);
  const [breakDuration, setBreakDuration] = useState(0);
  const [hasLunchBreak, setHasLunchBreak] = useState(false);
  const [lunchBreakStart, setLunchBreakStart] = useState('13:00');
  const [lunchBreakEnd, setLunchBreakEnd] = useState('14:00');

  // Generar opciones de 5 en 5 minutos
  const durationOptions = [];
  for (let i = 5; i <= 360; i += 5) {
    durationOptions.push(i);
  }

  const breakOptions = [];
  for (let i = 0; i <= 60; i += 5) {
    breakOptions.push(i);
  }

  // Vista previa
  const [preview, setPreview] = useState(null);

  const daysOfWeek = [
    { value: 1, label: 'LUN', fullName: 'Lunes' },
    { value: 2, label: 'MAR', fullName: 'Martes' },
    { value: 3, label: 'MIÉ', fullName: 'Miércoles' },
    { value: 4, label: 'JUE', fullName: 'Jueves' },
    { value: 5, label: 'VIE', fullName: 'Viernes' },
    { value: 6, label: 'SÁB', fullName: 'Sábado' },
    { value: 7, label: 'DOM', fullName: 'Domingo' },
  ];

  // Actualizar dayConfigs cuando cambian selectedDays
  useEffect(() => {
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

  // Generar vista previa cuando cambia configuración
  useEffect(() => {
    if (currentStep === 3) {
      generatePreview();
    }
  }, [currentStep, dayConfigs, slotDuration, breakDuration, hasLunchBreak, lunchBreakStart, lunchBreakEnd]);

  const handleDayToggle = (day) => {
    setSelectedDays(prev => 
      prev.includes(day) 
        ? prev.filter(d => d !== day)
        : [...prev, day].sort()
    );
  };

  const handleQuickSelect = (preset) => {
    switch (preset) {
      case 'mon-fri':
        setSelectedDays([1, 2, 3, 4, 5]);
        break;
      case 'mon-sat':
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
      default:
        break;
    }
  };

  const handleTimeChange = (day, field, value) => {
    setDayConfigs(prev => ({
      ...prev,
      [day]: {
        ...prev[day],
        [field]: value
      }
    }));
  };

  const handleUniformTimeChange = (field, value) => {
    if (field === 'startTime') {
      setUniformStartTime(value);
    } else {
      setUniformEndTime(value);
    }
    
    // Actualizar todos los días con el mismo horario
    const newConfigs = {};
    selectedDays.forEach(day => {
      newConfigs[day] = {
        startTime: field === 'startTime' ? value : uniformStartTime,
        endTime: field === 'endTime' ? value : uniformEndTime,
      };
    });
    setDayConfigs(newConfigs);
  };

  const generatePreview = () => {
    const effectiveDuration = parseInt(slotDuration);
    
    if (!effectiveDuration || effectiveDuration <= 0) {
      setPreview(null);
      return;
    }

    const previewData = {};
    let totalBlocks = 0;

    selectedDays.forEach(day => {
      const config = dayConfigs[day];
      if (!config) return;

      const blocks = calculateBlocksForDay(config, effectiveDuration);
      previewData[day] = blocks;
      totalBlocks += blocks;
    });

    setPreview({ blocksByDay: previewData, totalBlocks });
  };

  const calculateBlocksForDay = (config, duration) => {
    const start = timeToMinutes(config.startTime);
    const end = timeToMinutes(config.endTime);
    const effectiveBreak = parseInt(breakDuration) || 0;
    
    let currentTime = start;
    let blocks = 0;

    const lunchStart = hasLunchBreak ? timeToMinutes(lunchBreakStart) : null;
    const lunchEnd = hasLunchBreak ? timeToMinutes(lunchBreakEnd) : null;

    while (currentTime + duration <= end) {
      // Check lunch break
      if (lunchStart !== null && currentTime >= lunchStart && currentTime < lunchEnd) {
        currentTime = lunchEnd;
        continue;
      }

      // Check if slot would cross lunch break
      if (lunchStart !== null && currentTime < lunchStart && currentTime + duration > lunchStart) {
        currentTime = lunchEnd;
        continue;
      }

      blocks++;
      currentTime += duration + effectiveBreak;
    }

    return blocks;
  };

  const timeToMinutes = (timeStr) => {
    const [hours, minutes] = timeStr.split(':').map(Number);
    return hours * 60 + minutes;
  };

  const validateStep = () => {
    switch (currentStep) {
      case 1:
        return selectedDays.length > 0;
      case 2:
        return selectedDays.every(day => {
          const config = dayConfigs[day];
          return config && config.startTime && config.endTime && config.startTime < config.endTime;
        });
      case 3:
        const effectiveDuration = parseInt(slotDuration);
        return effectiveDuration > 0 && preview && preview.totalBlocks > 0;
      default:
        return false;
    }
  };

  const handleNext = () => {
    if (validateStep()) {
      setCurrentStep(prev => Math.min(prev + 1, 3));
      setError(null);
    } else {
      setError('Por favor completa todos los campos requeridos');
    }
  };

  const handlePrev = () => {
    setCurrentStep(prev => Math.max(prev - 1, 1));
    setError(null);
  };

  const handleSubmit = async () => {
    setLoading(true);
    setError(null);

    try {
      const effectiveDuration = parseInt(slotDuration);

      const pattern = {
        dayConfigs: selectedDays.map(day => ({
          weekday: day,
          startTime: dayConfigs[day].startTime,
          endTime: dayConfigs[day].endTime,
        })),
        slotDurationMinutes: effectiveDuration,
        breakBetweenSlotsMinutes: parseInt(breakDuration) || 0,
        lunchBreakStart: hasLunchBreak ? lunchBreakStart : null,
        lunchBreakEnd: hasLunchBreak ? lunchBreakEnd : null,
      };

      const response = await professionalManagementAPI.generateScheduleFromPattern(
        professionalId,
        companyId,
        pattern
      );

      if (response.appliedDirectly) {
        showToast(`${response.summary} — Los horarios se han aplicado directamente.`, 'success');
      } else {
        showToast(`${response.summary} — La solicitud ha sido enviada al profesional para su aprobación.`, 'success');
      }

      onSuccess(response.generatedBlocks);
      onClose();
    } catch (err) {
      logger.error('Error generating schedule from pattern', err);
      setError(err.message || 'Error al generar horarios desde el patrón');
    } finally {
      setLoading(false);
    }
  };

  if (!isOpen) return null;

  return (
    <div className="modal-overlay" onClick={onClose}>
      <div className="modal-content schedule-pattern-wizard" onClick={(e) => e.stopPropagation()}>
        {/* Header */}
        <div className="modal-header">
          <div>
            <h2 className="modal-title"> Asistente de Horarios</h2>
            <p className="modal-subtitle">{professionalName} - Paso {currentStep} de 3</p>
          </div>
          <button className="modal-close-btn" onClick={onClose} disabled={loading}>
            ×
          </button>
        </div>

        {/* Progress Bar */}
        <div className="wizard-progress">
          <div className={`progress-step ${currentStep >= 1 ? 'active' : ''}`}>
            <div className="step-number">1</div>
            <div className="step-label">Días</div>
          </div>
          <div className="progress-line"></div>
          <div className={`progress-step ${currentStep >= 2 ? 'active' : ''}`}>
            <div className="step-number">2</div>
            <div className="step-label">Horarios</div>
          </div>
          <div className="progress-line"></div>
          <div className={`progress-step ${currentStep >= 3 ? 'active' : ''}`}>
            <div className="step-number">3</div>
            <div className="step-label">Turnos</div>
          </div>
        </div>

        {/* Body */}
        <div className="modal-body">
          {error && (
            <div className="wizard-error">
              {error}
            </div>
          )}

          {/* PASO 1: Selección de días */}
          {currentStep === 1 && (
            <div className="wizard-step">
              <h3 className="step-title">¿Qué días trabaja el profesional?</h3>

              <div className="quick-selects">
                <span className="quick-label">Accesos rápidos:</span>
                <button className="quick-btn" onClick={() => handleQuickSelect('mon-fri')}>Lun-Vie</button>
                <button className="quick-btn" onClick={() => handleQuickSelect('mon-sat')}>Lun-Sáb</button>
                <button className="quick-btn" onClick={() => handleQuickSelect('all')}>Todos</button>
                <button className="quick-btn" onClick={() => handleQuickSelect('weekend')}>Fin de semana</button>
                <button className="quick-btn" onClick={() => handleQuickSelect('clear')}>Limpiar</button>
              </div>

              <div className="days-grid">
                {daysOfWeek.map(day => (
                  <button
                    key={day.value}
                    className={`day-button ${selectedDays.includes(day.value) ? 'selected' : ''}`}
                    onClick={() => handleDayToggle(day.value)}
                  >
                    <span className="day-label">{day.label}</span>
                    {selectedDays.includes(day.value) && <span className="check-icon"></span>}
                  </button>
                ))}
              </div>

              <div className="selection-summary">
                Seleccionados: <strong>{selectedDays.length} día{selectedDays.length !== 1 ? 's' : ''}</strong>
              </div>
            </div>
          )}

          {/* PASO 2: Configuración de horarios */}
          {currentStep === 2 && (
            <div className="wizard-step">
              <h3 className="step-title">Configurá el horario de trabajo para cada día</h3>

              <div className="uniform-toggle-section">
                <label className="uniform-toggle">
                  <input
                    type="checkbox"
                    checked={uniformSchedule}
                    onChange={(e) => {
                      setUniformSchedule(e.target.checked);
                      if (e.target.checked) {
                        // Aplicar horario uniforme a todos los días
                        const newConfigs = {};
                        selectedDays.forEach(day => {
                          newConfigs[day] = {
                            startTime: uniformStartTime,
                            endTime: uniformEndTime,
                          };
                        });
                        setDayConfigs(newConfigs);
                      }
                    }}
                  />
                  <span>Todos los días tienen el mismo horario</span>
                </label>
              </div>

              {uniformSchedule ? (
                <div className="uniform-schedule-config">
                  <div className="day-config-row">
                    <span className="day-name">Horario para todos los días</span>
                    <input
                      type="time"
                      value={uniformStartTime}
                      onChange={(e) => handleUniformTimeChange('startTime', e.target.value)}
                      className="time-input"
                    />
                    <span className="time-separator">a</span>
                    <input
                      type="time"
                      value={uniformEndTime}
                      onChange={(e) => handleUniformTimeChange('endTime', e.target.value)}
                      className="time-input"
                    />
                    <span className="config-check"></span>
                  </div>
                </div>
              ) : (
                <div className="day-configs">
                  {selectedDays.map(day => {
                    const dayInfo = daysOfWeek.find(d => d.value === day);
                    const config = dayConfigs[day] || { startTime: '09:00', endTime: '18:00' };
                    
                    return (
                      <div key={day} className="day-config-row">
                        <span className="day-name">{dayInfo.fullName}</span>
                        <input
                          type="time"
                          value={config.startTime}
                          onChange={(e) => handleTimeChange(day, 'startTime', e.target.value)}
                          className="time-input"
                        />
                        <span className="time-separator">a</span>
                        <input
                          type="time"
                          value={config.endTime}
                          onChange={(e) => handleTimeChange(day, 'endTime', e.target.value)}
                          className="time-input"
                        />
                        <span className="config-check"></span>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          )}

          {/* PASO 3: Duración y pausas */}
          {currentStep === 3 && (
            <div className="wizard-step">
              <h3 className="step-title">Configuración de turnos</h3>

              <div className="duration-break-container">
                <div className="duration-section">
                  <label className="section-label">Duración de cada turno (minutos):</label>
                  <input
                    type="number"
                    list="duration-options"
                    value={slotDuration}
                    onChange={(e) => {
                      const value = parseInt(e.target.value) || 0;
                      if (value >= 5 && value <= 360) {
                        setSlotDuration(value);
                      }
                    }}
                    min="5"
                    max="360"
                    step="5"
                    className="duration-input"
                    placeholder="60"
                  />
                  <datalist id="duration-options">
                    {durationOptions.map(minutes => (
                      <option key={minutes} value={minutes} />
                    ))}
                  </datalist>
                  {slotDuration === 60 && (
                    <span className="input-hint">Recomendado</span>
                  )}
                </div>

                <div className="break-section">
                  <label className="section-label">Descanso entre turnos (minutos):</label>
                  <input
                    type="number"
                    list="break-options"
                    value={breakDuration}
                    onChange={(e) => {
                      const value = parseInt(e.target.value) || 0;
                      if (value >= 0 && value <= 60) {
                        setBreakDuration(value);
                      }
                    }}
                    min="0"
                    max="60"
                    step="5"
                    className="break-input"
                    placeholder="0"
                  />
                  <datalist id="break-options">
                    {breakOptions.map(minutes => (
                      <option key={minutes} value={minutes} />
                    ))}
                  </datalist>
                </div>
              </div>

              <div className="lunch-section">
                <label className="lunch-checkbox">
                  <input
                    type="checkbox"
                    checked={hasLunchBreak}
                    onChange={(e) => setHasLunchBreak(e.target.checked)}
                  />
                  <span>Agregar pausa para almuerzo</span>
                </label>
                {hasLunchBreak && (
                  <div className="lunch-times">
                    <span>Desde</span>
                    <input
                      type="time"
                      value={lunchBreakStart}
                      onChange={(e) => setLunchBreakStart(e.target.value)}
                      className="time-input"
                    />
                    <span>hasta</span>
                    <input
                      type="time"
                      value={lunchBreakEnd}
                      onChange={(e) => setLunchBreakEnd(e.target.value)}
                      className="time-input"
                    />
                  </div>
                )}
              </div>

              {preview && preview.totalBlocks > 0 && (
                <div className="preview-section">
                  <h4 className="preview-title"> Vista previa</h4>
                  <div className="preview-summary">
                    <strong>Se generarán {preview.totalBlocks} bloques de horario:</strong>
                  </div>
                  <div className="preview-details">
                    {selectedDays.map(day => {
                      const dayInfo = daysOfWeek.find(d => d.value === day);
                      const blocks = preview.blocksByDay[day] || 0;
                      const config = dayConfigs[day];
                      return (
                        <div key={day} className="preview-day">
                          • <strong>{dayInfo.fullName}:</strong> {blocks} turno{blocks !== 1 ? 's' : ''} ({config.startTime}-{config.endTime})
                        </div>
                      );
                    })}
                  </div>
                </div>
              )}
            </div>
          )}
        </div>

        {/* Footer */}
        <div className="modal-footer">
          {currentStep > 1 && (
            <button 
              className="btn btn-secondary" 
              onClick={handlePrev}
              disabled={loading}
            >
              ← Atrás
            </button>
          )}
          {currentStep === 1 && (
            <button 
              className="btn btn-secondary" 
              onClick={onClose}
              disabled={loading}
            >
              Cancelar
            </button>
          )}
          <div style={{ flex: 1 }}></div>
          {currentStep < 3 ? (
            <button 
              className="btn btn-primary"
              onClick={handleNext}
              disabled={!validateStep() || loading}
            >
              Siguiente →
            </button>
          ) : (
            <button 
              className="btn btn-primary"
              onClick={handleSubmit}
              disabled={!validateStep() || loading}
            >
              {loading ? (
                <>
                  <span className="btn-spinner"></span>
                  Generando...
                </>
              ) : (
                ' Generar Horarios'
              )}
            </button>
          )}
        </div>
      </div>
    </div>
  );
};

export default SchedulePatternWizard;

