import React, { useState, useEffect } from 'react';
import { format } from 'date-fns';
import CancelAppointmentModal from './CancelAppointmentModal';
import RescheduleAppointmentModal from './RescheduleAppointmentModal';
import { showConfirm } from '../../utils/showConfirm';
import logger from '../../utils/logger';
import './EventModal.css';

const EventModal = ({ slot, onClose, onSave, onDelete, mode = 'view', onCancel, onReschedule }) => {
  // mode: 'view' | 'create' | 'edit'
  const isCreateMode = mode === 'create';
  const isEditMode = mode === 'edit';
  const isViewMode = mode === 'view';
  
  // Estado para los modales de confirmación
  const [showCancelModal, setShowCancelModal] = useState(false);
  const [showRescheduleModal, setShowRescheduleModal] = useState(false);
  const [cancelLoading, setCancelLoading] = useState(false);


  //  FIX: Normalizar profesionales desde múltiples fuentes posibles
  const normalizeProfessionals = (slotData) => {
    if (!slotData) return [];
    
    // 1. assignedProfessionalNames (nuevo campo del backend)
    if (slotData.assignedProfessionalNames && slotData.assignedProfessionalNames.length > 0) {
      return slotData.assignedProfessionalNames;
    }
    // 2. professionals (legacy/alternativo)
    if (slotData.professionals && slotData.professionals.length > 0) {
      return slotData.professionals;
    }
    // 3. professionalName (singular, para compatibilidad)
    if (slotData.professionalName) {
      return [slotData.professionalName];
    }
    
    return [];
  };

  // Form state (incluye startAt y minHoursBeforeCancel para aviso pre-cancelación - Fase 4A)
  const [formData, setFormData] = useState({
    client: slot?.client || slot?.clientName || '',
    email: slot?.email || '',
    service: slot?.service || '',
    date: slot?.date || format(new Date(), 'yyyy-MM-dd'),
    start: slot?.start || slot?.startTime || '09:00',
    end: slot?.end || slot?.endTime || '10:00',
    status: slot?.status || 'Confirmado',
    recurrence: slot?.recurrence || null,
    companyId: slot?.companyId ?? null,
    companyName: slot?.companyName || 'Vinda S.A.',
    branchName: slot?.branchName || 'Sucursal Centro',
    branchAddress: slot?.branchAddress || 'Av. Corrientes 1234, CABA',
    roomNumber: slot?.roomNumber || slot?.roomName || '1',
    professionals: normalizeProfessionals(slot),
    startAt: slot?.startAt ?? (slot?.date && (slot?.start || slot?.startTime) ? `${slot.date}T${(slot.start || slot.startTime).toString().substring(0, 5)}:00` : null),
    minHoursBeforeCancel: slot?.minHoursBeforeCancel ?? null,
  });

  const [errors, setErrors] = useState({});
  const [currentMode, setCurrentMode] = useState(mode);

  // Close on ESC key
  useEffect(() => {
    const handleEscape = (e) => {
      if (e.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', handleEscape);
    return () => document.removeEventListener('keydown', handleEscape);
  }, [onClose]);

  const handleChange = (e) => {
    const { name, value } = e.target;
    setFormData(prev => ({ ...prev, [name]: value }));
    // Clear error for this field
    if (errors[name]) {
      setErrors(prev => ({ ...prev, [name]: null }));
    }
  };

  const validateForm = () => {
    const newErrors = {};

    if (!formData.client.trim()) {
      newErrors.client = 'Nombre del cliente es requerido';
    }

    if (!formData.email.trim()) {
      newErrors.email = 'Email es requerido';
    } else if (!/\S+@\S+\.\S+/.test(formData.email)) {
      newErrors.email = 'Email inválido';
    }

    if (!formData.service.trim()) {
      newErrors.service = 'Servicio es requerido';
    }

    if (!formData.start || !formData.end) {
      newErrors.time = 'Horario inválido';
    } else {
      const startMinutes = timeToMinutes(formData.start);
      const endMinutes = timeToMinutes(formData.end);
      if (endMinutes <= startMinutes) {
        newErrors.time = 'La hora de fin debe ser posterior a la de inicio';
      }
    }

    setErrors(newErrors);
    return Object.keys(newErrors).length === 0;
  };

  const timeToMinutes = (time) => {
    const [hours, minutes] = time.split(':').map(Number);
    return hours * 60 + minutes;
  };

  const handleSave = () => {
    if (!validateForm()) return;

    const eventData = {
      id: slot?.id || `new-${Date.now()}`,
      ...formData,
    };

    onSave(eventData, isCreateMode ? 'create' : 'edit');
    onClose();
  };

  const handleDelete = async () => {
    if (await showConfirm('¿Estás seguro de que querés cancelar este turno?', { title: 'Cancelar turno', confirmText: 'Cancelar turno', danger: true })) {
      onDelete(slot.id);
      onClose();
    }
  };

  const handleEdit = () => {
    setCurrentMode('edit');
  };
  
  // Handlers para los modales de confirmación
  const handleCancelClick = () => {
    setShowCancelModal(true);
  };

  const handleCancelConfirm = async (cancellationReason) => {
    if (!onCancel) {
      logger.warn('[EventModal] onCancel handler not provided');
      return;
    }

    try {
      setCancelLoading(true);
      await onCancel(slot, cancellationReason);
      setShowCancelModal(false);
      onClose(); // Cerrar el modal principal después de cancelar
    } catch (error) {
      logger.error('[EventModal] Error canceling appointment', error);
      // El error ya debería mostrarse en el handler padre
    } finally {
      setCancelLoading(false);
    }
  };

  const handleRescheduleClick = () => {
    setShowRescheduleModal(true);
  };

  const handleRescheduleConfirm = () => {
    setShowRescheduleModal(false);
    if (onReschedule) {
      onReschedule(slot);
    }
    onClose(); // Cerrar el modal principal
  };

  const duration = Math.abs(timeToMinutes(formData.end) - timeToMinutes(formData.start));

  //  Detectar si es turno grupal Y tiene datos de capacidad (desde backend o slot)
  const hasCapacityData = (slot?.maxCapacity && slot?.maxCapacity > 1) || 
                          (slot?.currentParticipants && slot?.currentParticipants > 0);
  const showClientsButton = slot?.clientNames && Array.isArray(slot.clientNames) && slot.clientNames.length > 0;
  const [showClients, setShowClients] = useState(false);


  const renderViewMode = () => (
    <>
      <div className="event-modal-body">
        {/* Date & Time */}
        <div className="event-modal-section">
          <div className="event-modal-section-title">Fecha y Hora</div>
          <div className="event-modal-row">
            <div className="event-modal-icon"></div>
            <div className="event-modal-content">
              <span className="event-modal-label">Fecha</span>
              <span className="event-modal-value">{format(new Date(formData.date), 'dd/MM/yyyy')}</span>
            </div>
          </div>
          <div className="event-modal-row">
            <div className="event-modal-icon"></div>
            <div className="event-modal-content">
              <span className="event-modal-label">Horario</span>
              <span className="event-modal-value">
                {formData.start} - {formData.end}
              </span>
            </div>
          </div>
          <div className="event-modal-row">
            <div className="event-modal-icon"></div>
            <div className="event-modal-content">
              <span className="event-modal-label">Duración</span>
              <span className="event-modal-value">{duration} minutos</span>
            </div>
          </div>
        </div>

        <div className="event-modal-divider" />

        {/* Client info */}
        <div className="event-modal-section">
          <div className="event-modal-section-title">Información del Cliente</div>
          <div className="event-modal-row">
            <div className="event-modal-icon"></div>
            <div className="event-modal-content">
              <span className="event-modal-label">Nombre</span>
              <span className="event-modal-value">{formData.client}</span>
            </div>
          </div>
          <div className="event-modal-row">
            <div className="event-modal-icon"></div>
            <div className="event-modal-content">
              <span className="event-modal-label">Email</span>
              <span className="event-modal-value event-modal-value-small">{formData.email}</span>
            </div>
          </div>
        </div>

        <div className="event-modal-divider" />

        {/* Company/Branch/Room info */}
        <div className="event-modal-section">
          <div className="event-modal-section-title">Información de la Sede</div>
          <div className="event-modal-row">
            <div className="event-modal-icon"></div>
            <div className="event-modal-content">
              <span className="event-modal-label">Empresa</span>
              <span className="event-modal-value">{formData.companyName}</span>
            </div>
          </div>
          <div className="event-modal-row">
            <div className="event-modal-icon"></div>
            <div className="event-modal-content">
              <span className="event-modal-label">Sucursal</span>
              <span className="event-modal-value">{formData.branchName}</span>
            </div>
          </div>
          <div className="event-modal-row">
            <div className="event-modal-icon"></div>
            <div className="event-modal-content">
              <span className="event-modal-label">Dirección</span>
              <span className="event-modal-value event-modal-value-small">{formData.branchAddress}</span>
            </div>
          </div>
          <div className="event-modal-row">
            <div className="event-modal-icon"></div>
            <div className="event-modal-content">
              <span className="event-modal-label">Sala</span>
              <span className="event-modal-value">Sala {formData.roomNumber}</span>
            </div>
          </div>
        </div>

        <div className="event-modal-divider" />

        {/* Professionals */}
        <div className="event-modal-section">
          <div className="event-modal-section-title">Profesionales</div>
          {formData.professionals && formData.professionals.length > 0 ? (
            formData.professionals.map((prof, idx) => (
              <div key={idx} className="event-modal-row">
                <div className="event-modal-icon"></div>
                <div className="event-modal-content">
                  <span className="event-modal-value">{prof}</span>
                </div>
              </div>
            ))
          ) : (
            <div className="event-modal-row">
              <div className="event-modal-icon"></div>
              <div className="event-modal-content">
                <span className="event-modal-value">Reserva de espacio</span>
              </div>
            </div>
          )}
        </div>

        <div className="event-modal-divider" />

        {/* Service */}
        <div className="event-modal-section">
          <div className="event-modal-section-title">Servicio</div>
          <div className="event-modal-row">
            <div className="event-modal-content">
              <span className="event-modal-value">{formData.service}</span>
            </div>
          </div>
        </div>

        {/* Capacity (solo si hay datos) */}
        {hasCapacityData && (
          <>
            <div className="event-modal-divider" />
            <div className="event-modal-section">
              <div className="event-modal-section-title">Capacidad</div>
              <div className="event-modal-row">
                <div className="event-modal-icon"></div>
                <div className="event-modal-content">
                  <span className="event-modal-label">Ocupación</span>
                  <span className="event-modal-value">
                    {slot.currentParticipants || 0} / {slot.maxCapacity} personas
                  </span>
                </div>
              </div>
              {showClientsButton && (
                <div className="event-modal-row">
                  <button
                    className="event-modal-btn event-modal-btn-link em-btn--mt"
                    onClick={() => setShowClients(!showClients)}
                  >
                    {showClients ? 'Ocultar Clientes' : 'Ver Clientes'} ({slot.clientNames.length})
                  </button>
                </div>
              )}
              {showClients && slot.clientNames && (
                <div className="em-clients-list">
                  {slot.clientNames.map((clientName, idx) => (
                    <div key={idx} style={{ padding: '8px 0', borderTop: idx > 0 ? '1px solid #e5e7eb' : 'none' }}>
                      <span className="em-clients-list__icon"></span> {clientName}
                    </div>
                  ))}
                </div>
              )}
            </div>
          </>
        )}
      </div>

      <div className="event-modal-footer">
        <button className="event-modal-btn event-modal-btn-secondary" onClick={handleRescheduleClick}>
          Cambiar turno
        </button>
        <button className="event-modal-btn event-modal-btn-danger" onClick={handleCancelClick}>
          Cancelar Turno
        </button>
      </div>
    </>
  );

  const renderFormMode = () => (
    <>
      <div className="event-modal-body">
        <form className="event-modal-form">
          {/* Client Name */}
          <div className="event-modal-form-group">
            <label htmlFor="client" className="event-modal-label">
              Nombre del Cliente *
            </label>
            <input
              type="text"
              id="client"
              name="client"
              value={formData.client}
              onChange={handleChange}
              className={`event-modal-input ${errors.client ? 'error' : ''}`}
              placeholder="Ej: Juan Pérez"
            />
            {errors.client && <span className="event-modal-error">{errors.client}</span>}
          </div>

          {/* Email */}
          <div className="event-modal-form-group">
            <label htmlFor="email" className="event-modal-label">
              Email *
            </label>
            <input
              type="email"
              id="email"
              name="email"
              value={formData.email}
              onChange={handleChange}
              className={`event-modal-input ${errors.email ? 'error' : ''}`}
              placeholder="ejemplo@mail.com"
            />
            {errors.email && <span className="event-modal-error">{errors.email}</span>}
          </div>

          {/* Service */}
          <div className="event-modal-form-group">
            <label htmlFor="service" className="event-modal-label">
              Servicio *
            </label>
            <input
              type="text"
              id="service"
              name="service"
              value={formData.service}
              onChange={handleChange}
              className={`event-modal-input ${errors.service ? 'error' : ''}`}
              placeholder="Ej: Consulta, Sesión, etc."
            />
            {errors.service && <span className="event-modal-error">{errors.service}</span>}
          </div>

          {/* Date */}
          <div className="event-modal-form-group">
            <label htmlFor="date" className="event-modal-label">
              Fecha *
            </label>
            <input
              type="date"
              id="date"
              name="date"
              value={formData.date}
              onChange={handleChange}
              className="event-modal-input"
            />
          </div>

          {/* Time Range */}
          <div className="event-modal-form-row">
            <div className="event-modal-form-group">
              <label htmlFor="start" className="event-modal-label">
                Hora Inicio *
              </label>
              <input
                type="time"
                id="start"
                name="start"
                value={formData.start}
                onChange={handleChange}
                className={`event-modal-input ${errors.time ? 'error' : ''}`}
              />
            </div>

            <div className="event-modal-form-group">
              <label htmlFor="end" className="event-modal-label">
                Hora Fin *
              </label>
              <input
                type="time"
                id="end"
                name="end"
                value={formData.end}
                onChange={handleChange}
                className={`event-modal-input ${errors.time ? 'error' : ''}`}
              />
            </div>
          </div>
          {errors.time && <span className="event-modal-error">{errors.time}</span>}

          {/* Duration display */}
          <div className="event-modal-duration-display">
            Duración: <strong>{duration} minutos</strong>
          </div>

          {/* Status */}
          <div className="event-modal-form-group">
            <label htmlFor="status" className="event-modal-label">
              Estado
            </label>
            <select
              id="status"
              name="status"
              value={formData.status}
              onChange={handleChange}
              className="event-modal-input"
            >
              <option value="Confirmado">Confirmado</option>
              <option value="Pendiente">Pendiente</option>
              <option value="Cancelado">Cancelado</option>
            </select>
          </div>

          {/* Company/Branch/Room */}
          <div className="event-modal-form-group">
            <label htmlFor="companyName" className="event-modal-label">
              Empresa
            </label>
            <input
              type="text"
              id="companyName"
              name="companyName"
              value={formData.companyName}
              onChange={handleChange}
              className="event-modal-input"
              placeholder="Nombre de la empresa"
            />
          </div>

          <div className="event-modal-form-group">
            <label htmlFor="branchName" className="event-modal-label">
              Sucursal
            </label>
            <input
              type="text"
              id="branchName"
              name="branchName"
              value={formData.branchName}
              onChange={handleChange}
              className="event-modal-input"
              placeholder="Nombre de la sucursal"
            />
          </div>

          <div className="event-modal-form-group">
            <label htmlFor="branchAddress" className="event-modal-label">
              Dirección
            </label>
            <input
              type="text"
              id="branchAddress"
              name="branchAddress"
              value={formData.branchAddress}
              onChange={handleChange}
              className="event-modal-input"
              placeholder="Dirección de la sucursal"
            />
          </div>

          <div className="event-modal-form-group">
            <label htmlFor="roomNumber" className="event-modal-label">
              Número de Sala
            </label>
            <input
              type="text"
              id="roomNumber"
              name="roomNumber"
              value={formData.roomNumber}
              onChange={handleChange}
              className="event-modal-input"
              placeholder="Ej: 1, 2, A, B"
            />
          </div>

          {/* Professionals (simple textarea for now) */}
          <div className="event-modal-form-group">
            <label htmlFor="professionals" className="event-modal-label">
              Profesionales (separados por coma)
            </label>
            <input
              type="text"
              id="professionals"
              name="professionals"
              value={formData.professionals.join(', ')}
              onChange={(e) => {
                const profs = e.target.value.split(',').map(p => p.trim()).filter(Boolean);
                setFormData(prev => ({ ...prev, professionals: profs }));
              }}
              className="event-modal-input"
              placeholder="Dr. Juan Pérez, Dra. María García"
            />
          </div>

          {/* Recurrence */}
          <div className="event-modal-form-group">
            <label className="event-modal-label event-modal-checkbox-label">
              <input
                type="checkbox"
                checked={!!formData.recurrence}
                onChange={(e) => {
                  if (e.target.checked) {
                    setFormData(prev => ({
                      ...prev,
                      recurrence: { type: 'weekly', interval: 1, until: null }
                    }));
                  } else {
                    setFormData(prev => ({ ...prev, recurrence: null }));
                  }
                }}
              />
              Repetir evento
            </label>
          </div>

          {formData.recurrence && (
            <div className="event-modal-recurrence-panel">
              <div className="event-modal-form-group">
                <label htmlFor="recurrence-type" className="event-modal-label">
                  Frecuencia
                </label>
                <select
                  id="recurrence-type"
                  value={formData.recurrence.type}
                  onChange={(e) => {
                    setFormData(prev => ({
                      ...prev,
                      recurrence: { ...prev.recurrence, type: e.target.value }
                    }));
                  }}
                  className="event-modal-input"
                >
                  <option value="daily">Diario</option>
                  <option value="weekly">Semanal</option>
                  <option value="monthly">Mensual</option>
                </select>
              </div>

              <div className="event-modal-form-group">
                <label htmlFor="recurrence-until" className="event-modal-label">
                  Hasta (opcional)
                </label>
                <input
                  type="date"
                  id="recurrence-until"
                  value={formData.recurrence.until || ''}
                  onChange={(e) => {
                    setFormData(prev => ({
                      ...prev,
                      recurrence: { ...prev.recurrence, until: e.target.value || null }
                    }));
                  }}
                  className="event-modal-input"
                />
              </div>
            </div>
          )}
        </form>
      </div>

      <div className="event-modal-footer">
        <button className="event-modal-btn event-modal-btn-secondary" onClick={onClose}>
          Cancelar
        </button>
        <button className="event-modal-btn event-modal-btn-primary" onClick={handleSave}>
          {isCreateMode ? 'Crear Turno' : 'Guardar Cambios'}
        </button>
      </div>
    </>
  );

  const getModalTitle = () => {
    if (currentMode === 'create') return 'Nuevo Turno';
    if (currentMode === 'edit') return 'Editar Turno';
    return formData.service || 'Turno Reservado';
  };

  return (
    <div 
      className="event-modal-overlay" 
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-labelledby="modal-title"
    >
      <div 
        className="event-modal" 
        onClick={(e) => e.stopPropagation()}
        role="document"
      >
        <div className="event-modal-header">
          <div className="event-modal-header-content">
            <h3 id="modal-title" className="event-modal-title">
              {getModalTitle()}
            </h3>
          </div>
          <button 
            className="event-modal-close" 
            onClick={onClose}
            aria-label="Cerrar modal"
          >
            ×
          </button>
        </div>
        
        {currentMode === 'view' ? renderViewMode() : renderFormMode()}
      </div>
      
      {/* Modales de confirmación */}
      <CancelAppointmentModal
        isOpen={showCancelModal}
        onClose={() => setShowCancelModal(false)}
        onConfirm={handleCancelConfirm}
        appointment={formData}
        loading={cancelLoading}
      />
      
      <RescheduleAppointmentModal
        isOpen={showRescheduleModal}
        onClose={() => setShowRescheduleModal(false)}
        onConfirm={handleRescheduleConfirm}
        appointment={formData}
      />
    </div>
  );
};

export default EventModal;

