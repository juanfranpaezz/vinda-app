import React, { useState, useEffect } from 'react';
import { ownerAPI } from '../../services/api/ownerAPI';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import logger from '../../utils/logger';
import './EditBranchModal.css';

/**
 * Modal para editar una sucursal existente.
 * 
 * Permite modificar:
 * - Nombre de la sucursal
 * - Tipo (Virtual/Física) - deshabilitado una vez creada
 * - Dirección
 * - Timezone
 * - Teléfono
 */
const EditBranchModal = ({ isOpen, onClose, branchId, onSuccess }) => {
  const [formData, setFormData] = useState({
    name: '',
    isVirtual: false,
    address: '',
    country: '',
    state: '',
    city: '',
    phone: '',
    // meetingUrl: solo aplica a salas virtuales (isVirtual=true).
    // Se carga desde la branch existente en loadBranchData para permitir edición del link.
    meetingUrl: '',
  });
  const [loading, setLoading] = useState(false);
  const [loadingData, setLoadingData] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (isOpen && branchId) {
      loadBranchData();
    }
  }, [isOpen, branchId]);

  const loadBranchData = async () => {
    setLoadingData(true);
    setError('');

    try {
      const branches = await ownerAPI.getBranches();
      const branch = branches.find(b => b.id === branchId);
      
      if (branch) {
        setFormData({
          name: branch.name || '',
          isVirtual: branch.isVirtual || false,
          address: branch.address || '',
          country: branch.country || '',
          state: branch.state || '',
          city: branch.city || '',
          phone: branch.phone || '',
          // Cargar meetingUrl existente para que el owner pueda editarlo sin tener que
          // borrar la sala y crear una nueva. Gap de UX cerrado (2026-05-14).
          meetingUrl: branch.meetingUrl || '',
        });
      } else {
        // Mensaje genérico — en este punto no sabemos si es sala o sucursal (issue 3, CEO 2026-05-15)
        setError('No se encontró el registro');
      }
    } catch (err) {
      logger.error('Error loading branch', err);
      setError('Error al cargar los datos');
    } finally {
      setLoadingData(false);
    }
  };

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

    // Validación — mensajes diferenciados según tipo (Issue 3, CEO 2026-05-15)
    if (!formData.name.trim()) {
      setError(formData.isVirtual ? 'El nombre de la sala es requerido' : 'El nombre de la sucursal es requerido');
      return;
    }

    if (!formData.isVirtual && !formData.address.trim()) {
      setError('La dirección es requerida para sucursales físicas');
      return;
    }

    // meetingUrl obligatorio para salas virtuales — espejo de la validación del backend (defensa en capas).
    if (formData.isVirtual && !formData.meetingUrl.trim()) {
      setError('El link de la sala es obligatorio (Zoom, Meet, Teams)');
      return;
    }

    setLoading(true);

    try {
      const branchData = {
        name: formData.name,
        isVirtual: formData.isVirtual,
        address: formData.isVirtual ? null : formData.address,
        country: formData.country || null,
        state: formData.state || null,
        city: formData.city || null,
        phone: formData.isVirtual ? null : (formData.phone || null),
        // meetingUrl: siempre incluido en el payload para que el backend detecte la clave en requestBody.
        // Para salas virtuales contiene el link; para físicas se envía null (el backend limpia el campo).
        // El backend usa requestBody.containsKey("meetingUrl") para distinguir "no enviado" de "enviar null".
        meetingUrl: formData.isVirtual ? formData.meetingUrl.trim() : null,
      };

      const updatedBranch = await ownerAPI.updateBranch(branchId, branchData);

      if (onSuccess) {
        onSuccess(updatedBranch);
      }
      handleClose();
    } catch (err) {
      logger.error('Error updating branch', err);
      // Capturar mensajes de error 400 del backend (ej: link duplicado, URL inválida).
      // err.response?.data?.message viene del ResponseEntity 400 del controller.
      const backendMessage = err.response?.data?.message || err.response?.data?.error;
      setError(backendMessage || err.message || 'Error al actualizar');
    } finally {
      setLoading(false);
    }
  };

  const handleClose = () => {
    setFormData({
      name: '',
      isVirtual: false,
      address: '',
      country: '',
      state: '',
      city: '',
      phone: '',
      meetingUrl: '',
    });
    setError('');
    onClose();
  };

  if (!isOpen) return null;

  return (
    <div className="edit-branch-modal modal-overlay" onClick={handleClose}>
      <div className="modal-content" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          {/* Issue 3 (CEO 2026-05-15): título diferenciado — "Editar Sala" vs "Editar Sucursal" */}
          <h2 className="modal-title">{formData.isVirtual ? 'Editar Sala' : 'Editar Sucursal'}</h2>
          <button className="modal-close" onClick={handleClose}>×</button>
        </div>

        <form onSubmit={handleSubmit}>
          <div className="modal-body">
            {loadingData && (
              <div className="loading-state">
                <LoadingSpinnerBlock minHeight="160px" />
              </div>
            )}

            {error && (
              <div className="error-message">
                {error}
              </div>
            )}

            {!loadingData && (
              <>
                {/* Nombre */}
                <div className="form-group">
                  {/* Issue 3 (CEO 2026-05-15): label diferenciada — "Nombre de la Sala" vs "Nombre de la Sucursal" */}
                  <label htmlFor="name" className="form-label">
                    {formData.isVirtual ? 'Nombre de la Sala *' : 'Nombre de la Sucursal *'}
                  </label>
                  <input
                    type="text"
                    id="name"
                    name="name"
                    className="form-input"
                    value={formData.name}
                    onChange={handleChange}
                    placeholder={formData.isVirtual ? 'Ej: Consultas online, Sesiones virtuales' : 'Ej: Sucursal Centro'}
                    disabled={loading}
                    required
                  />
                </div>

                {/* Tipo: Virtual o Física (info only) */}
                {/* Issue 3: label diferenciada — "Tipo de Sala" vs "Tipo de Sucursal" */}
                <div className="form-group">
                  <label className="form-label">{formData.isVirtual ? 'Tipo de Sala' : 'Tipo de Sucursal'}</label>
                  <div className="form-info">
                    {formData.isVirtual ? (
                      <span className="badge badge-info">Virtual</span>
                    ) : (
                      <span className="badge badge-success">Física</span>
                    )}
                    <p className="form-hint">
                      {/* Issue 3 (CEO 2026-05-15): hint diferenciado para sala vs sucursal */}
                      {formData.isVirtual
                        ? 'El tipo no puede modificarse después de creada la sala'
                        : 'El tipo de sucursal no puede modificarse después de creada'}
                    </p>
                  </div>
                </div>

                {/* Link de reunión (solo si es sala virtual) */}
                {formData.isVirtual && (
                  <div className="form-group">
                    <label htmlFor="meetingUrl" className="form-label">
                      Link de la Sala *
                    </label>
                    <input
                      type="url"
                      id="meetingUrl"
                      name="meetingUrl"
                      className="form-input"
                      value={formData.meetingUrl}
                      onChange={handleChange}
                      placeholder="https://meet.google.com/xxx o https://zoom.us/j/xxx"
                      disabled={loading}
                      required={formData.isVirtual}
                      aria-describedby="meetingUrl-hint"
                    />
                    <p id="meetingUrl-hint" className="form-hint">
                      Ingresá el link de Zoom, Google Meet o Teams donde se realizarán las sesiones
                    </p>
                  </div>
                )}

                {/* Dirección (solo si no es virtual) */}
                {!formData.isVirtual && (
                  <>
                    <div className="form-group">
                      <label htmlFor="address" className="form-label">
                        Dirección *
                      </label>
                      <input
                        type="text"
                        id="address"
                        name="address"
                        className="form-input"
                        value={formData.address}
                        onChange={handleChange}
                        placeholder="Ej: Av. Corrientes 1234"
                        disabled={loading}
                        required={!formData.isVirtual}
                      />
                    </div>

                    <div className="form-group">
                      <label htmlFor="city" className="form-label">
                        Ciudad
                      </label>
                      <input
                        type="text"
                        id="city"
                        name="city"
                        className="form-input"
                        value={formData.city}
                        onChange={handleChange}
                        placeholder="Ej: CABA, Rosario, Córdoba"
                        disabled={loading}
                      />
                    </div>

                    <div className="form-group">
                      <label htmlFor="state" className="form-label">
                        Provincia
                      </label>
                      <input
                        type="text"
                        id="state"
                        name="state"
                        className="form-input"
                        value={formData.state}
                        onChange={handleChange}
                        placeholder="Ej: Buenos Aires, Santa Fe"
                        disabled={loading}
                      />
                    </div>

                    <div className="form-group">
                      <label htmlFor="country" className="form-label">
                        País
                      </label>
                      <input
                        type="text"
                        id="country"
                        name="country"
                        className="form-input"
                        value={formData.country}
                        onChange={handleChange}
                        placeholder="Ej: Argentina, Chile, Uruguay"
                        disabled={loading}
                      />
                    </div>
                  </>
                )}

                {/* Teléfono — Issue 3 (CEO 2026-05-15): oculto para salas virtuales.
                    Una sala virtual no tiene teléfono de local; el link de reunión es el canal. */}
                {!formData.isVirtual && (
                  <div className="form-group">
                    <label htmlFor="phone" className="form-label">
                      Teléfono (opcional)
                    </label>
                    <input
                      type="tel"
                      id="phone"
                      name="phone"
                      className="form-input"
                      value={formData.phone}
                      onChange={handleChange}
                      placeholder="Ej: +54 11 1234-5678"
                      disabled={loading}
                    />
                  </div>
                )}
              </>
            )}
          </div>

          <div className="modal-footer">
            <button
              type="button"
              className="btn btn-secondary"
              onClick={handleClose}
              disabled={loading || loadingData}
            >
              Cancelar
            </button>
            <button
              type="submit"
              className="btn btn-primary"
              disabled={loading || loadingData}
            >
              {loading ? 'Guardando...' : 'Guardar Cambios'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};

export default EditBranchModal;

