import React, { useState, useEffect, useCallback } from 'react';
import { 
  createScheduleSet, 
  updateScheduleSet, 
  previewScheduleSetCreation,
  formatScheduleSetForAPI 
} from '../../services/api/scheduleSetAPI';
import { holidayConfigAPI } from '../../services/api/holidayConfigAPI';
import logger from '../../utils/logger';
import './Modal.css';
import './ScheduleSetFormModal.css';

/**
 * Modal para crear o editar un Grupo de Horarios
 * Reutiliza la lógica del SchedulePatternWizard pero en un formato más compacto
 */
const ScheduleSetFormModal = ({ 
  isOpen, 
  onClose, 
  professionalId, 
  companyId,
  editingScheduleSet = null, // Si existe, estamos editando
  onSuccess 
}) => {
  const isEditing = !!editingScheduleSet;
  
  // Estado del formulario
  const [formData, setFormData] = useState({
    name: '',
    description: '',
    level: '',
    validFrom: new Date().toISOString().split('T')[0],
    validUntil: '',
    recurrenceType: 'WEEKLY',
    daysOfWeek: [1, 2, 3, 4, 5], // Lun-Vie por defecto
    slotDurationMinutes: 60,
    breakBetweenSlotsMinutes: 0,
    lunchBreakStart: '',
    lunchBreakEnd: '',
    allowNormalBooking: true,
    allowMembership: false,
    allowFixedClass: false,
    fixedClassMonthlyPrice: '',
    fixedClassCurrency: 'ARS',
    fixedClassPeriodStartMode: 'FROM_ENROLLMENT_DATE',
    fixedClassProratedLateJoin: false,
    fixedClassGracePeriodDays: '',
    fixedClassTrialEnabled: false,
    fixedClassMaxCapacity: 1,
  });

  // Configuración de horarios por día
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
  const [hasLunchBreak, setHasLunchBreak] = useState(false);
  
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [preview, setPreview] = useState(null);

  // ── preview feriados ─────────────────────────────────────────────────────
  const [holidayPreview, setHolidayPreview] = useState(null); // { count, holidays[], skipped }

  const computeHolidayPreview = useCallback(async () => {
    if (!companyId || !formData.validFrom || formData.daysOfWeek.length === 0) {
      setHolidayPreview(null);
      return;
    }
    try {
      const cfg = await holidayConfigAPI.getConfig(companyId);

      const from  = new Date(formData.validFrom + 'T00:00:00');
      const until = formData.validUntil ? new Date(formData.validUntil + 'T00:00:00') : null;

      // Recopilar años en el rango
      const fromYear  = from.getFullYear();
      const untilYear = until ? until.getFullYear() : fromYear + 1;
      const allHolidays = [];

      for (let y = fromYear; y <= untilYear; y++) {
        const res = await holidayConfigAPI.listHolidays(cfg.countryCode || 'AR', y);
        allHolidays.push(...(Array.isArray(res) ? res : []));
      }

      // Filtrar por rango y días seleccionados
      // daysOfWeek: 1=lunes … 7=domingo (igual que getDay pero rotado)
      const jsToCustom = { 0: 7, 1: 1, 2: 2, 3: 3, 4: 4, 5: 5, 6: 6 };
      const skipped = allHolidays.filter(h => {
        const d = new Date(h.date + 'T00:00:00');
        if (d < from) return false;
        if (until && d > until) return false;
        const customDay = jsToCustom[d.getDay()];
        const isExcluded = cfg.excludedDates?.includes(h.date);
        return formData.daysOfWeek.includes(customDay) && !isExcluded;
      });

      setHolidayPreview({ count: skipped.length, holidays: skipped.slice(0, 5), total: skipped.length });
    } catch {
      setHolidayPreview(null);
    }
  }, [companyId, formData.validFrom, formData.validUntil, formData.daysOfWeek]);

  useEffect(() => {
    const t = setTimeout(computeHolidayPreview, 600);
    return () => clearTimeout(t);
  }, [computeHolidayPreview]);

  const daysOfWeek = [
    { value: 1, label: 'LUN' },
    { value: 2, label: 'MAR' },
    { value: 3, label: 'MIÉ' },
    { value: 4, label: 'JUE' },
    { value: 5, label: 'VIE' },
    { value: 6, label: 'SÁB' },
    { value: 7, label: 'DOM' },
  ];

  // Cargar datos si estamos editando
  useEffect(() => {
    if (isEditing && editingScheduleSet) {
      setFormData({
        name: editingScheduleSet.name,
        description: editingScheduleSet.description || '',
        level: editingScheduleSet.level || '',
        validFrom: editingScheduleSet.validFrom,
        validUntil: editingScheduleSet.validUntil || '',
        recurrenceType: editingScheduleSet.recurrenceType || 'WEEKLY',
        daysOfWeek: editingScheduleSet.daysOfWeek || [],
        slotDurationMinutes: editingScheduleSet.slotDurationMinutes,
        breakBetweenSlotsMinutes: editingScheduleSet.breakBetweenSlotsMinutes || 0,
        lunchBreakStart: editingScheduleSet.lunchBreakStart || '',
        lunchBreakEnd: editingScheduleSet.lunchBreakEnd || '',
        allowNormalBooking: editingScheduleSet.allowNormalBooking !== false,
        allowMembership: !!editingScheduleSet.allowMembership,
        allowFixedClass: !!editingScheduleSet.allowFixedClass,
        fixedClassMonthlyPrice: editingScheduleSet.fixedClassMonthlyPrice ?? '',
        fixedClassCurrency: editingScheduleSet.fixedClassCurrency || 'ARS',
        fixedClassPeriodStartMode: editingScheduleSet.fixedClassPeriodStartMode || 'FROM_ENROLLMENT_DATE',
        fixedClassProratedLateJoin: !!editingScheduleSet.fixedClassProratedLateJoin,
        fixedClassGracePeriodDays: editingScheduleSet.fixedClassGracePeriodDays ?? '',
        fixedClassTrialEnabled: !!editingScheduleSet.fixedClassTrialEnabled,
        fixedClassMaxCapacity: editingScheduleSet.fixedClassMaxCapacity ?? 1,
      });

      if (editingScheduleSet.lunchBreakStart && editingScheduleSet.lunchBreakEnd) {
        setHasLunchBreak(true);
      }

      // Cargar dayConfigs desde scheduleBlocks de la API
      // scheduleBlocks: [{ weekday: "MONDAY", startTime: "09:00:00", endTime: "18:00:00" }]
      // El form espera: { [dayNumber]: { startTime: "HH:mm", endTime: "HH:mm" } }
      const WEEKDAY_TO_NUMBER = {
        MONDAY: 1, TUESDAY: 2, WEDNESDAY: 3, THURSDAY: 4,
        FRIDAY: 5, SATURDAY: 6, SUNDAY: 7,
      };
      const toHHMM = (t) => (t && typeof t === 'string' ? t.substring(0, 5) : t);

      const blocks = editingScheduleSet.scheduleBlocks;
      if (Array.isArray(blocks) && blocks.length > 0) {
        // Deduplicar: quedarse con la primera ocurrencia por weekday (todos los bloques
        // de un mismo día del set comparten el mismo rango horario)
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
          setDayConfigs(loadedConfigs);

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
          }
        }
      }
    }
  }, [isEditing, editingScheduleSet]);

  // Actualizar dayConfigs cuando cambia horario uniforme
  useEffect(() => {
    if (uniformSchedule) {
      const newConfigs = {};
      formData.daysOfWeek.forEach(day => {
        newConfigs[day] = { startTime: uniformStartTime, endTime: uniformEndTime };
      });
      setDayConfigs(newConfigs);
    }
  }, [uniformSchedule, uniformStartTime, uniformEndTime, formData.daysOfWeek]);

  const handleInputChange = (e) => {
    const { name, value } = e.target;
    setFormData(prev => ({ ...prev, [name]: value }));
  };

  const handleDayToggle = (day) => {
    setFormData(prev => ({
      ...prev,
      daysOfWeek: prev.daysOfWeek.includes(day)
        ? prev.daysOfWeek.filter(d => d !== day)
        : [...prev.daysOfWeek, day].sort()
    }));
  };

  const handleDayConfigChange = (day, field, value) => {
    setDayConfigs(prev => ({
      ...prev,
      [day]: { ...prev[day], [field]: value }
    }));
  };

  const handlePreview = async () => {
    try {
      setLoading(true);
      setError(null);

      // Construir payload
      const payload = {
        ...formData,
        lunchBreakStart: hasLunchBreak ? formData.lunchBreakStart : null,
        lunchBreakEnd: hasLunchBreak ? formData.lunchBreakEnd : null,
        dayConfigs: Object.entries(dayConfigs).map(([dayOfWeek, config]) => ({
          dayOfWeek: parseInt(dayOfWeek),
          startTime: config.startTime,
          endTime: config.endTime
        }))
      };

      const formattedPayload = formatScheduleSetForAPI(payload);
      const previewData = await previewScheduleSetCreation(professionalId, companyId, formattedPayload);
      setPreview(previewData);
    } catch (err) {
      setError(err.response?.data?.message || 'Error al generar vista previa');
      logger.error('Error preview', err);
    } finally {
      setLoading(false);
    }
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    
    if (formData.daysOfWeek.length === 0) {
      setError('Tenés que seleccionar al menos un día');
      return;
    }

    try {
      setLoading(true);
      setError(null);

      // Construir payload
      const payload = {
        ...formData,
        lunchBreakStart: hasLunchBreak ? formData.lunchBreakStart : null,
        lunchBreakEnd: hasLunchBreak ? formData.lunchBreakEnd : null,
        dayConfigs: Object.entries(dayConfigs).map(([dayOfWeek, config]) => ({
          dayOfWeek: parseInt(dayOfWeek),
          startTime: config.startTime,
          endTime: config.endTime
        }))
      };

      const formattedPayload = formatScheduleSetForAPI(payload);

      if (isEditing) {
        await updateScheduleSet(editingScheduleSet.id, professionalId, companyId, formattedPayload);
      } else {
        await createScheduleSet(professionalId, companyId, formattedPayload);
      }

      onSuccess?.();
      onClose();
    } catch (err) {
      setError(err.response?.data?.message || 'Error al guardar el grupo de horarios');
      logger.error('Error submit', err);
    } finally {
      setLoading(false);
    }
  };

  if (!isOpen) return null;

  return (
      <div className="modal-overlay" onClick={onClose}>
      <div className="modal-content large" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h2>{isEditing ? 'Editar' : 'Crear'} Grupo de Horarios</h2>
          <button className="close-button" onClick={onClose}>&times;</button>
        </div>

        <form onSubmit={handleSubmit} className="schedule-set-form">
          {/* Información Básica */}
          <section className="form-section">
            <h3> Información Básica</h3>
            <div className="form-grid">
              <div className="form-group">
                <label htmlFor="name">Nombre del Grupo *</label>
                <input
                  type="text"
                  id="name"
                  name="name"
                  value={formData.name}
                  onChange={handleInputChange}
                  placeholder="Ej: Horario de Verano 2025"
                  required
                />
              </div>
              <div className="form-group full-width">
                <label htmlFor="description">Descripción</label>
                <textarea
                  id="description"
                  name="description"
                  value={formData.description}
                  onChange={handleInputChange}
                  placeholder="Descripción opcional del grupo"
                  rows="2"
                />
              </div>
              {/* N-44: Level field */}
              <div className="form-group">
                <label htmlFor="level">Nivel</label>
                <select
                  id="level"
                  name="level"
                  value={formData.level || ''}
                  onChange={handleInputChange}
                >
                  <option value="">Sin nivel</option>
                  <option value="Principiante">Principiante</option>
                  <option value="Intermedio">Intermedio</option>
                  <option value="Avanzado">Avanzado</option>
                </select>
              </div>
            </div>
          </section>

          {/* Validez */}
          <section className="form-section">
            <h3> Período de Validez</h3>
            <div className="form-grid">
              <div className="form-group">
                <label htmlFor="validFrom">Desde *</label>
                <input
                  type="date"
                  id="validFrom"
                  name="validFrom"
                  value={formData.validFrom}
                  onChange={handleInputChange}
                  required
                />
              </div>
              <div className="form-group">
                <label htmlFor="validUntil">Hasta (opcional)</label>
                <input
                  type="date"
                  id="validUntil"
                  name="validUntil"
                  value={formData.validUntil}
                  onChange={handleInputChange}
                />
              </div>
            </div>
          </section>

          {/* Preview de feriados */}
          {holidayPreview && holidayPreview.count > 0 && (
            <section className="form-section">
              <div className="ssfm-holiday-banner">
                <div className="ssfm-holiday-banner__title">
                   {holidayPreview.count} feriado{holidayPreview.count !== 1 ? 's' : ''} serán omitidos en este período
                </div>
                <div className="ssfm-holiday-banner__list">
                  {holidayPreview.holidays.map(h => (
                    <span key={h.date} className="ssfm-holiday-tag">
                      {new Date(h.date + 'T00:00:00').toLocaleDateString('es-AR', { day: 'numeric', month: 'short' })} — {h.name}
                    </span>
                  ))}
                  {holidayPreview.total > 5 && (
                    <span className="ssfm-holiday-banner__more">
                      y {holidayPreview.total - 5} más…
                    </span>
                  )}
                </div>
                <div className="ssfm-holiday-banner__footer">
                  Podés cambiar esto en <strong>Configuración → Feriados</strong>.
                </div>
              </div>
            </section>
          )}

          {/* Días de la Semana */}
          <section className="form-section">
            <h3> Días de Trabajo</h3>
            <div className="days-selector">
              {daysOfWeek.map(day => (
                <button
                  key={day.value}
                  type="button"
                  className={`day-button ${formData.daysOfWeek.includes(day.value) ? 'selected' : ''}`}
                  onClick={() => handleDayToggle(day.value)}
                >
                  {day.label}
                </button>
              ))}
            </div>
          </section>

          {/* Modalidades de reserva */}
          <section className="form-section">
            <h3> Modalidades de reserva</h3>
            <div className="form-grid">
              <label className="checkbox-label">
                <input
                  type="checkbox"
                  checked={formData.allowNormalBooking}
                  onChange={(e) => setFormData(prev => ({ ...prev, allowNormalBooking: e.target.checked }))}
                />
                <span>Reserva normal (turnos sueltos)</span>
              </label>
              <label className="checkbox-label">
                <input
                  type="checkbox"
                  checked={formData.allowMembership}
                  onChange={(e) => setFormData(prev => ({ ...prev, allowMembership: e.target.checked }))}
                />
                <span>Membresía (créditos)</span>
              </label>
              <label className="checkbox-label">
                <input
                  type="checkbox"
                  checked={formData.allowFixedClass}
                  onChange={(e) => setFormData(prev => ({ ...prev, allowFixedClass: e.target.checked }))}
                />
                <span>Clase fija (mensual)</span>
              </label>
            </div>
            {formData.allowFixedClass && (
              <div className="form-grid ssfm-fixed-class-section">
                <div className="form-group">
                  <label htmlFor="fixedClassMonthlyPrice">Precio mensual</label>
                  <input
                    type="number"
                    id="fixedClassMonthlyPrice"
                    name="fixedClassMonthlyPrice"
                    min="0"
                    step="0.01"
                    value={formData.fixedClassMonthlyPrice}
                    onChange={handleInputChange}
                    placeholder="Ej: 15000"
                  />
                </div>
                <div className="form-group">
                  <label htmlFor="fixedClassCurrency">Moneda</label>
                  <select
                    id="fixedClassCurrency"
                    name="fixedClassCurrency"
                    value={formData.fixedClassCurrency}
                    onChange={handleInputChange}
                  >
                    <option value="ARS">ARS</option>
                    <option value="USD">USD</option>
                  </select>
                </div>
                <div className="form-group">
                  <label htmlFor="fixedClassPeriodStartMode">Inicio del período</label>
                  <select
                    id="fixedClassPeriodStartMode"
                    name="fixedClassPeriodStartMode"
                    value={formData.fixedClassPeriodStartMode}
                    onChange={handleInputChange}
                  >
                    <option value="FROM_ENROLLMENT_DATE">Desde fecha de inscripción</option>
                    <option value="FROM_FIRST_OF_MONTH">Desde día 1 del mes</option>
                  </select>
                </div>
                <div className="form-group">
                  <label htmlFor="fixedClassGracePeriodDays">Días de gracia (opcional)</label>
                  <input
                    type="number"
                    id="fixedClassGracePeriodDays"
                    name="fixedClassGracePeriodDays"
                    min="0"
                    value={formData.fixedClassGracePeriodDays}
                    onChange={handleInputChange}
                    placeholder="0"
                  />
                </div>
                <label className="checkbox-label full-width">
                  <input
                    type="checkbox"
                    checked={formData.fixedClassProratedLateJoin}
                    onChange={(e) => setFormData(prev => ({ ...prev, fixedClassProratedLateJoin: e.target.checked }))}
                  />
                  <span>Prorratear si se inscribe a mitad de mes</span>
                </label>
                <label className="checkbox-label full-width">
                  <input
                    type="checkbox"
                    checked={formData.fixedClassTrialEnabled}
                    onChange={(e) => setFormData(prev => ({ ...prev, fixedClassTrialEnabled: e.target.checked }))}
                  />
                  <span>Permitir clase de prueba</span>
                </label>

                <div className="form-row">
                  <label className="field-label">Capacidad por sesión</label>
                  <input
                    type="number"
                    min={1}
                    max={100}
                    value={formData.fixedClassMaxCapacity}
                    onChange={(e) => setFormData(prev => ({ ...prev, fixedClassMaxCapacity: Math.max(1, Number(e.target.value) || 1) }))}
                    className="ssfm-capacity-input"
                  />
                  <span className="field-hint ssfm-capacity-hint">
                    {formData.fixedClassMaxCapacity === 1 ? 'Individual' : `Grupal (${formData.fixedClassMaxCapacity} lugares)`}
                  </span>
                </div>
              </div>
            )}
          </section>

          {/* Configuración de Horarios */}
          <section className="form-section">
            <h3> Horarios por Día</h3>
            
            <div className="uniform-toggle">
              <label>
                <input
                  type="checkbox"
                  checked={uniformSchedule}
                  onChange={(e) => setUniformSchedule(e.target.checked)}
                />
                <span>Usar el mismo horario para todos los días</span>
              </label>
            </div>

            {uniformSchedule ? (
              <div className="form-grid">
                <div className="form-group">
                  <label>Hora de Inicio</label>
                  <input
                    type="time"
                    value={uniformStartTime}
                    onChange={(e) => setUniformStartTime(e.target.value)}
                  />
                </div>
                <div className="form-group">
                  <label>Hora de Fin</label>
                  <input
                    type="time"
                    value={uniformEndTime}
                    onChange={(e) => setUniformEndTime(e.target.value)}
                  />
                </div>
              </div>
            ) : (
              <div className="day-configs">
                {formData.daysOfWeek.map(day => {
                  const dayInfo = daysOfWeek.find(d => d.value === day);
                  return (
                    <div key={day} className="day-config-row">
                      <span className="day-label">{dayInfo.label}</span>
                      <input
                        type="time"
                        value={dayConfigs[day]?.startTime || '09:00'}
                        onChange={(e) => handleDayConfigChange(day, 'startTime', e.target.value)}
                      />
                      <span>a</span>
                      <input
                        type="time"
                        value={dayConfigs[day]?.endTime || '18:00'}
                        onChange={(e) => handleDayConfigChange(day, 'endTime', e.target.value)}
                      />
                    </div>
                  );
                })}
              </div>
            )}
          </section>

          {/* Configuración de Turnos */}
          <section className="form-section">
            <h3> Configuración de Turnos</h3>
            <div className="form-grid">
              <div className="form-group">
                <label htmlFor="slotDurationMinutes">Duración del Turno (min) *</label>
                <select
                  id="slotDurationMinutes"
                  name="slotDurationMinutes"
                  value={formData.slotDurationMinutes}
                  onChange={handleInputChange}
                  required
                >
                  {[15, 30, 45, 60, 90, 120].map(min => (
                    <option key={min} value={min}>{min} minutos</option>
                  ))}
                </select>
              </div>
              <div className="form-group">
                <label htmlFor="breakBetweenSlotsMinutes">Descanso entre Turnos (min)</label>
                <select
                  id="breakBetweenSlotsMinutes"
                  name="breakBetweenSlotsMinutes"
                  value={formData.breakBetweenSlotsMinutes}
                  onChange={handleInputChange}
                >
                  {[0, 5, 10, 15, 30].map(min => (
                    <option key={min} value={min}>{min} minutos</option>
                  ))}
                </select>
              </div>
            </div>

            {/* Lunch Break */}
            <div className="uniform-toggle">
              <label>
                <input
                  type="checkbox"
                  checked={hasLunchBreak}
                  onChange={(e) => setHasLunchBreak(e.target.checked)}
                />
                <span>Agregar pausa para almuerzo</span>
              </label>
            </div>

            {hasLunchBreak && (
              <div className="form-grid">
                <div className="form-group">
                  <label htmlFor="lunchBreakStart">Inicio de Almuerzo</label>
                  <input
                    type="time"
                    id="lunchBreakStart"
                    name="lunchBreakStart"
                    value={formData.lunchBreakStart}
                    onChange={handleInputChange}
                  />
                </div>
                <div className="form-group">
                  <label htmlFor="lunchBreakEnd">Fin de Almuerzo</label>
                  <input
                    type="time"
                    id="lunchBreakEnd"
                    name="lunchBreakEnd"
                    value={formData.lunchBreakEnd}
                    onChange={handleInputChange}
                  />
                </div>
              </div>
            )}
          </section>

          {/* Preview */}
          {preview && (
            <section className="form-section preview-section">
              <h3> Vista Previa</h3>
              <div className="preview-stats">
                <p><strong>Total de horarios:</strong> {preview.totalSchedules}</p>
                <p><strong>Semanas generadas:</strong> {preview.weeksGenerated || 'N/A'}</p>
              </div>
            </section>
          )}

          {/* Error */}
          {error && (
            <div className="error-message">
               {error}
            </div>
          )}

          {/* Actions */}
          <div className="modal-actions">
            <button 
              type="button" 
              className="btn-secondary"
              onClick={handlePreview}
              disabled={loading}
            >
               Vista Previa
            </button>
            <button type="button" className="btn-secondary" onClick={onClose}>
              Cancelar
            </button>
            <button type="submit" className="btn-primary" disabled={loading}>
              {loading ? 'Guardando...' : (isEditing ? 'Actualizar' : 'Crear')}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};

export default ScheduleSetFormModal;

