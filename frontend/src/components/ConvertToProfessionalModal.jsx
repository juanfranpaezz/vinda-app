import React, { useState } from 'react';
import Input from './ui/Input';
import Button from './ui/Button';
import { showToast } from '../utils/showToast';

/**
 * Modal para convertir un paciente en profesional.
 * Aplica Single Responsibility Principle - solo maneja la conversión.
 */
const ConvertToProfessionalModal = ({ isOpen, onClose, onSuccess }) => {
  const [formData, setFormData] = useState({
    fullName: '',
    phone: '',
    bio: '',
    defaultSlotMinutes: 45,
    timezone: 'America/Argentina/Buenos_Aires',
  });
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const handleChange = (e) => {
    setFormData({
      ...formData,
      [e.target.name]: e.target.value,
    });
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');
    setLoading(true);

    try {
      await onSuccess(formData);
      showToast('¡Te has convertido en profesional exitosamente!', 'success');
      onClose();
      // Resetear formulario
      setFormData({
        fullName: '',
        phone: '',
        bio: '',
        defaultSlotMinutes: 45,
        timezone: 'America/Argentina/Buenos_Aires',
      });
    } catch (err) {
      setError(err.message || 'Error al convertirse en profesional');
      showToast('Error al convertirse en profesional', 'error');
    } finally {
      setLoading(false);
    }
  };

  if (!isOpen) return null;

  // WAVE-C2 fix CAT05-V044 + V050 (audit 2026-04-25): zIndex magic + radius hardcoded a tokens
  const overlayStyle = {
    position: 'fixed',
    top: 0,
    left: 0,
    right: 0,
    bottom: 0,
    backgroundColor: 'var(--color-overlay)',
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
    zIndex: 'var(--z-modal)',
    padding: '1rem',
  };

  const modalStyle = {
    backgroundColor: 'var(--color-bg-elevated)',
    borderRadius: 'var(--radius-md)',
    padding: '2rem',
    maxWidth: '500px',
    width: '100%',
    maxHeight: '90vh',
    overflowY: 'auto',
  };

  const titleStyle = {
    fontSize: '1.5rem',
    fontWeight: '700',
    color: '#000000',
    marginBottom: '1.5rem',
    textTransform: 'uppercase',
    letterSpacing: '1px',
  };

  const errorStyle = {
    backgroundColor: '#f5f5f5',
    border: '1px solid #000000',
    color: '#000000',
    padding: '1rem',
    borderRadius: '4px',
    marginBottom: '1.5rem',
    fontSize: '0.875rem',
    fontWeight: '500',
  };

  const buttonContainerStyle = {
    display: 'flex',
    gap: '0.75rem',
    marginTop: '1.5rem',
    justifyContent: 'flex-end',
  };

  return (
    <div style={overlayStyle} onClick={onClose}>
      <div style={modalStyle} onClick={(e) => e.stopPropagation()}>
        <h2 style={titleStyle}>Convertirse en Profesional</h2>
        
        {error && (
          <div style={errorStyle}>
            {error}
          </div>
        )}

        <form onSubmit={handleSubmit}>
          <Input
            label="Nombre completo"
            name="fullName"
            value={formData.fullName}
            onChange={handleChange}
            required
          />
          <Input
            label="Teléfono"
            type="tel"
            name="phone"
            value={formData.phone}
            onChange={handleChange}
          />
          <Input
            label="Biografía"
            name="bio"
            value={formData.bio}
            onChange={handleChange}
            textarea
          />
          <Input
            label="Duración de turno por defecto (minutos)"
            type="number"
            name="defaultSlotMinutes"
            value={formData.defaultSlotMinutes}
            onChange={handleChange}
            min="15"
            step="5"
          />
          <Input
            label="Zona horaria"
            name="timezone"
            value={formData.timezone}
            onChange={handleChange}
          />

          <div style={buttonContainerStyle}>
            <Button
              type="button"
              variant="secondary"
              onClick={onClose}
              disabled={loading}
            >
              Cancelar
            </Button>
            <Button
              type="submit"
              disabled={loading}
            >
              {loading ? 'Convirtiendo...' : 'Convertirse en Profesional'}
            </Button>
          </div>
        </form>
      </div>
    </div>
  );
};

export default ConvertToProfessionalModal;

