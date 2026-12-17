import React, { useState, useEffect } from 'react';
import { useForm } from 'react-hook-form';
import { yupResolver } from '@hookform/resolvers/yup';
import * as yup from 'yup';
import * as invitationAPI from '../../services/api/invitationAPI';
import { ownerAPI } from '../../services/api/ownerAPI';
import { getServices, getPriceDisplay } from '../../services/api/serviceAPI'; //  V17: Para cargar servicios
import { useAuth } from '../../state/AuthContext';
import logger from '../../utils/logger';
import LoadingSpinner from '../ui/LoadingSpinner';
import './InviteProfessionalModal.css';

/**
 * Modal para invitar a un miembro al equipo (profesional o supervisor).
 *
 * Usado por el OWNER desde DashboardProfessionals.
 * El SUPERVISOR también puede abrir este modal, pero solo puede invitar
 * profesionales — la opción "Supervisor" se oculta en ese caso (Q2=B).
 *
 * Validaciones:
 * - Email es obligatorio y debe ser válido
 * - Mensaje es opcional (max 500 caracteres)
 */

const schema = yup.object().shape({
  email: yup
    .string()
    .required('El email es obligatorio')
    .email('Debe ser un email válido'),
  message: yup
    .string()
    .max(500, 'El mensaje no puede exceder 500 caracteres'),
});

const InviteProfessionalModal = ({ isOpen, onClose, companyId, onSuccess }) => {
  const { currentRole } = useAuth();

  // [Q2=B] El supervisor solo puede invitar profesionales, nunca otros supervisores.
  // Si currentRole === 'SUPERVISOR', el selector de rol se oculta y se asume PROFESSIONAL.
  const canInviteSupervisor = currentRole === 'OWNER';

  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState(null);
  const [services, setServices] = useState([]);
  const [loadingServices, setLoadingServices] = useState(false);
  const [selectedServiceIds, setSelectedServiceIds] = useState([]);
  const [professionalWillSelect, setProfessionalWillSelect] = useState(false);
  // Multi-rol: el owner puede tildar Profesional y/o Supervisor simultáneamente.
  // Estado inicial: solo PROFESSIONAL tildado (opción más común, retrocompat con invitaciones anteriores).
  // [UX-LOCK] Al menos un rol debe estar tildado — el botón "Enviar" se deshabilita si el Set está vacío.
  const [targetRoles, setTargetRoles] = useState(new Set(['PROFESSIONAL']));

  const {
    register,
    handleSubmit,
    formState: { errors },
    reset,
    watch,
  } = useForm({
    resolver: yupResolver(schema),
  });

  //  V17: Cargar servicios disponibles cuando se abre el modal
  useEffect(() => {
    if (isOpen && companyId) {
      loadServices();
    }
  }, [isOpen, companyId]);

  const loadServices = async () => {
    setLoadingServices(true);
    try {
      //  V17: Usar el endpoint de servicios (devuelve servicios de la empresa del usuario autenticado)
      const data = await getServices();
      const activeServices = data.filter(s => s.isActive);
      setServices(activeServices);
      
      //  V18: Pre-seleccionar servicios con isDefaultForNewProfessionals = true
      const defaultServiceIds = activeServices
        .filter(s => s.isDefaultForNewProfessionals === true)
        .map(s => s.id);
      
      if (defaultServiceIds.length > 0) {
        setSelectedServiceIds(defaultServiceIds);
        logger.debug('Pre-selected default services', { count: defaultServiceIds.length });
      }
    } catch (err) {
      logger.error('Error loading services', err);
    } finally {
      setLoadingServices(false);
    }
  };

  /**
   *  V17: Maneja cambio en selección de servicios.
   */
  const handleServiceToggle = (serviceId) => {
    setSelectedServiceIds(prev => {
      if (prev.includes(serviceId)) {
        return prev.filter(id => id !== serviceId);
      } else {
        return [...prev, serviceId];
      }
    });
  };

  /**
   * Maneja envío del formulario.
   */
  const onSubmit = async (data) => {
    setIsSubmitting(true);
    setError(null);

    try {
      // Multi-rol: se envía targetRoles (array) al backend.
      // targetRole legacy se sigue enviando para retrocompat con versiones del backend sin soporte multi-rol.
      // Si el supervisor invita (no puede invitar supervisores), forzar solo PROFESSIONAL.
      const rolesArray = canInviteSupervisor
        ? Array.from(targetRoles)
        : ['PROFESSIONAL'];

      const invitationData = {
        ...data,
        serviceIds: professionalWillSelect ? [] : selectedServiceIds, //  V17: Cambiado de qualificationIds a serviceIds
        professionalWillSelectServices: professionalWillSelect, //  V17: Cambiado de professionalWillSelectQualifications
        // [Q3=A] targetRole legacy: primer rol de la selección (retrocompat con backend anterior).
        targetRole: rolesArray[0],
        // Multi-rol: lista completa de roles seleccionados.
        targetRoles: rolesArray,
      };
      
      const invitation = await invitationAPI.default.inviteProfessional(companyId, invitationData);
      
      // Resetear estado
      reset();
      setSelectedServiceIds([]); //  V17: Cambiado de selectedQualificationIds
      setProfessionalWillSelect(false);
      onSuccess(invitation);
      onClose();
    } catch (err) {
      logger.error('Error al enviar invitación', err);
      
      // Extraer mensaje de error del backend
      let errorMessage = 'Error al enviar la invitación';
      let errorType = null;
      
      if (err.response?.data?.message) {
        errorMessage = err.response.data.message;
        errorType = err.response.data.details?.errorType;
      } else if (err.message) {
        errorMessage = err.message;
      }
      
      // Clasificar el tipo de error para mostrar un icono apropiado.
      // USUARIO_NO_ENCONTRADO ya no aplica (Caso B: se envía email aunque no tenga cuenta).
      let errorIcon = ''; // Por defecto warning

      if (errorType === 'AUTO_INVITACION') {
        errorIcon = '';
      } else if (errorType === 'YA_EN_EMPRESA') {
        errorIcon = 'ℹ';
      }

      setError(errorIcon + ' ' + errorMessage);
    } finally {
      setIsSubmitting(false);
    }
  };

  /**
   * Maneja cierre del modal.
   */
  const handleClose = () => {
    if (!isSubmitting) {
      reset();
      setError(null);
      setSelectedServiceIds([]); //  V17: Cambiado de selectedQualificationIds
      setProfessionalWillSelect(false);
      setTargetRoles(new Set(['PROFESSIONAL']));
      onClose();
    }
  };

  if (!isOpen) return null;

  return (
    <div className="invite-professional-modal modal-overlay" onClick={handleClose}>
      <div className="modal-content" onClick={(e) => e.stopPropagation()}>
        {/* Header */}
        <div className="modal-header">
          {/* [UX-LOCK] Título dinámico según si el invitante puede elegir rol.
              El supervisor siempre ve "Invitar Profesional" porque es la única opción disponible. */}
          <h2 className="modal-title">
            {canInviteSupervisor ? 'Invitar miembro al equipo' : 'Invitar Profesional'}
          </h2>
          <button
            className="modal-close-btn"
            onClick={handleClose}
            disabled={isSubmitting}
            type="button"
          >
            ×
          </button>
        </div>

        <form onSubmit={handleSubmit(onSubmit)}>
          {/* Body */}
          <div className="modal-body">
            {error && (
              <div className="modal-error">
                {error}
              </div>
            )}

            {/* Email */}
            <div className="form-group">
              <label htmlFor="email" className="form-label">
                Email del profesional <span className="required">*</span>
              </label>
              <input
                id="email"
                type="email"
                className={`form-input ${errors.email ? 'form-input-error' : ''}`}
                placeholder="profesional@ejemplo.com"
                {...register('email')}
                disabled={isSubmitting}
              />
              {errors.email && (
                <span className="form-error">{errors.email.message}</span>
              )}
              <small className="form-help">
                Si no tiene cuenta en VINDA, recibirá un email para crear una. La invitación quedará guardada y aparecerá al registrarse.
              </small>
            </div>

            {/* Mensaje */}
            <div className="form-group">
              <label htmlFor="message" className="form-label">
                Mensaje personalizado (opcional)
              </label>
              <textarea
                id="message"
                className={`form-textarea ${errors.message ? 'form-input-error' : ''}`}
                placeholder="Escribe un mensaje personalizado para el profesional..."
                rows={4}
                {...register('message')}
                disabled={isSubmitting}
              />
              {errors.message && (
                <span className="form-error">{errors.message.message}</span>
              )}
            </div>

            {/* Selector de rol — solo visible para el OWNER (Q2=B: supervisor solo invita profesionales).
                Multi-rol: el owner puede tildar uno o ambos roles simultáneamente.
                El botón "Enviar" se deshabilita si ningún rol está tildado. */}
            {canInviteSupervisor && (
              <div className="form-group">
                <label className="form-label">
                  ¿Qué rol tendrá esta persona?
                </label>
                <p className="ipm-role-hint">Podés seleccionar uno o ambos.</p>
                <div className="ipm-role-selector" role="group" aria-label="Rol del nuevo miembro">
                  <label
                    className={`ipm-role-option${targetRoles.has('PROFESSIONAL') ? ' ipm-role-option--selected' : ''}`}
                    htmlFor="role-professional"
                  >
                    <input
                      type="checkbox"
                      id="role-professional"
                      value="PROFESSIONAL"
                      checked={targetRoles.has('PROFESSIONAL')}
                      onChange={() => {
                        setTargetRoles(prev => {
                          const next = new Set(prev);
                          if (next.has('PROFESSIONAL')) {
                            next.delete('PROFESSIONAL');
                          } else {
                            next.add('PROFESSIONAL');
                          }
                          return next;
                        });
                      }}
                      disabled={isSubmitting}
                      className="ipm-role-radio"
                      aria-label="Rol Profesional"
                    />
                    <span className="ipm-role-content">
                      <strong className="ipm-role-title">Profesional</strong>
                      <span className="ipm-role-desc">
                        Puede recibir turnos de clientes y gestionar su agenda.
                      </span>
                    </span>
                  </label>
                  <label
                    className={`ipm-role-option${targetRoles.has('SUPERVISOR') ? ' ipm-role-option--selected' : ''}`}
                    htmlFor="role-supervisor"
                  >
                    <input
                      type="checkbox"
                      id="role-supervisor"
                      value="SUPERVISOR"
                      checked={targetRoles.has('SUPERVISOR')}
                      onChange={() => {
                        setTargetRoles(prev => {
                          const next = new Set(prev);
                          if (next.has('SUPERVISOR')) {
                            next.delete('SUPERVISOR');
                          } else {
                            next.add('SUPERVISOR');
                          }
                          return next;
                        });
                      }}
                      disabled={isSubmitting}
                      className="ipm-role-radio"
                      aria-label="Rol Supervisor"
                    />
                    <span className="ipm-role-content">
                      {/* EJE 18 (V1.0 Laura — 2026-05-22): label visible "Coordinador/a";
                          el enum SUPERVISOR del backend permanece intacto. Aria-label, value y
                          checked={targetRoles.has('SUPERVISOR')} arriba siguen usando el código
                          del enum — son lógica, no UI. Solo el texto al owner cambia. */}
                      <strong className="ipm-role-title">Coordinador/a</strong>
                      <span className="ipm-role-desc">
                        Ayuda a gestionar el negocio (confirmar reservas, atender clientes por WhatsApp, coordinar pagos) sin atender turnos. Solo el dueño puede crear coordinadores.
                      </span>
                    </span>
                  </label>
                </div>
                {/* Mensaje de validación cuando no hay rol seleccionado */}
                {canInviteSupervisor && targetRoles.size === 0 && (
                  <span className="form-error">Seleccioná al menos un rol.</span>
                )}
              </div>
            )}

            {/*  V17: Servicios */}
            <div className="form-group">
              <label className="form-label">
                Servicios del profesional
              </label>
              
              <div className="form-checkbox ipm-checkbox-row">
                <input
                  type="checkbox"
                  id="professionalWillSelect"
                  checked={professionalWillSelect}
                  onChange={(e) => {
                    setProfessionalWillSelect(e.target.checked);
                    if (e.target.checked) {
                      setSelectedServiceIds([]);
                    }
                  }}
                  disabled={isSubmitting}
                />
                <label htmlFor="professionalWillSelect" className="ipm-checkbox-label">
                  <strong>El profesional seleccionará sus propios servicios</strong>
                  <br />
                  <small className="ipm-checkbox-hint">
                    Si está marcado, el profesional elegirá sus servicios al aceptar la invitación.
                  </small>
                </label>
              </div>

              {!professionalWillSelect && (
                <>
                  {loadingServices ? (
                    <div className="ipm-loading-center">
                      <LoadingSpinner size="sm" />
                    </div>
                  ) : services.length === 0 ? (
                    <p className="ipm-empty-msg">
                      No hay servicios disponibles. Crea servicios en la sección "Servicios" primero.
                    </p>
                  ) : (
                    <div className="ipm-services-list">
                      {services.map(service => (
                        <div key={service.id} className="form-checkbox ipm-service-checkbox-row">
                          <input
                            type="checkbox"
                            id={`service-${service.id}`}
                            checked={selectedServiceIds.includes(service.id)}
                            onChange={() => handleServiceToggle(service.id)}
                            disabled={isSubmitting}
                          />
                          <label htmlFor={`service-${service.id}`} className="ipm-service-label">
                            <strong>{service.name}</strong>
                            {service.description && (
                              <div className="ipm-service-desc">{service.description}</div>
                            )}
                            <div className="ipm-service-meta">
                              {/* service.price eliminado en Bloque A backend — usar prices[] */}
                              {service.durationMinutes} min {getPriceDisplay(service.prices) !== 'Precio a consultar' ? `- ${getPriceDisplay(service.prices)}` : ''}
                            </div>
                          </label>
                        </div>
                      ))}
                    </div>
                  )}
                  {selectedServiceIds.length > 0 && (
                    <small className="ipm-selected-count">
                       {selectedServiceIds.length} servicio{selectedServiceIds.length !== 1 ? 's' : ''} seleccionado{selectedServiceIds.length !== 1 ? 's' : ''}
                    </small>
                  )}
                </>
              )}
            </div>
          </div>

          {/* Footer */}
          <div className="modal-footer">
            <button
              type="button"
              className="btn btn-secondary"
              onClick={handleClose}
              disabled={isSubmitting}
            >
              Cancelar
            </button>
            <button
              type="submit"
              className="btn btn-primary"
              // [UX-LOCK] Deshabilitar si está enviando O si el owner no seleccionó ningún rol.
              // El supervisor nunca llega a este estado (canInviteSupervisor=false → roles=['PROFESSIONAL'] forzado).
              disabled={isSubmitting || (canInviteSupervisor && targetRoles.size === 0)}
              title={canInviteSupervisor && targetRoles.size === 0 ? 'Seleccioná al menos un rol antes de enviar' : undefined}
            >
              {isSubmitting ? 'Enviando...' : 'Enviar Invitación'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};

export default InviteProfessionalModal;
