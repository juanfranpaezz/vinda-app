import React, { useMemo } from 'react';
import './roomSchedule.css';
import AutocompleteSelect from '../AutocompleteSelect';
import CapacitySelector from './CapacitySelector';
import ConflictWarningModal from './ConflictWarningModal';
import {
  generateDurationOptions,
  generateTimeOptions,
  getWeekdayNameShort,
  WEEKDAYS_ORDERED,
} from './roomScheduleUtils';
import { formatLocalDate, createLocalDate } from '../../../utils/weekdayUtils';
import { showToast } from '../../../utils/showToast';

/**
 * Left-column form for the "Agregar Horarios" tab.
 * All state lives in the parent (RoomScheduleModal) — only receives props + callbacks.
 *
 * Dynamic Slots mode (Q1=A, Q2=A):
 * - isDynamicMode OFF (default) → classic single-service multi-professional form.
 * - isDynamicMode ON → checkboxes per service with per-service duration input,
 *   single-select forced for professionals (Q1=A literal: "un único profesional").
 *
 * [UX-LOCK] isDynamicMode default OFF — Q2=A vote 2026-05-26. Most owners don't need
 * dynamic slots; Laura activates with 1 click. Do not change default without CEO OK.
 */
const AddScheduleForm = ({
  // Service
  availableServices,
  selectedService,
  onServiceChange,
  // Dynamic mode (Q1=A toggle)
  isDynamicMode,
  onDynamicModeChange,
  selectedServices,          // array of { serviceId, slotDurationOverrideMinutes }
  onServiceToggle,           // (serviceId) => void
  onServiceDurationChange,   // (serviceId, minutes) => void
  // Duration / breaks
  slotDurationMinutes,
  onSlotDurationChange,
  hasBreaks,
  onHasBreaksChange,
  breakDurationMinutes,
  onBreakDurationChange,
  // Capacity
  capacity,
  onCapacityChange,
  roomCapacity,
  // Schedule blocks
  scheduleBlocks,
  globalStartTime,
  onGlobalStartTimeChange,
  globalEndTime,
  onGlobalEndTimeChange,
  onDayToggle,
  getDayBlocks,
  // Validity range
  validFrom,
  onValidFromChange,
  validUntil,
  onValidUntilChange,
  // Professionals
  availableProfessionals,
  selectedProfessionals,
  onAddProfessional,
  onRemoveProfessional,
  professionalServices,
  // Actions
  submitting,
  onPreview,
  onSave,
  // Conflicts
  showConflictWarning,
  conflicts,
  hasBlockingConflicts,
  appointmentsToDelete,
  onCancelConflict,
  onConfirmOverwrite,
}) => {
  // ── Derived: time range validation ────────────────────────────────────────
  const timeRangeError = useMemo(() => {
    if (!globalStartTime || !globalEndTime) return null;
    const [startH, startM] = globalStartTime.split(':').map(Number);
    const [endH, endM] = globalEndTime.split(':').map(Number);
    if (endH * 60 + endM <= startH * 60 + startM) {
      return ' El horario de finalización debe ser posterior al de inicio';
    }
    return null;
  }, [globalStartTime, globalEndTime]);

  // ── Derived: schedule warning (last slot doesn't reach end time) ─────────
  // Only relevant in classic mode (single slotDurationMinutes).
  const scheduleWarning = useMemo(() => {
    if (isDynamicMode) return null; // each service has its own duration; no global warning
    if (!globalStartTime || !globalEndTime) return null;
    const [startH, startM] = globalStartTime.split(':').map(Number);
    const [endH, endM] = globalEndTime.split(':').map(Number);
    const startMinutes = startH * 60 + startM;
    const endMinutes = endH * 60 + endM;
    let currentTime = startMinutes;
    let lastTurnEnd = startMinutes;

    while (currentTime + slotDurationMinutes <= endMinutes) {
      currentTime += slotDurationMinutes;
      lastTurnEnd = currentTime;
      if (hasBreaks && currentTime + breakDurationMinutes + slotDurationMinutes <= endMinutes) {
        currentTime += breakDurationMinutes;
      } else if (hasBreaks) {
        break;
      }
    }

    if (lastTurnEnd !== endMinutes) {
      const diff = endMinutes - lastTurnEnd;
      const h = Math.floor(lastTurnEnd / 60);
      const m = lastTurnEnd % 60;
      const actualEnd = `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
      return { actualEnd, configuredEnd: globalEndTime, difference: Math.abs(diff) };
    }
    return null;
  }, [isDynamicMode, globalStartTime, globalEndTime, slotDurationMinutes, hasBreaks, breakDurationMinutes]);

  // ── Helpers ────────────────────────────────────────────────────────────────
  const setVigenciaRapida = (months) => {
    const startDate = validFrom ? createLocalDate(validFrom) : new Date();
    const futureDate = new Date(startDate);
    futureDate.setMonth(futureDate.getMonth() + months);
    onValidUntilChange(formatLocalDate(futureDate));
  };

  const professionalHasService = (professionalId) => {
    if (!selectedService || !professionalServices[professionalId]) return false;
    return professionalServices[professionalId].includes(selectedService.id);
  };

  // Dynamic mode: check if professional can do a specific service
  const professionalCanDoService = (professionalId, serviceId) => {
    if (!professionalServices[professionalId]) return false;
    return professionalServices[professionalId].includes(serviceId);
  };

  // Dynamic mode: the single selected professional
  const selectedProfessional = selectedProfessionals[0] || null;

  const activeBlocksCount = scheduleBlocks.filter(b => b.isActive).length;

  // Dynamic mode: any service checked
  const anyServiceChecked = selectedServices && selectedServices.length > 0;

  // ── Dynamic mode: validate submit readiness ───────────────────────────────
  const canSave = validFrom && activeBlocksCount > 0 && !submitting;
  const dynamicCanSave = canSave && anyServiceChecked && selectedProfessional;

  return (
    <div className="tab-content">
      <h3>Configurar Nuevo Horario</h3>

      {/* ── Dynamic Slots Toggle (Q1=A, Q2=A) ─────────────────────────────── */}
      <div className="asf-dynamic-toggle-section">
        <div className="asf-dynamic-toggle-row">
          <label className="asf-dynamic-toggle-label" htmlFor="asf-dynamic-toggle">
            <span className="asf-dynamic-toggle-title">
              Slots dinámicos
              {isDynamicMode && <span className="asf-dynamic-badge" style={{ marginLeft: '0.5rem' }}>ACTIVO</span>}
            </span>
            <span className="asf-dynamic-toggle-desc">
              {isDynamicMode
                ? 'Cada servicio tiene su propia duración de turno'
                : 'Configurá distintos servicios con duración propia'}
            </span>
          </label>
          {/* [UX-LOCK] Toggle switch default OFF — Q2=A 2026-05-26. */}
          <label className="asf-toggle-switch">
            <input
              id="asf-dynamic-toggle"
              type="checkbox"
              checked={isDynamicMode}
              onChange={(e) => onDynamicModeChange(e.target.checked)}
              aria-label="Activar slots dinámicos"
            />
            <span className="asf-toggle-slider" />
          </label>
        </div>
      </div>

      {/* ── CLASSIC MODE: single service select ───────────────────────────── */}
      {!isDynamicMode && (
        <>
          <div className="form-section">
            <label className="form-label">Tipo de Servicio *</label>
            <select
              value={selectedService?.id || ''}
              onChange={(e) => onServiceChange(e.target.value)}
              className="form-select ssf-select"
            >
              <option value="">Seleccionar servicio...</option>
              {availableServices.map(service => (
                <option key={service.id} value={service.id}>
                  {service.name} ({service.durationMinutes} min - Cap: {service.maxCapacity})
                </option>
              ))}
            </select>
            <small className="ssf-select-hint">
              La duración y capacidad se cargarán automáticamente
            </small>
          </div>

          {/* Duración — solo en modo clásico, en dinámico hay 1 por servicio */}
          <div className="form-section">
            <label className="form-label">Duración de cada turno</label>
            <AutocompleteSelect
              value={slotDurationMinutes}
              onChange={onSlotDurationChange}
              options={generateDurationOptions().map(o => o.value)}
              formatOption={(val) => `${val} min`}
              placeholder="Ej: 45"
            />
          </div>
        </>
      )}

      {/* ── DYNAMIC MODE: multi-select checkboxes per service ─────────────── */}
      {isDynamicMode && (
        <div className="form-section">
          <label className="form-label">Servicios *</label>
          <small className="ssf-select-hint" style={{ marginBottom: '0.5rem', display: 'block' }}>
            Tildá los servicios que se realizan en este horario. Cada uno tiene su duración propia.
          </small>

          {/* Empty state when no services available */}
          {availableServices.length === 0 ? (
            <div className="asf-services-empty">
              No hay servicios disponibles para esta sala
            </div>
          ) : (
            <div className="asf-services-list">
              {availableServices.map(service => {
                // If a professional is selected, check capability
                const canDo = !selectedProfessional || professionalCanDoService(selectedProfessional.id, service.id);
                const isChecked = selectedServices.some(s => s.serviceId === service.id);
                // R-46 (H11 fix 2026-05-29): NaN guard. `?? service.durationMinutes` falls back
                // to undefined when the service entity arrived without a durationMinutes value,
                // and React then renders `<input value={undefined}>` which warns about NaN. We
                // chain a final 45 fallback to mirror the default in handleServiceToggle.
                const rawOverride = selectedServices.find(s => s.serviceId === service.id)?.slotDurationOverrideMinutes;
                const override = Number.isFinite(rawOverride) && rawOverride > 0
                  ? rawOverride
                  : (Number.isFinite(service.durationMinutes) && service.durationMinutes > 0
                      ? service.durationMinutes
                      : 45);

                return (
                  <div
                    key={service.id}
                    className={`asf-service-item ${isChecked ? 'asf-service-item--checked' : ''} ${!canDo ? 'asf-service-item--disabled' : ''}`}
                  >
                    {/* Checkbox */}
                    <input
                      type="checkbox"
                      className="asf-service-checkbox"
                      id={`asf-svc-${service.id}`}
                      checked={isChecked}
                      disabled={!canDo}
                      onChange={() => canDo && onServiceToggle(service.id)}
                      aria-disabled={!canDo}
                      aria-label={`Servicio ${service.name}${!canDo ? ' — el profesional no puede realizarlo' : ''}`}
                    />
                    <label
                      htmlFor={`asf-svc-${service.id}`}
                      className="asf-service-name"
                      style={{ cursor: canDo ? 'pointer' : 'not-allowed' }}
                    >
                      {service.name}
                    </label>

                    {/* Duration input — visible only when checked */}
                    {isChecked && (
                      <>
                        <input
                          type="number"
                          className="asf-service-duration-input"
                          value={override}
                          min={5}
                          max={480}
                          step={5}
                          onChange={(e) => onServiceDurationChange(service.id, parseInt(e.target.value) || service.durationMinutes)}
                          aria-label={`Duración en minutos para ${service.name}`}
                        />
                        <span className="asf-service-duration-unit">min</span>
                      </>
                    )}

                    {/* Tooltip for disabled services (professional can't do it) */}
                    {!canDo && (
                      <span className="asf-service-disabled-tooltip" role="note">
                        {/* R-46: tooltip text matches Q1=A literal — "profesional capaz de realizar todos esos servicios" */}
                        {selectedProfessional
                          ? `${selectedProfessional.name} no puede realizar este servicio. Asignáselo desde el panel de equipo.`
                          : 'Seleccioná un profesional primero'}
                      </span>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </div>
      )}

      {/* ── Descansos (classic mode only — dynamic has per-service duration) */}
      {!isDynamicMode && (
        <div className="form-section">
          <label className="form-label checkbox-inline">
            <input
              type="checkbox"
              checked={hasBreaks}
              onChange={(e) => onHasBreaksChange(e.target.checked)}
            />
            <span>¿Incluir descansos?</span>
          </label>
          {hasBreaks && (
            <div className="asf-mt">
              <AutocompleteSelect
                value={breakDurationMinutes}
                onChange={onBreakDurationChange}
                options={generateDurationOptions().filter(opt => opt.value <= 60).map(o => o.value)}
                formatOption={(val) => `${val} min`}
                placeholder="Ej: 15"
              />
            </div>
          )}
        </div>
      )}

      {/* Capacidad — classic mode only (dynamic: 1 slot per service, capacity handled per-service) */}
      {!isDynamicMode && (
        <CapacitySelector
          capacity={capacity}
          onChange={onCapacityChange}
          roomCapacity={roomCapacity}
        />
      )}

      {/* ── Horario global (compartido en ambos modos) ────────────────────── */}
      <div className="form-section">
        <label className="form-label">
          Horario de trabajo
          {isDynamicMode && (
            <span style={{ fontWeight: 400, fontSize: '0.8rem', color: 'var(--color-text-secondary)', marginLeft: '0.5rem' }}>
              (compartido para todos los servicios)
            </span>
          )}
        </label>
        <div className="time-range-inputs">
          <div className="time-select-group">
            <label>Desde</label>
            <AutocompleteSelect
              value={globalStartTime}
              onChange={onGlobalStartTimeChange}
              options={generateTimeOptions().map(o => o.value)}
              formatOption={(val) => val}
              placeholder="Ej: 09:00"
            />
          </div>
          <span className="arrow">→</span>
          <div className="time-select-group">
            <label>Hasta</label>
            <AutocompleteSelect
              value={globalEndTime}
              onChange={onGlobalEndTimeChange}
              options={generateTimeOptions().map(o => o.value)}
              formatOption={(val) => val}
              placeholder="Ej: 18:00"
            />
          </div>
        </div>

        {timeRangeError && (
          <div className="asf-error-box">
            {timeRangeError}
          </div>
        )}

        {scheduleWarning && !timeRangeError && (
          <div className="schedule-warning-inline">
            <span className="warning-icon"></span>
            <div className="warning-content">
              <strong>Ajuste automático:</strong> El último turno terminará a las{' '}
              <strong>{scheduleWarning.actualEnd}</strong> ({scheduleWarning.difference} min antes de las {scheduleWarning.configuredEnd})
            </div>
          </div>
        )}
      </div>

      {/* ── Vigencia (compartida en ambos modos) ─────────────────────────── */}
      <div className="form-section">
        <label className="form-label">
          Vigencia
          {isDynamicMode && (
            <span style={{ fontWeight: 400, fontSize: '0.8rem', color: 'var(--color-text-secondary)', marginLeft: '0.5rem' }}>
              (compartida para todos los servicios)
            </span>
          )}
        </label>
        <div className="date-range">
          <input
            type="date"
            className="form-control"
            placeholder="Desde"
            value={validFrom}
            min={new Date().toISOString().split('T')[0]}
            onChange={(e) => {
              const selectedDate = e.target.value;
              const today = new Date().toISOString().split('T')[0];
              if (selectedDate < today) {
                showToast('La fecha de inicio no puede ser anterior a hoy', 'error');
                onValidFromChange(today);
              } else {
                onValidFromChange(selectedDate);
                if (validUntil && validUntil <= selectedDate) {
                  const nextDay = new Date(selectedDate);
                  nextDay.setDate(nextDay.getDate() + 1);
                  onValidUntilChange(nextDay.toISOString().split('T')[0]);
                }
              }
            }}
          />
          <span>→</span>
          <input
            type="date"
            className="form-control"
            placeholder="Hasta (opcional)"
            value={validUntil}
            min={validFrom ? (() => {
              const nextDay = new Date(validFrom);
              nextDay.setDate(nextDay.getDate() + 1);
              return nextDay.toISOString().split('T')[0];
            })() : new Date().toISOString().split('T')[0]}
            onChange={(e) => {
              const selectedDate = e.target.value;
              if (validFrom && selectedDate <= validFrom) {
                showToast('La fecha de finalización debe ser posterior al día de inicio', 'error');
                const nextDay = new Date(validFrom);
                nextDay.setDate(nextDay.getDate() + 1);
                onValidUntilChange(nextDay.toISOString().split('T')[0]);
                return;
              }
              onValidUntilChange(selectedDate);
            }}
          />
        </div>
        {validFrom && validFrom < new Date().toISOString().split('T')[0] && (
          <div className="schedule-warning-inline asf-warning-mt">
            <span className="warning-icon"></span>
            <div className="warning-content">
              <strong>Advertencia:</strong> La fecha de inicio no puede ser anterior a hoy
            </div>
          </div>
        )}
        <div className="quick-validity-buttons">
          {[1, 6, 12].map(months => (
            <button
              key={months}
              type="button"
              className="btn-quick-validity"
              onClick={() => setVigenciaRapida(months)}
            >
              {months === 12 ? '1 año' : `${months} mes${months > 1 ? 'es' : ''}`}
            </button>
          ))}
        </div>
      </div>

      {/* ── Días de la semana (compartidos en ambos modos) ───────────────── */}
      <div className="form-section">
        <label className="form-label">
          Días de la semana
          {isDynamicMode && (
            <span style={{ fontWeight: 400, fontSize: '0.8rem', color: 'var(--color-text-secondary)', marginLeft: '0.5rem' }}>
              (compartidos para todos los servicios)
            </span>
          )}
        </label>
        <div className="days-horizontal">
          {WEEKDAYS_ORDERED.map((weekday) => {
            const dayBlocks = getDayBlocks(weekday);
            const isActive = dayBlocks.some(b => b.isActive);
            return (
              <button
                key={weekday}
                type="button"
                className={`day-button ${isActive ? 'active' : ''}`}
                onClick={() => onDayToggle(weekday)}
              >
                {getWeekdayNameShort(weekday)}
              </button>
            );
          })}
        </div>
      </div>

      {/* ── Profesionales ─────────────────────────────────────────────────── */}
      <div className="form-section">
        {isDynamicMode ? (
          /* Dynamic mode: single-select forced (Q1=A "un único profesional") */
          <>
            <label className="form-label">
              Profesional *
              <span style={{ fontWeight: 400, fontSize: '0.8rem', color: 'var(--color-text-secondary)', marginLeft: '0.5rem' }}>
                (un solo profesional por horario dinámico)
              </span>
            </label>
            {/* [UX-LOCK] Single-select forced in dynamic mode — Q1=A 2026-05-26.
                "un único profesional" was CEO literal. Do not change to multi without CEO OK. */}
            {selectedProfessional ? (
              <div className="selected-professionals">
                <div className="professional-tag">
                  <span className="asf-service-icon asf-service-icon--ok"></span>
                  {selectedProfessional.name}
                  <button
                    type="button"
                    className="remove-tag"
                    onClick={() => onRemoveProfessional(selectedProfessional.id)}
                    aria-label={`Quitar profesional ${selectedProfessional.name}`}
                  >

                  </button>
                </div>
              </div>
            ) : (
              <AutocompleteSelect
                value={null}
                onChange={(profId) => {
                  const prof = availableProfessionals.find(p => p.id === profId);
                  if (prof) onAddProfessional(prof);
                }}
                options={availableProfessionals.map(prof => prof.id)}
                formatOption={(profId) => {
                  const prof = availableProfessionals.find(p => p.id === profId);
                  return prof ? prof.name : '';
                }}
                placeholder="Seleccionar profesional..."
              />
            )}
            {/* Warn if selected services include ones the professional can't do */}
            {selectedProfessional && anyServiceChecked && (
              (() => {
                const incompatible = selectedServices.filter(
                  s => !professionalCanDoService(selectedProfessional.id, s.serviceId)
                );
                if (incompatible.length === 0) return null;
                return (
                  <div className="asf-error-box" style={{ marginTop: '0.5rem' }}>
                    {selectedProfessional.name} no puede realizar:{' '}
                    {incompatible.map(s => {
                      const svc = availableServices.find(av => av.id === s.serviceId);
                      return svc?.name;
                    }).filter(Boolean).join(', ')}.
                    Desasigná esos servicios o cambiá el profesional.
                  </div>
                );
              })()
            )}
          </>
        ) : (
          /* Classic mode: multi-select professionals */
          <>
            <label className="form-label">Profesionales asignados</label>
            <AutocompleteSelect
              value={null}
              onChange={(profId) => {
                const prof = availableProfessionals.find(p => p.id === profId);
                if (prof) onAddProfessional(prof);
              }}
              options={availableProfessionals
                .filter(prof => !selectedProfessionals.find(p => p.id === prof.id))
                .map(prof => prof.id)}
              formatOption={(profId) => {
                const prof = availableProfessionals.find(p => p.id === profId);
                if (!prof) return '';
                const hasService = professionalHasService(prof.id);
                const indicator = selectedService ? (hasService ? ' ' : ' ') : '';
                return `${prof.name}${indicator}`;
              }}
              placeholder="Seleccionar profesional..."
            />
            {selectedService && (
              <small className="asf-prof-hint">
                 = Capacitado para {selectedService.name} |  = Requiere asignación de servicio
              </small>
            )}
            <div className="selected-professionals">
              {selectedProfessionals.map((prof) => {
                const hasService = professionalHasService(prof.id);
                return (
                  <div
                    key={prof.id}
                    className={`professional-tag${selectedService && !hasService ? ' professional-tag--warn' : ''}`}
                  >
                    {selectedService && hasService && <span className="asf-service-icon asf-service-icon--ok"></span>}
                    {selectedService && !hasService && <span className="asf-service-icon asf-service-icon--warn"></span>}
                    {prof.name}
                    <button
                      type="button"
                      className="remove-tag"
                      onClick={() => onRemoveProfessional(prof.id)}
                      aria-label={`Quitar profesional ${prof.name}`}
                    >

                    </button>
                  </div>
                );
              })}
            </div>
          </>
        )}
      </div>

      {/* ── Acciones ─────────────────────────────────────────────────────── */}
      <div className="form-actions">
        {!isDynamicMode && (
          <button
            className="btn btn-secondary"
            onClick={onPreview}
            disabled={!validFrom || activeBlocksCount === 0}
          >
             Vista Previa
          </button>
        )}
        <button
          className="btn btn-primary"
          onClick={() => onSave(false)}
          disabled={isDynamicMode ? !dynamicCanSave : (!validFrom || activeBlocksCount === 0 || submitting)}
        >
          {submitting ? 'Guardando...' : ' Guardar Horarios'}
        </button>
      </div>

      {/* Conflict modal */}
      <ConflictWarningModal
        show={showConflictWarning || (hasBlockingConflicts && conflicts.length > 0)}
        conflicts={conflicts}
        hasBlockingConflicts={hasBlockingConflicts}
        appointmentsToDelete={appointmentsToDelete}
        submitting={submitting}
        onCancel={onCancelConflict}
        onConfirmOverwrite={onConfirmOverwrite}
      />
    </div>
  );
};

export default AddScheduleForm;
