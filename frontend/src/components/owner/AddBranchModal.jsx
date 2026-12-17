import React, { useState, useEffect } from 'react';
import { ownerAPI } from '../../services/api/ownerAPI';
import logger from '../../utils/logger';
import './AddBranchModal.css';

/**
 * Modal para agregar una nueva sucursal o sala virtual.
 *
 * Props:
 * - mode: 'branch' (default) | 'virtual'
 *   'branch' → sucursal física normal.
 *   'virtual' → sala virtual (isVirtual=true fijo), muestra campo meetingUrl OBLIGATORIO,
 *               oculta campos de dirección (no aplican). CEO Q1 2026-05-10.
 *
 * Issue 3 (CEO 2026-05-14): eliminado el checkbox "Sucursal Virtual" del mode='branch'.
 * El path de creación virtual es SOLO via el botón "Crear Sala Virtual" (mode='virtual').
 * Issue 2 (CEO 2026-05-14): meetingUrl es OBLIGATORIO en mode='virtual'. Sin link no
 * tiene sentido una sala virtual.
 * Issue 1 (CEO 2026-05-14): useEffect sincroniza formData.isVirtual cuando `mode` cambia
 * entre aperturas sin desmontaje del componente — evita que se muestren campos de dirección
 * en modo virtual.
 */
const AddBranchModal = ({ isOpen, onClose, companyId, onSuccess, mode = 'branch' }) => {
  // mode='virtual': isVirtual fijo en true; meetingUrl es el campo principal nuevo.
  const isVirtualMode = mode === 'virtual';

  const [formData, setFormData] = useState({
    name: '',
    isVirtual: isVirtualMode,
    address: '',
    country: '',
    state: '',
    city: '',
    phone: '',
    meetingUrl: '',
  });
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  // Issue 1: sincronizar isVirtual cuando `mode` cambia entre aperturas.
  // useState inicial solo corre al montar — si el modo cambia sin desmontar el componente,
  // formData.isVirtual quedaba stale y mostraba campos de dirección en modo virtual.
  useEffect(() => {
    setFormData(prev => ({
      ...prev,
      isVirtual: mode === 'virtual',
      // Limpiar meetingUrl al cambiar a branch para no enviar datos residuales
      meetingUrl: mode === 'virtual' ? prev.meetingUrl : '',
    }));
  }, [mode]);

  const handleChange = (e) => {
    const { name, value, type, checked } = e.target;
    setFormData(prev => ({
      ...prev,
      [name]: type === 'checkbox' ? checked : value
    }));
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');

    // Validación
    if (!formData.name.trim()) {
      setError('El nombre es requerido');
      return;
    }

    if (!formData.isVirtual && !formData.address.trim()) {
      setError('La dirección es requerida para sucursales físicas');
      return;
    }

    // Issue 2 (CEO 2026-05-14): meetingUrl es OBLIGATORIO en sala virtual. Sin link no tiene sentido.
    const meetingUrl = formData.meetingUrl.trim();
    if (isVirtualMode && !meetingUrl) {
      setError('El link de la sala es obligatorio. Ingresá la URL de Zoom, Meet o Teams.');
      return;
    }
    if (isVirtualMode && meetingUrl && !meetingUrl.startsWith('https://')) {
      setError('El link de la sala virtual debe comenzar con https://');
      return;
    }

    setLoading(true);

    try {
      const branchData = {
        name: formData.name.trim(),
        isVirtual: formData.isVirtual,
        address: formData.isVirtual ? null : formData.address,
        country: formData.country || null,
        state: formData.state || null,
        city: formData.city || null,
        phone: formData.phone || null,
        // meetingUrl: siempre se envía en mode='virtual' (obligatorio — ya validado arriba).
        ...(isVirtualMode ? { meetingUrl } : {}),
      };

      const newBranch = await ownerAPI.createBranch(branchData);

      if (onSuccess) {
        onSuccess(newBranch);
      }
      handleClose();
    } catch (err) {
      logger.error('Error creating branch', err);
      // Bug fix 2026-05-17: leer el mensaje correcto del backend (campo `message` de ApiError).
      // err.message viene del buildApiError del httpClient (usa data.error || data.message);
      // err.response?.data?.message tiene prioridad cuando viene del GlobalExceptionHandler.
      const backendMsg = err.response?.data?.message || err.message || 'Error al crear';
      setError(backendMsg);

      // Si el error es por link duplicado o URL inválida, limpiar el campo meetingUrl
      // para forzar al usuario a ingresar uno nuevo (mejor UX que mantener el rechazado).
      // El backend mantiene los datos OK; solo limpiamos el campo problemático.
      const isMeetingUrlIssue = backendMsg && (
        backendMsg.toLowerCase().includes('link') ||
        backendMsg.toLowerCase().includes('url') ||
        backendMsg.toLowerCase().includes('sala con ese')
      );
      if (isVirtualMode && isMeetingUrlIssue) {
        setFormData(prev => ({ ...prev, meetingUrl: '' }));
      }
    } finally {
      setLoading(false);
    }
  };

  const handleClose = () => {
    // Resetear usando isVirtualMode del closure actual (derivado del prop mode corriente).
    setFormData({
      name: '',
      isVirtual: isVirtualMode,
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

  const title = isVirtualMode ? 'Crear Sala Virtual' : 'Agregar Nueva Sucursal';
  const submitLabel = loading
    ? 'Creando...'
    : isVirtualMode ? 'Crear Sala Virtual' : 'Crear Sucursal';

  return (
    <div className="add-branch-modal modal-overlay" onClick={handleClose}>
      <div className="modal-content" onClick={(e) => e.stopPropagation()}>
        {/* Header */}
        <div className="modal-header">
          <h2 className="modal-title">{title}</h2>
          <button
            className="modal-close-btn"
            onClick={handleClose}
            disabled={loading}
            type="button"
            aria-label="Cerrar modal"
          >
            ×
          </button>
        </div>

        <form onSubmit={handleSubmit}>
          {/* Body */}
          <div className="modal-body">
            {error && (
              <div className="modal-error">
                {error}
              </div>
            )}

            {/* Nombre */}
            <div className="form-group">
              <label htmlFor="name" className="form-label">
                {isVirtualMode ? 'Nombre de la sala virtual' : 'Nombre de la Sucursal'}{' '}
                <span className="required">*</span>
              </label>
              <input
                type="text"
                id="name"
                name="name"
                className="form-input"
                value={formData.name}
                onChange={handleChange}
                placeholder={isVirtualMode ? 'Ej: Sala Zoom Principal' : 'Ej: Sucursal Centro'}
                disabled={loading}
                required
              />
            </div>

            {/* meetingUrl — solo en mode='virtual'.
                Issue 2 (CEO 2026-05-14): campo obligatorio con asterisco.
                Una sala virtual sin link no tiene ningún propósito. */}
            {isVirtualMode && (
              <div className="form-group">
                <label htmlFor="meetingUrl" className="form-label">
                  Link de la sala (Zoom, Meet, Teams){' '}
                  <span className="required">*</span>
                </label>
                <input
                  type="url"
                  id="meetingUrl"
                  name="meetingUrl"
                  className="form-input"
                  value={formData.meetingUrl}
                  onChange={handleChange}
                  placeholder="https://zoom.us/j/..."
                  disabled={loading}
                  required
                />
                <small className="form-help">
                  El link se incluye automáticamente en los turnos de esta sala
                  y se envía al cliente por email al confirmar la reserva.
                </small>
              </div>
            )}

            {/* Issue 3 (CEO 2026-05-14): eliminado el checkbox "Sucursal Virtual (sin dirección
                física)" que antes aparecía en mode='branch'. El camino de creación virtual es
                EXCLUSIVAMENTE via el botón "Crear Sala Virtual" → mode='virtual'. Mantener ambos
                caminos era duplicación confusa para el owner. */}

            {/* Dirección (solo si no es virtual) */}
            {!formData.isVirtual && (
              <>
                <div className="form-group">
                  <label htmlFor="address" className="form-label">
                    Dirección <span className="required">*</span>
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

            {/* Teléfono — solo en mode='branch' (sala virtual no tiene teléfono) */}
            {!isVirtualMode && (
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
          </div>

          {/* Footer */}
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
              {submitLabel}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};

export default AddBranchModal;

