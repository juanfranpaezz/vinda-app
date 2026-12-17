import React, { useState, useEffect } from 'react';
import { ownerAPI } from '../../services/api/ownerAPI';
import logger from '../../utils/logger';
import './AddRoomModal.css';

/**
 * Modal para editar una sala existente.
 * 
 * Campos:
 * - Nombre de la sala (requerido)
 * - Descripción (opcional)
 * - Capacidad (opcional)
 */
const EditRoomModal = ({ isOpen, onClose, branchId, room, onSuccess }) => {
  const [formData, setFormData] = useState({
    name: '',
    description: '',
    capacity: '',
  });
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  // Cargar datos de la sala cuando se abre el modal
  useEffect(() => {
    if (isOpen && room) {
      setFormData({
        name: room.name || '',
        description: room.description || '',
        capacity: room.capacity ? room.capacity.toString() : '',
      });
      setError('');
    }
  }, [isOpen, room]);

  const handleChange = (e) => {
    const { name, value } = e.target;
    setFormData(prev => ({
      ...prev,
      [name]: value
    }));
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');

    // Validación
    if (!formData.name.trim()) {
      setError('El nombre de la sala es requerido');
      return;
    }

    setLoading(true);

    try {
      const roomData = {
        name: formData.name,
        description: formData.description || null,
        capacity: formData.capacity ? parseInt(formData.capacity, 10) : null,
      };

      const updatedRoom = await ownerAPI.updateRoom(branchId, room.id, roomData);
      
      if (onSuccess) {
        onSuccess(updatedRoom);
      }
      handleClose();
    } catch (err) {
      logger.error('Error updating room', err);
      // Bug fix 2026-05-17: mismo patrón que AddRoomModal — mensaje específico del backend
      // viene en err.response?.data?.message, no en err.message (que es el status HTTP de Axios).
      const backendMsg = err.response?.data?.message || err.response?.data?.error || err.message || 'Error al actualizar la sala';
      setError(backendMsg);
    } finally {
      setLoading(false);
    }
  };

  const handleClose = () => {
    setFormData({
      name: '',
      description: '',
      capacity: '',
    });
    setError('');
    onClose();
  };

  if (!isOpen || !room) return null;

  return (
    <div className="add-room-modal modal-overlay" onClick={handleClose}>
      <div className="modal-content" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h2 className="modal-title">Editar Sala: {room.name}</h2>
          <button className="modal-close" onClick={handleClose}>×</button>
        </div>

        <form onSubmit={handleSubmit}>
          <div className="modal-body">
            {error && (
              <div className="error-message">
                {error}
              </div>
            )}

            {/* Nombre */}
            <div className="form-group">
              <label htmlFor="name" className="form-label">
                Nombre de la Sala *
              </label>
              <input
                type="text"
                id="name"
                name="name"
                className="form-input"
                value={formData.name}
                onChange={handleChange}
                placeholder="Ej: Sala 1, Consultorio Principal"
                disabled={loading}
                required
              />
            </div>

            {/* Descripción */}
            <div className="form-group">
              <label htmlFor="description" className="form-label">
                Descripción (opcional)
              </label>
              <textarea
                id="description"
                name="description"
                className="form-input form-textarea"
                value={formData.description}
                onChange={handleChange}
                placeholder="Ej: Sala con equipamiento completo"
                disabled={loading}
                rows={3}
              />
            </div>

            {/* Capacidad */}
            <div className="form-group">
              <label htmlFor="capacity" className="form-label">
                Capacidad (opcional)
              </label>
              <input
                type="number"
                id="capacity"
                name="capacity"
                className="form-input"
                value={formData.capacity}
                onChange={handleChange}
                placeholder="Ej: 4"
                min="1"
                max="100"
                disabled={loading}
              />
              <p className="form-hint">
                Número máximo de personas que pueden estar en la sala simultáneamente
              </p>
            </div>
          </div>

          <div className="modal-footer">
            <button
              type="button"
              className="btn btn-secondary"
              onClick={handleClose}
              disabled={loading}
            >
              Cancelar
            </button>
            <button
              type="submit"
              className="btn btn-primary"
              disabled={loading}
            >
              {loading ? 'Guardando...' : 'Guardar Cambios'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};

export default EditRoomModal;

