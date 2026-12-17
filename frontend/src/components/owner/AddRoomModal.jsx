import React, { useState } from 'react';
import { ownerAPI } from '../../services/api/ownerAPI';
import logger from '../../utils/logger';
import './AddRoomModal.css';

/**
 * Modal para agregar una nueva sala a una sucursal.
 * 
 * Campos:
 * - Nombre de la sala (requerido)
 * - Descripción (opcional)
 * - Capacidad (opcional)
 */
const AddRoomModal = ({ isOpen, onClose, branchId, branchName, onSuccess }) => {
  const [formData, setFormData] = useState({
    name: '',
    description: '',
    capacity: '',
  });
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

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

      const newRoom = await ownerAPI.createRoom(branchId, roomData);
      
      if (onSuccess) {
        onSuccess(newRoom);
      }
      handleClose();
    } catch (err) {
      logger.error('Error creating room', err);
      // Bug fix 2026-05-17: el mensaje específico del backend (ej: "Ya existe una sala con ese nombre")
      // viene en err.response?.data?.message (campo `message` del ApiError). err.message contiene
      // solo el status HTTP genérico de Axios ("Request failed with status code 400") — no útil.
      // Prioridad: data.message > data.error > err.message > fallback criollo.
      const backendMsg = err.response?.data?.message || err.response?.data?.error || err.message || 'Error al crear la sala';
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

  if (!isOpen) return null;

  return (
    <div className="add-room-modal modal-overlay" onClick={handleClose}>
      <div className="modal-content" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h2 className="modal-title">Agregar Sala a {branchName}</h2>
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
              {loading ? 'Creando...' : 'Crear Sala'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};

export default AddRoomModal;

