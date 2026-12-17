import React from 'react';
import AutocompleteSelect from '../AutocompleteSelect';
import CapacitySelector from './CapacitySelector';
import ConflictWarningModal from './ConflictWarningModal';
import { generateTimeOptions } from './roomScheduleUtils';
import { showToast } from '../../../utils/showToast';
import './roomSchedule.css';

/**
 * Left-column form for the "Horario Único" tab.
 * All state lives in the parent (RoomScheduleModal) — only receives props + callbacks.
 */
const SingleScheduleForm = ({
  // Service
  availableServices,
  singleService,
  onSingleServiceChange,
  // Date / time
  singleDate,
  onSingleDateChange,
  singleStartTime,
  onSingleStartTimeChange,
  singleEndTime,
  onSingleEndTimeChange,
  // Professionals
  availableProfessionals,
  singleProfessionals,
  onAddSingleProfessional,
  onRemoveSingleProfessional,
  // Capacity
  singleCapacity,
  onSingleCapacityChange,
  roomCapacity,
  // Blocked dates
  blockedDatesSet,
  // Actions
  submittingSingle,
  onCreateSingle,
  // Conflicts
  showSingleConflictWarning,
  singleConflicts,
  singleHasBlockingConflicts,
  singleAppointmentsToDelete,
  onCancelSingleConflict,
  onConfirmSingleOverwrite,
}) => {
  const today = new Date().toISOString().split('T')[0];

  return (
    <div className="tab-content">
      <h3>Crear Horario Único</h3>
      <p className="ssf-hint">
        Crea un turno específico para una fecha y hora puntual
      </p>

      {/* Servicio */}
      <div className="form-section">
        <label className="form-label">Tipo de Servicio *</label>
        <select
          value={singleService?.id || ''}
          onChange={(e) => onSingleServiceChange(e.target.value)}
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
          La capacidad se cargará automáticamente
        </small>
      </div>

      {/* Fecha */}
      <div className="form-section">
        <label className="form-label">Fecha del turno</label>
        <input
          type="date"
          value={singleDate}
          min={today}
          onChange={(e) => {
            const selectedDate = e.target.value;
            if (selectedDate < today) {
              showToast('La fecha no puede ser anterior a hoy', 'error');
              onSingleDateChange(today);
            } else {
              onSingleDateChange(selectedDate);
            }
          }}
          className="form-input ssf-input-full"
        />
        {blockedDatesSet && singleDate && blockedDatesSet.has(singleDate) && (
          <div className="ssf-blocked-warning">
            <span></span>
            <span>
              Esta fecha es un <strong>feriado o día bloqueado</strong>. El turno se creará igualmente,
              pero el sistema normalmente omite estos días al generar horarios automáticos.
            </span>
          </div>
        )}
      </div>

      {/* Horario */}
      <div className="form-section">
        <label className="form-label">Horario</label>
        <div className="ssf-time-grid">
          <div>
            <label className="ssf-time-label">Desde</label>
            <AutocompleteSelect
              value={singleStartTime}
              onChange={onSingleStartTimeChange}
              options={generateTimeOptions().map(o => o.value)}
              formatOption={(val) => val}
              placeholder="09:00"
            />
          </div>
          <div>
            <label className="ssf-time-label">Hasta</label>
            <AutocompleteSelect
              value={singleEndTime}
              onChange={onSingleEndTimeChange}
              options={generateTimeOptions().map(o => o.value)}
              formatOption={(val) => val}
              placeholder="10:00"
            />
          </div>
        </div>
      </div>

      {/* Profesionales */}
      <div className="form-section">
        <label className="form-label">Profesionales asignados</label>
        <AutocompleteSelect
          value={null}
          onChange={(profId) => {
            const prof = availableProfessionals.find(p => p.id === profId);
            const currentProfs = Array.isArray(singleProfessionals) ? singleProfessionals : [];
            if (prof && !currentProfs.find(p => p.id === prof.id)) {
              onAddSingleProfessional(prof);
            }
          }}
          options={availableProfessionals
            .filter(prof => {
              const currentProfs = Array.isArray(singleProfessionals) ? singleProfessionals : [];
              return !currentProfs.find(p => p.id === prof.id);
            })
            .map(prof => prof.id)}
          formatOption={(profId) => {
            const prof = availableProfessionals.find(p => p.id === profId);
            return prof ? prof.name : '';
          }}
          placeholder="Seleccionar profesional..."
        />
        {Array.isArray(singleProfessionals) && singleProfessionals.length > 0 && (
          <div className="ssf-prof-tags">
            {singleProfessionals.map(prof => (
              <span key={prof.id} className="ssf-prof-tag">
                {prof.name}
                <button
                  type="button"
                  onClick={() => onRemoveSingleProfessional(prof.id)}
                  className="ssf-prof-tag-remove"
                >

                </button>
              </span>
            ))}
          </div>
        )}
      </div>

      {/* Capacidad */}
      <CapacitySelector
        capacity={singleCapacity}
        onChange={onSingleCapacityChange}
        roomCapacity={roomCapacity}
      />

      {/* Conflict modals */}
      <ConflictWarningModal
        show={showSingleConflictWarning || (singleHasBlockingConflicts && singleConflicts.length > 0)}
        conflicts={singleConflicts}
        hasBlockingConflicts={singleHasBlockingConflicts}
        appointmentsToDelete={singleAppointmentsToDelete}
        submitting={submittingSingle}
        onCancel={onCancelSingleConflict}
        onConfirmOverwrite={onConfirmSingleOverwrite}
      />

      {/* Botón crear */}
      <button
        onClick={() => onCreateSingle(false)}
        disabled={submittingSingle || !Array.isArray(singleProfessionals) || singleProfessionals.length === 0}
        className="btn btn-primary ssf-submit"
      >
        {submittingSingle ? 'Creando...' : 'Crear Horario'}
      </button>
    </div>
  );
};

export default SingleScheduleForm;
