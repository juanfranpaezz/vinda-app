import React, { useState } from 'react';
import { bookAppointment } from '../services/api/appointmentAPI';
import { showToast } from '../utils/showToast';
import { showConfirm } from '../utils/showConfirm';
import logger from '../utils/logger';
import './BookAppointmentButton.css';

/**
 * Botón para reservar un appointment AVAILABLE.
 * 
 * @param {Object} props
 * @param {Number} props.appointmentId - ID del appointment a reservar
 * @param {Function} props.onSuccess - Callback cuando se reserva exitosamente
 * @param {Boolean} props.disabled - Deshabilitar botón
 */
const BookAppointmentButton = ({ appointmentId, onSuccess, disabled = false }) => {
  const [loading, setLoading] = useState(false);

  const handleBook = async () => {
    if (!appointmentId) {
      showToast('Error: No se especificó el turno', 'error');
      return;
    }

    const confirmed = await showConfirm('¿Confirmar reserva de este turno?', { title: 'Reservar turno', confirmText: 'Confirmar reserva' });
    if (!confirmed) return;

    setLoading(true);
    try {
      await bookAppointment(appointmentId);
      showToast('¡Turno reservado exitosamente!', 'success');
      if (onSuccess) {
        onSuccess();
      }
    } catch (error) {
      logger.error('Error booking appointment', error);
      const errorMessage = error.response?.data?.message || error.message || 'Error al reservar turno';
      showToast(errorMessage, 'error');
    } finally {
      setLoading(false);
    }
  };

  return (
    <button
      className="book-appointment-btn"
      onClick={handleBook}
      disabled={disabled || loading}
      title="Reservar turno"
    >
      {loading ? 'Reservando...' : ' Reservar'}
    </button>
  );
};

export default BookAppointmentButton;

