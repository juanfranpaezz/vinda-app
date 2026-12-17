/**
 * Jerarquía de errores tipados para el sistema de appointments.
 *
 * Proporciona errores estructurados con:
 * - Códigos de error específicos
 * - Mensajes contextuales
 * - Información adicional (details)
 * - Flags de recuperabilidad
 *
 * @module AppointmentErrors
 */

import logger from '../logger';

/**
 * Clase base para todos los errores de appointments.
 * 
 * Características:
 * - Extiende Error nativo
 * - Código de error para identificación
 * - Details para información adicional
 * - Flag isRecoverable para UI
 */
export class AppointmentError extends Error {
  constructor(message, code, details = {}) {
    super(message);
    this.name = 'AppointmentError';
    this.code = code;
    this.details = details;
    this.isRecoverable = true; // Por defecto, los errores son recuperables
    this.timestamp = new Date().toISOString();
    
    // Mantener stack trace correcto
    if (Error.captureStackTrace) {
      Error.captureStackTrace(this, AppointmentError);
    }
  }

  /**
   * Convierte el error a un objeto serializable.
   * Útil para logging o enviar al backend.
   */
  toJSON() {
    return {
      name: this.name,
      message: this.message,
      code: this.code,
      details: this.details,
      isRecoverable: this.isRecoverable,
      timestamp: this.timestamp,
    };
  }
}

/**
 * Error de validación (datos inválidos).
 * 
 * Se lanza cuando los datos del appointment no pasan validación:
 * - Campos faltantes
 * - Formatos incorrectos
 * - Valores fuera de rango
 * 
 * @example
 * throw new ValidationError('La fecha de inicio debe ser anterior a la fecha de fin', 'INVALID_DATE_RANGE', {
 *   field: 'startAt',
 *   value: startAt,
 *   constraint: 'startAt < endAt'
 * });
 */
export class ValidationError extends AppointmentError {
  constructor(message, field = null, value = null, constraint = null) {
    super(
      message || `Error de validación${field ? ` en ${field}` : ''}`,
      'VALIDATION_ERROR',
      {
        field,
        value,
        constraint,
      }
    );
    this.name = 'ValidationError';
  }
}

/**
 * Error de conflicto (overlap con otro appointment).
 * 
 * Se lanza cuando se intenta crear un appointment que se superpone
 * con otro existente.
 * 
 * @example
 * throw new ConflictError('Este horario ya está ocupado', conflictingAppointment, {
 *   conflictingStart: conflictingAppointment.startAt,
 *   conflictingEnd: conflictingAppointment.endAt,
 * });
 */
export class ConflictError extends AppointmentError {
  constructor(message, conflictingAppointment = null, additionalDetails = {}) {
    super(
      message || 'Este horario ya está ocupado',
      'CONFLICT_ERROR',
      {
        conflictingAppointment,
        conflictingStart: conflictingAppointment?.startAt,
        conflictingEnd: conflictingAppointment?.endAt,
        ...additionalDetails,
      }
    );
    this.name = 'ConflictError';
  }
}

/**
 * Error de disponibilidad (slot no disponible).
 * 
 * Se lanza cuando se intenta crear un appointment en un slot
 * que no está disponible (fuera de horarios de trabajo, etc.).
 * 
 * @example
 * throw new AvailabilityError('El horario seleccionado no está disponible', {
 *   requestedTime: '2024-12-30T10:00:00',
 *   reason: 'OUTSIDE_BUSINESS_HOURS',
 * });
 */
export class AvailabilityError extends AppointmentError {
  constructor(message, requestedTime = null, reason = null) {
    super(
      message || 'El horario seleccionado no está disponible',
      'AVAILABILITY_ERROR',
      {
        requestedTime,
        reason, // 'OUTSIDE_BUSINESS_HOURS', 'NO_SLOTS_AVAILABLE', etc.
      }
    );
    this.name = 'AvailabilityError';
  }
}

/**
 * Error de permisos (usuario no autorizado).
 * 
 * Se lanza cuando el usuario intenta realizar una acción
 * para la cual no tiene permisos.
 * 
 * @example
 * throw new PermissionError('No tienes permisos para crear appointments en esta empresa', {
 *   requiredRole: 'PROFESSIONAL',
 *   userRole: 'CLIENT',
 * });
 */
export class PermissionError extends AppointmentError {
  constructor(message, requiredRole = null, userRole = null) {
    super(
      message || 'No tienes permisos para realizar esta acción',
      'PERMISSION_ERROR',
      {
        requiredRole,
        userRole,
      }
    );
    this.name = 'PermissionError';
    this.isRecoverable = false; // Errores de permisos no son recuperables sin cambiar rol
  }
}

/**
 * Error de tiempo mínimo (violación de política).
 * 
 * Se lanza cuando se intenta modificar/cancelar un appointment
 * demasiado cerca de su hora de inicio (viola minHoursBeforeChange).
 * 
 * @example
 * throw new MinNoticeViolationError('No puedes modificar este turno porque quedan menos de 24 horas', {
 *   hoursRemaining: 12,
 *   limitHours: 24,
 * });
 */
export class MinNoticeViolationError extends AppointmentError {
  constructor(message, hoursRemaining = null, limitHours = null) {
    super(
      message || 'No puedes modificar este turno porque quedan menos horas de las requeridas',
      'MIN_NOTICE_VIOLATION',
      {
        hoursRemaining,
        limitHours,
      }
    );
    this.name = 'MinNoticeViolationError';
  }
}

/**
 * Error de red (fallo de comunicación con backend).
 * 
 * Se lanza cuando hay problemas de red o el backend no responde.
 * 
 * @example
 * throw new NetworkError('Error de conexión con el servidor', {
 *   endpoint: '/api/appointments',
 *   status: 500,
 * });
 */
export class NetworkError extends AppointmentError {
  constructor(message, endpoint = null, status = null) {
    super(
      message || 'Error de conexión con el servidor',
      'NETWORK_ERROR',
      {
        endpoint,
        status,
      }
    );
    this.name = 'NetworkError';
    this.isRecoverable = true; // Errores de red pueden resolverse reintentando
  }
}

/**
 * Error de autenticación (sesión expirada o inválida).
 * 
 * Se lanza cuando el token JWT expiró o es inválido.
 * 
 * @example
 * throw new AuthenticationError('Tu sesión ha expirado', {
 *   shouldLogout: true,
 * });
 */
export class AuthenticationError extends AppointmentError {
  constructor(message, shouldLogout = false) {
    super(
      message || 'Tu sesión ha expirado. Por favor, inicia sesión nuevamente',
      'AUTHENTICATION_ERROR',
      {
        shouldLogout,
      }
    );
    this.name = 'AuthenticationError';
    this.isRecoverable = false; // Requiere re-autenticación
  }
}

/**
 * Error genérico del servidor (500, etc.).
 * 
 * Se lanza cuando el backend retorna un error no categorizado.
 * 
 * @example
 * throw new ServerError('Error interno del servidor', {
 *   status: 500,
 *   originalError: error,
 * });
 */
export class ServerError extends AppointmentError {
  constructor(message, status = null, originalError = null) {
    super(
      message || 'Error interno del servidor',
      'SERVER_ERROR',
      {
        status,
        originalError: originalError?.message || originalError,
      }
    );
    this.name = 'ServerError';
    this.isRecoverable = true; // Puede ser temporal
  }
}

/**
 * Helper para convertir errores de API a errores tipados.
 * 
 * Analiza la respuesta del backend y crea el error apropiado.
 * 
 * @param {Error} error - Error original de la API
 * @param {Object} context - Contexto adicional (endpoint, data enviada, etc.)
 * @returns {AppointmentError} Error tipado apropiado
 * 
 * @example
 * try {
 *   await professionalAPI.createAppointment(data);
 * } catch (error) {
 *   const typedError = parseAPIError(error, { endpoint: '/api/appointments', data });
 *   handleError(typedError);
 * }
 */
export const parseAPIError = (error, context = {}) => {
  // Si ya es un AppointmentError, retornarlo tal cual
  if (error instanceof AppointmentError) {
    return error;
  }

  const errorMessage = error.message || 'Error desconocido';
  const status = error.status || error.response?.status;
  const errorData = error.response?.data || error.data || {};

  // Analizar código de error del backend
  const backendCode = errorData.code || errorData.error || errorMessage.toUpperCase();

  // Mapear códigos del backend a errores tipados
  if (status === 401 || backendCode.includes('AUTH') || backendCode.includes('UNAUTHORIZED')) {
    return new AuthenticationError(
      errorData.message || errorMessage,
      true
    );
  }

  if (status === 403 || backendCode.includes('PERMISSION') || backendCode.includes('FORBIDDEN')) {
    return new PermissionError(
      errorData.message || errorMessage,
      errorData.requiredRole,
      errorData.userRole
    );
  }

  if (status === 409 || backendCode.includes('CONFLICT') || backendCode.includes('OVERLAP')) {
    return new ConflictError(
      errorData.message || errorMessage,
      errorData.conflictingAppointment,
      {
        requestedStart: context.data?.startAt,
        requestedEnd: context.data?.endAt,
      }
    );
  }

  if (status === 400 || backendCode.includes('VALIDATION') || backendCode.includes('INVALID')) {
    return new ValidationError(
      errorData.message || errorMessage,
      errorData.field,
      errorData.value,
      errorData.constraint
    );
  }

  if (status === 422 || backendCode.includes('AVAILABILITY') || backendCode.includes('NOT_AVAILABLE')) {
    return new AvailabilityError(
      errorData.message || errorMessage,
      context.data?.startAt,
      errorData.reason
    );
  }

  if (backendCode.includes('MIN_NOTICE') || errorMessage.includes('menos de') || errorMessage.includes('horas')) {
    return new MinNoticeViolationError(
      errorData.message || errorMessage,
      errorData.hoursRemaining,
      errorData.limitHours
    );
  }

  if (status >= 500 || backendCode.includes('SERVER') || backendCode.includes('INTERNAL')) {
    return new ServerError(
      errorData.message || errorMessage,
      status,
      error
    );
  }

  if (!navigator.onLine || status === 0 || errorMessage.includes('fetch')) {
    return new NetworkError(
      'Error de conexión. Verifica tu conexión a internet',
      context.endpoint,
      status
    );
  }

  // Error genérico si no se puede categorizar
  return new AppointmentError(
    errorData.message || errorMessage,
    'UNKNOWN_ERROR',
    {
      originalError: error,
      status,
      ...context,
    }
  );
};

/**
 * Helper para manejar errores en componentes.
 * 
 * Muestra toast apropiado según el tipo de error y retorna
 * información útil para el componente.
 * 
 * @param {AppointmentError|Error} error - Error a manejar
 * @param {Function} showToast - Función para mostrar toast
 * @param {Object} options - Opciones de manejo
 * @returns {Object} Información del error manejado
 * 
 * @example
 * try {
 *   await createAppointment(data);
 * } catch (error) {
 *   const handled = handleAppointmentError(error, showToast);
 *   if (handled.shouldLogout) {
 *     navigate('/login');
 *   }
 * }
 */
export const handleAppointmentError = (error, showToast, options = {}) => {
  const {
    logError = true,
    showToastOnError = true,
  } = options;

  // Convertir a error tipado si no lo es
  const typedError = error instanceof AppointmentError
    ? error
    : parseAPIError(error);

  // Log del error
  if (logError) {
    logger.error(`[AppointmentError] ${typedError.name}: ${typedError.message}`, typedError, {
      code: typedError.code,
      details: typedError.details,
      isRecoverable: typedError.isRecoverable,
    });
  }

  // Mostrar toast según tipo de error
  if (showToastOnError) {
    let toastType = 'error';
    let toastMessage = typedError.message;

    // Personalizar mensaje según tipo
    if (typedError instanceof ConflictError) {
      toastMessage = typedError.message || 'Este horario ya está ocupado. Por favor, selecciona otro.';
      toastType = 'warning';
    } else if (typedError instanceof ValidationError) {
      toastMessage = typedError.message || 'Por favor, verifica los datos ingresados.';
      toastType = 'error';
    } else if (typedError instanceof AvailabilityError) {
      toastMessage = typedError.message || 'El horario seleccionado no está disponible.';
      toastType = 'warning';
    } else if (typedError instanceof MinNoticeViolationError) {
      const hours = typedError.details.limitHours || 'N/A';
      toastMessage = typedError.message || `No puedes modificar este turno porque quedan menos de ${hours} horas.`;
      toastType = 'warning';
    } else if (typedError instanceof PermissionError) {
      toastMessage = typedError.message || 'No tienes permisos para realizar esta acción.';
      toastType = 'error';
    } else if (typedError instanceof AuthenticationError) {
      toastMessage = typedError.message || 'Tu sesión ha expirado. Por favor, inicia sesión nuevamente.';
      toastType = 'error';
    } else if (typedError instanceof NetworkError) {
      toastMessage = typedError.message || 'Error de conexión. Por favor, intenta nuevamente.';
      toastType = 'error';
    }

    showToast(toastMessage, toastType);
  }

  // Retornar información útil para el componente
  return {
    error: typedError,
    shouldLogout: typedError instanceof AuthenticationError && typedError.details.shouldLogout,
    isRecoverable: typedError.isRecoverable,
    code: typedError.code,
    details: typedError.details,
  };
};

