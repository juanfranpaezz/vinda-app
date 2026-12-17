import React, { useState, useEffect, useCallback } from 'react';
import { dynamicSlotsAPI } from '../../services/api/dynamicSlotsAPI';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import ErrorMessage from '../ui/ErrorMessage';
import logger from '../../utils/logger';
import { Clock, Plus, Trash2, ChevronDown, ChevronRight, Calendar } from 'lucide-react';
import './ServiceScheduleMatrix.css';

/**
 * ServiceScheduleMatrix — configuración granular de horarios por servicio.
 *
 * Mostrado dentro del ProfessionalProfileModal cuando el profesional tiene
 * dynamic slots activados. Permite al owner configurar, por cada servicio,
 * en qué días y en qué rangos horarios está disponible ese servicio específico.
 *
 * Caso Laura: 3 servicios con horarios completamente distintos por día.
 *
 * Estados cubiertos:
 * - Loading (fetch inicial)
 * - Error (con retry)
 * - Empty (no hay servicios con dynamic slots)
 * - Happy (servicios con reglas configurables)
 *
 * R-46: el componente no abre otro modal — inline dentro del ProfessionalProfileModal.
 * Responsivo 375px (checklist R-52 ítem 7).
 */
const WEEKDAYS = [
  { value: 'MONDAY',    label: 'Lunes' },
  { value: 'TUESDAY',   label: 'Martes' },
  { value: 'WEDNESDAY', label: 'Miércoles' },
  { value: 'THURSDAY',  label: 'Jueves' },
  { value: 'FRIDAY',    label: 'Viernes' },
  { value: 'SATURDAY',  label: 'Sábado' },
  { value: 'SUNDAY',    label: 'Domingo' },
];

/**
 * Formatea un rango horario para mostrar al usuario.
 * Si ambos tiempos son null → "Todo el día".
 */
const formatTimeRange = (startTime, endTime) => {
  if (!startTime && !endTime) return 'Todo el día';
  return `${startTime || '?'} – ${endTime || '?'}`;
};

/**
 * Valida que startTime < endTime (ambos non-null).
 * Retorna mensaje de error o null si válido.
 */
const validateRange = (startTime, endTime) => {
  if (!startTime && !endTime) return null; // "todo el día" es válido
  if (!startTime || !endTime) return 'Completá el horario de inicio y fin';
  if (startTime >= endTime) return 'El horario de fin debe ser posterior al de inicio';
  return null;
};

const ServiceScheduleMatrix = ({ professionalId, companyId, onSaved }) => {
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [data, setData] = useState(null);
  const [expandedServices, setExpandedServices] = useState({});
  const [editMode, setEditMode] = useState(false);
  const [editData, setEditData] = useState(null);
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState(null);
  const [validationErrors, setValidationErrors] = useState({});

  const loadRules = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const result = await dynamicSlotsAPI.getScheduleRules(professionalId);
      setData(result);
      // Auto-expand first service if only one
      if (result?.services?.length === 1) {
        setExpandedServices({ [result.services[0].professionalServiceId]: true });
      }
    } catch (err) {
      logger.error('Error loading schedule rules', err);
      setError('No pudimos cargar la configuración de horarios. Intentá de nuevo.');
    } finally {
      setLoading(false);
    }
  }, [professionalId]);

  useEffect(() => {
    if (professionalId) {
      loadRules();
    }
  }, [professionalId, loadRules]);

  const toggleService = (psId) => {
    setExpandedServices(prev => ({ ...prev, [psId]: !prev[psId] }));
  };

  const startEdit = () => {
    // Deep copy data for editing
    setEditData(JSON.parse(JSON.stringify(data)));
    setValidationErrors({});
    setSaveError(null);
    setEditMode(true);
    // Expand all services in edit mode
    const allExpanded = {};
    data?.services?.forEach(s => { allExpanded[s.professionalServiceId] = true; });
    setExpandedServices(allExpanded);
  };

  const cancelEdit = () => {
    setEditMode(false);
    setEditData(null);
    setValidationErrors({});
    setSaveError(null);
  };

  const addRule = (psId) => {
    setEditData(prev => ({
      ...prev,
      services: prev.services.map(s =>
        s.professionalServiceId === psId
          ? {
              ...s,
              scheduleRules: [
                ...s.scheduleRules,
                {
                  id: null,
                  weekday: 'MONDAY',
                  startTime: '09:00',
                  endTime: '18:00',
                  isActive: true,
                  _tempId: Date.now(), // client-only key for React lists
                },
              ],
            }
          : s
      ),
    }));
  };

  const removeRule = (psId, ruleIdx) => {
    setEditData(prev => ({
      ...prev,
      services: prev.services.map(s =>
        s.professionalServiceId === psId
          ? { ...s, scheduleRules: s.scheduleRules.filter((_, i) => i !== ruleIdx) }
          : s
      ),
    }));
  };

  const updateRule = (psId, ruleIdx, field, value) => {
    setEditData(prev => ({
      ...prev,
      services: prev.services.map(s =>
        s.professionalServiceId === psId
          ? {
              ...s,
              scheduleRules: s.scheduleRules.map((r, i) =>
                i === ruleIdx ? { ...r, [field]: value } : r
              ),
            }
          : s
      ),
    }));
  };

  const validateAll = () => {
    const errors = {};
    editData?.services?.forEach(s => {
      s.scheduleRules.forEach((rule, idx) => {
        const err = validateRange(rule.startTime, rule.endTime);
        if (err) {
          errors[`${s.professionalServiceId}-${idx}`] = err;
        }
      });
    });
    setValidationErrors(errors);
    return Object.keys(errors).length === 0;
  };

  const saveRules = async () => {
    if (!validateAll()) return;

    setSaving(true);
    setSaveError(null);
    try {
      // Bug SD-3 fix 2026-05-28: el payload PUT /schedule-rules debe preservar
      // slotDurationOverrideMinutes existente. Antes lo omitíamos → backend recibía
      // undefined → JSON null → persistía null → al re-fetchear el override se perdía
      // (fallback a Service.durationMinutes). El UI actual de ServiceScheduleMatrix no
      // edita ese override (decisión Q1=A 2026-05-26 movió la configuración al modal de
      // sala), pero MIENTRAS este componente exista NO debe destruir overrides
      // configurados por otros flujos.
      // Forward-compat: si en el futuro este componente edita el override, basta
      // con que rule.slotDurationOverrideMinutes refleje el valor editado.
      const payload = {
        services: editData.services.map(s => ({
          professionalServiceId: s.professionalServiceId,
          scheduleRules: s.scheduleRules.map(r => ({
            id: r.id || null,
            weekday: r.weekday,
            startTime: r.startTime || null,
            endTime: r.endTime || null,
            isActive: true,
            // null = fallback Service.durationMinutes (backward compat). Preservar
            // valor existente; convertir `undefined` a `null` explícito para que
            // Jackson lo deserialice como null en lugar de skip-field.
            slotDurationOverrideMinutes:
              r.slotDurationOverrideMinutes != null ? r.slotDurationOverrideMinutes : null,
          })),
        })),
      };

      const result = await dynamicSlotsAPI.saveScheduleRules(professionalId, payload);
      setData(result);
      setEditMode(false);
      setEditData(null);
      if (onSaved) onSaved();
    } catch (err) {
      logger.error('Error saving schedule rules', err);
      const msg = err?.response?.data?.message || err?.message || 'Error al guardar';
      setSaveError(msg);
    } finally {
      setSaving(false);
    }
  };

  // ── Render states ─────────────────────────────────────────────────────────

  if (loading) {
    return (
      <div className="ssm-loading">
        <LoadingSpinnerBlock size="sm" minHeight="80px" />
      </div>
    );
  }

  if (error) {
    return (
      <ErrorMessage
        message={error}
        onRetry={loadRules}
      />
    );
  }

  if (!data?.services?.length) {
    return (
      <div className="ssm-empty">
        <Calendar size={20} className="ssm-empty__icon" />
        <p className="ssm-empty__title">Sin servicios configurados</p>
        <p className="ssm-empty__desc">
          Este profesional no tiene servicios activos para configurar horarios granulares.
        </p>
      </div>
    );
  }

  const displayData = editMode ? editData : data;

  return (
    <div className="ssm">
      {/* Header con acción Editar */}
      <div className="ssm__header">
        <span className="ssm__subtitle">Horario por servicio</span>
        {!editMode && (
          <button className="ssm__edit-btn" onClick={startEdit} type="button">
            Editar
          </button>
        )}
      </div>

      {/* Lista de servicios */}
      <div className="ssm__services">
        {displayData?.services?.map(service => {
          const isExpanded = !!expandedServices[service.professionalServiceId];
          const hasRules = service.scheduleRules?.length > 0;

          return (
            <div
              key={service.professionalServiceId}
              className={`ssm__service ${isExpanded ? 'ssm__service--expanded' : ''}`}
            >
              {/* Acordeón header */}
              <button
                className="ssm__service-header"
                onClick={() => toggleService(service.professionalServiceId)}
                type="button"
                aria-expanded={isExpanded}
              >
                <div className="ssm__service-info">
                  <span className="ssm__service-name">{service.serviceName}</span>
                  <span className="ssm__service-duration">{service.serviceDurationMinutes} min</span>
                </div>
                <div className="ssm__service-meta">
                  {!editMode && (
                    <span className="ssm__rule-count">
                      {hasRules
                        ? `${service.scheduleRules.length} regla${service.scheduleRules.length !== 1 ? 's' : ''}`
                        : 'Sin restricciones'}
                    </span>
                  )}
                  {isExpanded
                    ? <ChevronDown size={16} className="ssm__chevron" />
                    : <ChevronRight size={16} className="ssm__chevron" />}
                </div>
              </button>

              {/* Contenido acordeón */}
              {isExpanded && (
                <div className="ssm__service-body">
                  {service.scheduleRules?.length === 0 && !editMode && (
                    <p className="ssm__no-rules">
                      Sin restricciones — disponible en todo el horario del profesional.
                    </p>
                  )}

                  {service.scheduleRules?.map((rule, ruleIdx) => {
                    const ruleKey = `${service.professionalServiceId}-${ruleIdx}`;
                    const ruleError = validationErrors[ruleKey];

                    return (
                      <div
                        key={rule._tempId ?? rule.id ?? ruleKey}
                        className={`ssm__rule ${ruleError ? 'ssm__rule--error' : ''}`}
                      >
                        {editMode ? (
                          /* Modo edición: controles inline */
                          <div className="ssm__rule-edit">
                            {/* Día de la semana */}
                            <select
                              className="ssm__select"
                              value={rule.weekday}
                              onChange={e => updateRule(service.professionalServiceId, ruleIdx, 'weekday', e.target.value)}
                              aria-label="Día de la semana"
                            >
                              {WEEKDAYS.map(d => (
                                <option key={d.value} value={d.value}>{d.label}</option>
                              ))}
                            </select>

                            {/* Hora inicio */}
                            <input
                              type="time"
                              className="ssm__time-input"
                              value={rule.startTime || ''}
                              onChange={e => updateRule(service.professionalServiceId, ruleIdx, 'startTime', e.target.value || null)}
                              aria-label="Hora de inicio"
                            />

                            <span className="ssm__time-sep">–</span>

                            {/* Hora fin */}
                            <input
                              type="time"
                              className="ssm__time-input"
                              value={rule.endTime || ''}
                              onChange={e => updateRule(service.professionalServiceId, ruleIdx, 'endTime', e.target.value || null)}
                              aria-label="Hora de fin"
                            />

                            {/* Eliminar regla */}
                            <button
                              className="ssm__remove-rule-btn"
                              onClick={() => removeRule(service.professionalServiceId, ruleIdx)}
                              type="button"
                              aria-label="Eliminar regla"
                            >
                              <Trash2 size={14} />
                            </button>

                            {ruleError && (
                              <p className="ssm__rule-error">{ruleError}</p>
                            )}
                          </div>
                        ) : (
                          /* Modo visualización */
                          <div className="ssm__rule-view">
                            <Clock size={12} className="ssm__rule-icon" />
                            <span className="ssm__rule-day">
                              {WEEKDAYS.find(d => d.value === rule.weekday)?.label ?? rule.weekday}
                            </span>
                            <span className="ssm__rule-time">
                              {formatTimeRange(rule.startTime, rule.endTime)}
                            </span>
                          </div>
                        )}
                      </div>
                    );
                  })}

                  {/* Botón agregar regla (solo en edit mode) */}
                  {editMode && (
                    <button
                      className="ssm__add-rule-btn"
                      onClick={() => addRule(service.professionalServiceId)}
                      type="button"
                    >
                      <Plus size={14} /> Agregar horario
                    </button>
                  )}
                </div>
              )}
            </div>
          );
        })}
      </div>

      {/* Footer de edición */}
      {editMode && (
        <div className="ssm__footer">
          {saveError && (
            <p className="ssm__save-error">{saveError}</p>
          )}
          <div className="ssm__footer-actions">
            <button
              className="ssm__cancel-btn"
              onClick={cancelEdit}
              type="button"
              disabled={saving}
            >
              Cancelar
            </button>
            <button
              className="ssm__save-btn"
              onClick={saveRules}
              type="button"
              disabled={saving}
            >
              {saving ? 'Guardando...' : 'Guardar cambios'}
            </button>
          </div>
        </div>
      )}
    </div>
  );
};

export default ServiceScheduleMatrix;
