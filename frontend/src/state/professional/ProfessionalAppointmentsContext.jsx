/**
 * ProfessionalAppointmentsContext - Contexto para appointments del profesional.
 * 
 * Contiene:
 * - appointments: Lista de appointments
 * - addAppointment: Crear appointment (con optimistic update)
 * - confirmAppointment: Confirmar appointment
 * - cancelAppointment: Cancelar appointment
 * - rescheduleAppointment: Reprogramar appointment
 * - getAppointmentsByDate: Obtener appointments por fecha
 * 
 *  FIX: Separado para evitar re-renders innecesarios cuando solo cambian datos estáticos.
 * 
 * @module ProfessionalAppointmentsContext
 */

import React, { createContext, useContext, useState, useCallback, useMemo } from 'react';
import { professionalAPI } from '../../services/api/professionalAPI';
import { appointmentAPI } from '../../services/api/appointmentAPI';
import { useAuth } from '../AuthContext';
import logger from '../../utils/logger';
import { parseAPIError } from '../../utils/errors/AppointmentErrors';
import { createOptimisticObject, replaceOptimisticItem, removeOptimisticItem } from '../../utils/optimisticUpdates';
import { formatLocalDate } from '../../utils/weekdayUtils';

const ProfessionalAppointmentsContext = createContext(null);

export const useProfessionalAppointments = () => {
  const context = useContext(ProfessionalAppointmentsContext);
  if (!context) {
    throw new Error('useProfessionalAppointments debe usarse dentro de ProfessionalAppointmentsProvider');
  }
  return context;
};

export const ProfessionalAppointmentsProvider = ({ children }) => {
  const { isProfessional } = useAuth();
  const [appointments, setAppointments] = useState([]);

  const loadAppointments = useCallback(async (startDate = null, endDate = null) => {
    if (!isProfessional) return;
    try {
      //  ARQUITECTURA SIMPLIFICADA: Usar query por rango de fechas
      let start, end;
      
      if (startDate && endDate) {
        // Si se pasan fechas específicas, usarlas
        start = typeof startDate === 'string' ? startDate : formatLocalDate(startDate);
        end = typeof endDate === 'string' ? endDate : formatLocalDate(endDate);
      } else if (startDate) {
        // Si solo se pasa startDate, buscar ese día
        const dateStr = formatLocalDate(new Date(startDate));
        start = dateStr;
        end = dateStr;
      } else {
        // Si no se pasan fechas, buscar un rango amplio (1 mes atrás, 3 meses adelante)
        const now = new Date();
        const past = new Date(now);
        past.setMonth(now.getMonth() - 1);
        start = formatLocalDate(past);
        const future = new Date(now);
        future.setMonth(future.getMonth() + 3);
        end = formatLocalDate(future);
      }
      
      //  FIX PAGINACIÓN: Cargar TODOS los resultados, no solo la primera página
      let allAppointments = [];
      let page = 0;
      let hasMore = true;
      const size = 100; // Tamaño de página grande para minimizar requests
      
      while (hasMore) {
        const data = await professionalAPI.getAppointments(start, end, page, size);
        
        if (data.content) {
          // Respuesta paginada
          allAppointments = [...allAppointments, ...data.content];
          hasMore = !data.last && data.content.length > 0;
          page++;
        } else if (Array.isArray(data)) {
          // Respuesta sin paginar
          allAppointments = data;
          hasMore = false;
        } else {
          hasMore = false;
        }
        
        // Prevenir loop infinito
        if (page > 50) {
          logger.warn('[ProfessionalAppointmentsContext] Demasiadas páginas, deteniendo carga');
          break;
        }
      }
      
      setAppointments(allAppointments);
      logger.info('[ProfessionalAppointmentsContext] Loaded appointments', {
        count: allAppointments.length,
        startDate: start,
        endDate: end,
        pages: page
      });
    } catch (error) {
      logger.error('[ProfessionalAppointmentsContext] Error al cargar turnos', error);
    }
  }, [isProfessional]);

  /**
   * Crea un appointment con optimistic update.
   * 
   *  FIX: Muestra el appointment inmediatamente mientras se procesa la petición.
   * Si falla, hace rollback automáticamente.
   * 
   * @param {Object} appointmentData - Datos del appointment
   * @returns {Promise<Object>} Appointment creado (real del backend)
   */
  const addAppointment = useCallback(async (appointmentData) => {
    if (!isProfessional) return;
    
    //  OPTIMISTIC UPDATE: Crear appointment temporal
    const tempAppointment = createOptimisticObject({
      ...appointmentData,
      status: 'PENDING',
      ClientName: appointmentData.ClientName || 'Cliente',
    });
    
    // Agregar inmediatamente al estado (optimistic update)
    setAppointments((prev) => [...prev, tempAppointment]);
    
    try {
      // Enviar petición al backend
      const newAppointment = await professionalAPI.createAppointment(appointmentData);
      
      //  ÉXITO: Reemplazar appointment temporal con el real
      setAppointments((prev) => replaceOptimisticItem(prev, newAppointment, tempAppointment._tempId));
      
      logger.info('[ProfessionalAppointmentsContext] Appointment creado exitosamente', {
        tempId: tempAppointment._tempId,
        realId: newAppointment.id,
      });
      
      return newAppointment;
    } catch (error) {
      //  ROLLBACK: Remover appointment temporal si falla
      setAppointments((prev) => removeOptimisticItem(prev, tempAppointment._tempId));
      
      // Convertir error a error tipado antes de lanzar
      const typedError = parseAPIError(error, {
        endpoint: '/professional/appointments',
        data: appointmentData,
      });
      
      logger.error('[ProfessionalAppointmentsContext] Error al crear turno, rollback realizado', {
        tempId: tempAppointment._tempId,
        error: typedError,
      });
      
      throw typedError;
    }
  }, [isProfessional]);

  const confirmAppointment = useCallback(async (appointmentId) => {
    if (!isProfessional) return;
    try {
      const updated = await professionalAPI.confirmAppointment(appointmentId);
      setAppointments((prev) =>
        prev.map((apt) => (apt.id === appointmentId ? updated : apt))
      );
      return updated;
    } catch (error) {
      logger.error('[ProfessionalAppointmentsContext] Error al confirmar turno', error);
      throw error;
    }
  }, [isProfessional]);

  const cancelAppointment = useCallback(async (appointmentId, cancellationReason = null) => {
    if (!isProfessional) return;
    try {
      const updated = await professionalAPI.cancelAppointment(
        appointmentId,
        cancellationReason ? { cancellationReason } : null
      );
      setAppointments((prev) =>
        prev.map((apt) => (apt.id === appointmentId ? updated : apt))
      );
      return updated;
    } catch (error) {
      logger.error('[ProfessionalAppointmentsContext] Error al cancelar turno', error);
      throw error;
    }
  }, [isProfessional]);

  const rescheduleAppointment = useCallback(async (appointmentId, rescheduleData) => {
    if (!isProfessional) return;
    try {
      const updated = await appointmentAPI.rescheduleAppointment(
        appointmentId,
        rescheduleData
      );
      setAppointments((prev) =>
        prev.map((apt) => (apt.id === appointmentId ? updated : apt))
      );
      return updated;
    } catch (error) {
      logger.error('[ProfessionalAppointmentsContext] Error rescheduling appointment', error);
      throw error;
    }
  }, [isProfessional]);

  const getAppointmentsByDate = useCallback((date) => {
    if (!date) return [];
    
    const dateStr = formatLocalDate(date);
    return Array.isArray(appointments)
      ? appointments.filter((apt) => {
          // Usar el campo 'date' de la nueva arquitectura si está disponible
          if (apt.date) {
            return apt.date === dateStr;
          }
          // Fallback: usar startAt si existe (compatibilidad con datos antiguos)
          if (apt.startAt) {
            const aptDate = new Date(apt.startAt);
            return formatLocalDate(aptDate) === dateStr;
          }
          return false;
        })
      : [];
  }, [appointments]);

  const value = useMemo(() => ({
    // Data
    appointments,
    // Actions
    loadAppointments,
    addAppointment,
    confirmAppointment,
    cancelAppointment,
    rescheduleAppointment,
    getAppointmentsByDate,
  }), [
    appointments,
    loadAppointments,
    addAppointment,
    confirmAppointment,
    cancelAppointment,
    rescheduleAppointment,
    getAppointmentsByDate,
  ]);

  return (
    <ProfessionalAppointmentsContext.Provider value={value}>
      {children}
    </ProfessionalAppointmentsContext.Provider>
  );
};

