import React, { useState, useEffect } from 'react';
import { useForm } from 'react-hook-form';
import { yupResolver } from '@hookform/resolvers/yup';
import Modal from './ui/Modal';
import Input from './ui/Input';
import Select from './ui/Select';
import LoadingButton from './ui/LoadingButton';
import LoadingSpinner from './ui/LoadingSpinner';
import { professionalAPI } from '../services/api/professionalAPI';
import { showToast } from '../utils/showToast';
import { appointmentSchema } from '../utils/validationSchemas';
import logger from '../utils/logger';
import { validateAppointment } from '../utils/appointmentValidation';
import { parseToUTC } from '../utils/dateUtils';
import { ConflictError, ValidationError, handleAppointmentError } from '../utils/errors/AppointmentErrors';
import './AppointmentFormModal.css';

const AppointmentFormModal = ({
  isOpen,
  onClose,
  onSubmit,
  clients = [],
  selectedClient = null,
  selectedDate = null,
  selectedStartTime = null,
  professionalId = null,
  defaultSlotMinutes = 45,
}) => {
  const [formData, setFormData] = useState({
    ClientId: selectedClient?.id || '',
    date: selectedDate || '',
    startTime: selectedStartTime || '',
    modality: 'IN_PERSON',
    notes: '',
  });
  const [availableSlots, setAvailableSlots] = useState([]);
  const [loadingSlots, setLoadingSlots] = useState(false);
  const [existingAppointments, setExistingAppointments] = useState([]);
  const [validating, setValidating] = useState(false);

  useEffect(() => {
    if (selectedClient) {
      setFormData((prev) => ({ ...prev, ClientId: selectedClient.id }));
    }
    if (selectedDate) {
      setFormData((prev) => ({ ...prev, date: selectedDate }));
    }
    if (selectedStartTime) {
      setFormData((prev) => ({ ...prev, startTime: selectedStartTime }));
    }
  }, [selectedClient, selectedDate, selectedStartTime]);

  useEffect(() => {
    if (formData.date && professionalId) {
      loadAvailableSlots();
      loadExistingAppointments(); //  Cargar appointments existentes para validación
    } else {
      setAvailableSlots([]);
      setExistingAppointments([]);
    }
  }, [formData.date, professionalId]);

  const loadAvailableSlots = async () => {
    if (!formData.date) return;
    try {
      setLoadingSlots(true);
      const data = await professionalAPI.getAvailableSlots(formData.date, defaultSlotMinutes);
      setAvailableSlots(data.slots || []);
    } catch (error) {
      logger.error('Error cargando horarios disponibles', error);
      setAvailableSlots([]);
    } finally {
      setLoadingSlots(false);
    }
  };

  /**
   * Carga appointments existentes para la fecha seleccionada.
   *  FIX: Necesario para validar overlaps antes de crear el appointment.
   */
  const loadExistingAppointments = async () => {
    if (!formData.date || !professionalId) return;
    
    try {
      // Cargar appointments del día seleccionado
      const appointments = await professionalAPI.getAppointments(formData.date);
      setExistingAppointments(Array.isArray(appointments) ? appointments : []);
    } catch (error) {
      logger.error('Error cargando appointments existentes para validación', error);
      // No bloquear si falla, pero no habrá validación de overlaps
      setExistingAppointments([]);
    }
  };

  const handleChange = (e) => {
    const { name, value } = e.target;
    setFormData({
      ...formData,
      [name]: value,
    });
    if (name === 'date') {
      setFormData((prev) => ({ ...prev, startTime: '' }));
    }
  };

  /**
   * Maneja el submit del formulario con validación de conflictos.
   *  FIX: Valida overlaps antes de crear el appointment.
   */
  const handleSubmit = async (e) => {
    e.preventDefault();

    // Validación básica de campos
    if (!formData.ClientId || !formData.date || !formData.startTime) {
      showToast('Por favor, completa todos los campos obligatorios', 'error');
      return;
    }

    setValidating(true);

    try {
      //  FIX: Construir fechas usando timezone explícito
      // El usuario selecciona fecha/hora en su timezone local,
      // pero necesitamos enviar UTC al backend
      const startDateTime = parseToUTC(formData.date, formData.startTime);
      const endDateTime = new Date(startDateTime.getTime() + defaultSlotMinutes * 60 * 1000);

      //  VALIDACIÓN: Recargar appointments frescos antes de validar
      // Esto previene race conditions si otro usuario creó un appointment mientras
      // este usuario tenía el modal abierto
      await loadExistingAppointments();

      // Validar appointment completo
      const validationResult = validateAppointment(
        {
          startAt: startDateTime,
          endAt: endDateTime,
        },
        existingAppointments,
        availableSlots,
        {
          excludeStatuses: ['CANCELLED'],
          validateAvailableSlots: true,
          preventPastAppointments: true,
        }
      );

      if (!validationResult.isValid) {
        //  FIX: Usar errores tipados para mejor manejo
        const firstError = validationResult.errors[0] || 'Error de validación';
        
        // Crear error tipado según el tipo de problema
        let error;
        if (validationResult.conflictingAppointment) {
          error = new ConflictError(
            firstError,
            validationResult.conflictingAppointment,
            {
              requestedStart: startDateTime.toISOString(),
              requestedEnd: endDateTime.toISOString(),
            }
          );
          
          logger.warn('[AppointmentFormModal] Conflicto detectado, refrescando slots', {
            conflictingAppointment: validationResult.conflictingAppointment,
            newAppointment: { startAt: startDateTime, endAt: endDateTime },
          });

          // Refrescar slots para mostrar disponibilidad actualizada
          await loadAvailableSlots();
          
          // Limpiar selección de tiempo para forzar nueva selección
          setFormData((prev) => ({ ...prev, startTime: '' }));
        } else {
          error = new ValidationError(firstError);
        }

        // Manejar error con helper (muestra toast apropiado)
        handleAppointmentError(error, showToast);
        setValidating(false);
        return;
      }

      //  Validación exitosa, proceder con la creación
      onSubmit({
        ClientId: parseInt(formData.ClientId),
        startAt: startDateTime.toISOString(),
        endAt: endDateTime.toISOString(),
        modality: formData.modality,
        notes: formData.notes,
      });

      // Reset form
      setFormData({
        ClientId: '',
        date: '',
        startTime: '',
        modality: 'IN_PERSON',
        notes: '',
      });
      setAvailableSlots([]);
      setExistingAppointments([]);
      onClose();
    } catch (error) {
      //  FIX: Usar manejo de errores tipado
      const handled = handleAppointmentError(error, showToast, {
        logError: true,
        showToastOnError: true,
      });
      
      // Si es un error de conflicto, refrescar slots
      if (handled.error instanceof ConflictError) {
        await loadAvailableSlots();
        setFormData((prev) => ({ ...prev, startTime: '' }));
      }
    } finally {
      setValidating(false);
    }
  };

  const formatTime = (timeString) => {
    if (!timeString) return '';
    return timeString;
  };

  return (
    <Modal isOpen={isOpen} onClose={onClose} title="Nuevo Turno">
      <form onSubmit={handleSubmit}>
        <Select
          label="Paciente"
          name="ClientId"
          value={formData.ClientId}
          onChange={handleChange}
          options={Array.isArray(clients) ? clients.map((p) => ({
            value: p.id,
            label: p.fullName,
          })) : []}
          placeholder="Seleccioná un paciente"
          required
        />

        <Input
          label="Fecha"
          type="date"
          name="date"
          value={formData.date}
          onChange={handleChange}
          required
        />

        {formData.date && (
          <div className="afm-field">
            <label className="afm-label">Horarios Disponibles</label>
            {loadingSlots ? (
              <div className="afm-slots-loading">
                <LoadingSpinner size="md" />
              </div>
            ) : availableSlots.length === 0 ? (
              <p className="afm-slots-empty">
                No hay horarios disponibles para esta fecha. Por favor, intenta con otro día.
              </p>
            ) : (
              <div className="afm-slots-grid">
                {Array.isArray(availableSlots) && availableSlots.map((slot, index) => (
                  <button
                    key={index}
                    type="button"
                    onClick={() => setFormData((prev) => ({ ...prev, startTime: slot.startTime }))}
                    className={`afm-slot-btn${formData.startTime === slot.startTime ? ' afm-slot-btn--selected' : ''}`}
                  >
                    {formatTime(slot.startTime)}
                  </button>
                ))}
              </div>
            )}
            {formData.startTime && (
              <p className="afm-selected-hint">
                Seleccionado: {formData.startTime}
              </p>
            )}
          </div>
        )}

        <div className="afm-field">
          <label className="afm-label">Modalidad</label>
          <div className="afm-modality-row">
            <label className="afm-modality-option">
              <input
                type="radio"
                name="modality"
                value="IN_PERSON"
                checked={formData.modality === 'IN_PERSON'}
                onChange={handleChange}
              />
              <span className="afm-modality-label">Presencial</span>
            </label>
            <label className="afm-modality-option">
              <input
                type="radio"
                name="modality"
                value="VIRTUAL"
                checked={formData.modality === 'VIRTUAL'}
                onChange={handleChange}
              />
              <span className="afm-modality-label">Virtual</span>
            </label>
          </div>
        </div>

        <div className="afm-field">
          <label className="afm-label">Notas internas</label>
          <textarea
            name="notes"
            value={formData.notes}
            onChange={handleChange}
            className="afm-textarea"
            rows="4"
          />
        </div>

        <div className="afm-actions">
          <LoadingButton type="button" variant="secondary" onClick={onClose} disabled={loadingSlots}>
            Cancelar
          </LoadingButton>
          <LoadingButton 
            type="submit" 
            loading={loadingSlots || validating}
            disabled={loadingSlots || validating || availableSlots.length === 0 || !formData.startTime}
          >
            {validating ? 'Validando...' : 'Crear Turno'}
          </LoadingButton>
        </div>
      </form>
    </Modal>
  );
};

export default AppointmentFormModal;
