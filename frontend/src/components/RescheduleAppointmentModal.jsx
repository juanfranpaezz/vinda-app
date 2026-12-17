import React, { useState, useEffect } from 'react';
import Modal from './ui/Modal';
import Button from './ui/Button';
import Input from './ui/Input';
import Select from './ui/Select';
import { professionalAPI } from '../services/api/professionalAPI';
import { parseToUTC } from '../utils/dateUtils';
import logger from '../utils/logger';
import './RescheduleAppointmentModal.css';

const RescheduleAppointmentModal = ({ isOpen, onClose, onSave, appointment, professionalId, slotMinutes = 45 }) => {
  const [formData, setFormData] = useState({
    date: '',
    startTime: '',
    modality: appointment?.modality || 'IN_PERSON',
  });
  const [availableSlots, setAvailableSlots] = useState([]);
  const [loading, setLoading] = useState(false);
  const [errors, setErrors] = useState({});

  useEffect(() => {
    if (isOpen && appointment) {
      const appointmentDate = new Date(appointment.startAt);
      setFormData({
        date: appointmentDate.toISOString().split('T')[0],
        startTime: appointmentDate.toTimeString().slice(0, 5),
        modality: appointment.modality || 'IN_PERSON',
      });
    }
  }, [isOpen, appointment]);

  useEffect(() => {
    if (formData.date && professionalId) {
      loadAvailableSlots();
    }
  }, [formData.date, professionalId]);

  const loadAvailableSlots = async () => {
    if (!formData.date || !professionalId) return;
    try {
      setLoading(true);
      const data = await professionalAPI.getAvailableSlots(professionalId, formData.date, slotMinutes);
      setAvailableSlots(data.slots || []);
    } catch (error) {
      logger.error('Error loading available slots', error);
      setAvailableSlots([]);
    } finally {
      setLoading(false);
    }
  };

  const handleChange = (e) => {
    const { name, value } = e.target;
    setFormData((prev) => ({ ...prev, [name]: value }));
    if (errors[name]) {
      setErrors((prev) => ({ ...prev, [name]: null }));
    }
    if (name === 'date') {
      setFormData((prev) => ({ ...prev, startTime: '' }));
    }
  };

  const handleSlotSelect = (slot) => {
    setFormData((prev) => ({
      ...prev,
      startTime: slot.startTime,
    }));
  };

  const validate = () => {
    const newErrors = {};
    if (!formData.date) {
      newErrors.date = 'La fecha es obligatoria';
    }
    if (!formData.startTime) {
      newErrors.startTime = 'Seleccioná un horario';
    }
    setErrors(newErrors);
    return Object.keys(newErrors).length === 0;
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    if (!validate()) return;

    //  FIX: Usar timezone explícito para convertir fecha/hora local a UTC
    const startDateTime = parseToUTC(formData.date, formData.startTime);
    const endDateTime = new Date(startDateTime.getTime() + slotMinutes * 60 * 1000);

    onSave({
      startAt: startDateTime.toISOString(),
      endAt: endDateTime.toISOString(),
      modality: formData.modality,
    });
  };

  const handleClose = () => {
    if (appointment) {
      const appointmentDate = new Date(appointment.startAt);
      setFormData({
        date: appointmentDate.toISOString().split('T')[0],
        startTime: appointmentDate.toTimeString().slice(0, 5),
        modality: appointment.modality || 'IN_PERSON',
      });
    }
    setErrors({});
    setAvailableSlots([]);
    onClose();
  };

  const formatTime = (timeString) => {
    if (!timeString) return '';
    const [hours, minutes] = timeString.split(':');
    return `${hours}:${minutes}`;
  };

  const changesCount = appointment?.changesCount ?? 0;
  const maxChanges = appointment?.maxChangesBeforeStrike;
  const remainingChanges = maxChanges != null ? maxChanges - changesCount : null;
  const nextRescheduleAddsStrike = remainingChanges != null && remainingChanges <= 0;

  return (
    <Modal isOpen={isOpen} onClose={handleClose} title="Reprogramar turno">
      {appointment && (
        <>
          <div className="ram-current-info">
            <p style={{ margin: 0 }}>
              <strong>Actual:</strong> {new Date(appointment.startAt).toLocaleString('es-AR')}
            </p>
          </div>
          {remainingChanges != null && (
            <div className={`ram-strike-warn ${nextRescheduleAddsStrike ? 'ram-strike-warn--penalty' : 'ram-strike-warn--ok'}`}>
              {nextRescheduleAddsStrike
                ? ' Reprogramar sumará una penalización (superaste el límite de cambios gratuitos).'
                : `Te quedan ${remainingChanges} cambio${remainingChanges !== 1 ? 's' : ''} sin penalización.`}
            </div>
          )}
        </>
      )}

      <form onSubmit={handleSubmit}>
        <div className="ram-field">
          <label className="ram-label">Nueva fecha</label>
          <Input
            type="date"
            name="date"
            value={formData.date}
            onChange={handleChange}
            error={errors.date}
            min={new Date().toISOString().split('T')[0]}
          />
        </div>

        <div className="ram-field">
          <label className="ram-label">Modalidad</label>
          <div className="ram-modality-row">
            <label className="ram-modality-option">
              <input type="radio" name="modality" value="IN_PERSON" checked={formData.modality === 'IN_PERSON'} onChange={handleChange} />
              Presencial
            </label>
            <label className="ram-modality-option">
              <input type="radio" name="modality" value="VIRTUAL" checked={formData.modality === 'VIRTUAL'} onChange={handleChange} />
              Virtual
            </label>
          </div>
        </div>

        {formData.date && (
          <div className="ram-field">
            <label className="ram-label">Horarios disponibles</label>
            {loading ? (
              <p>Cargando horarios disponibles...</p>
            ) : availableSlots.length === 0 ? (
              <p className="ram-slots-empty">No hay horarios disponibles para esta fecha</p>
            ) : (
              <div className="ram-slots-grid">
                {Array.isArray(availableSlots) && availableSlots.map((slot, index) => (
                  <button
                    key={index}
                    type="button"
                    onClick={() => handleSlotSelect(slot)}
                    className={`ram-slot-btn${formData.startTime === slot.startTime ? ' ram-slot-btn--selected' : ''}`}
                  >
                    {formatTime(slot.startTime)}
                  </button>
                ))}
              </div>
            )}
            {formData.startTime && (
              <p className="ram-selected-hint">Seleccionado: {formData.startTime}</p>
            )}
          </div>
        )}

        <div className="ram-actions">
          <Button type="button" variant="secondary" onClick={handleClose}>
            Cancelar
          </Button>
          <Button type="submit" disabled={loading || availableSlots.length === 0}>
            Reprogramar
          </Button>
        </div>
      </form>
    </Modal>
  );
};

export default RescheduleAppointmentModal;

