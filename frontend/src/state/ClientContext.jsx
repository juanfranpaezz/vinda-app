import React, { createContext, useContext, useState, useEffect, useMemo, useCallback } from 'react';
import { ClientAPI } from '../services/api/clientAPI';
import { useAuth } from './AuthContext';
import logger from '../utils/logger';
import { parseAPIError } from '../utils/errors/AppointmentErrors';
import { createOptimisticObject, replaceOptimisticItem, removeOptimisticItem } from '../utils/optimisticUpdates';

const ClientContext = createContext(null);

export const useClient = () => {
  const context = useContext(ClientContext);
  if (!context) {
    // Retornar objeto con valores por defecto en lugar de lanzar error
    return {
      profile: null,
      appointments: [],
      linkedProfessional: null,
      loading: false,
      loadProfile: () => Promise.resolve(),
      loadAppointments: () => Promise.resolve(),
      updateProfile: () => Promise.resolve(),

      cancelAppointment: () => Promise.resolve(),
      getUpcomingAppointments: () => [],
      getPastAppointments: () => [],
      linkProfessional: () => Promise.resolve(),
    };
  }
  return context;
};

export const ClientProvider = ({ children }) => {
  const { user, isClient, isProfessional } = useAuth();
  const [profile, setProfile] = useState(null);
  const [appointments, setAppointments] = useState([]);
  const [linkedProfessional, setLinkedProfessional] = useState(null);
  const [loading, setLoading] = useState(false);
  
  //  FIX: useRef para evitar loops infinitos al cargar data inicial
  const hasLoadedInitialData = React.useRef(false);

  const loadProfile = useCallback(async () => {
    // Profesionales también pueden cargar su perfil como clientes
    if (!isClient && !isProfessional) return;
    try {
      const data = await ClientAPI.getProfile();
      setProfile(data);
    } catch (error) {
      logger.error('Error al cargar perfil', error);
    }
  }, [isClient, isProfessional]);

  const loadAppointments = useCallback(async (from = null, to = null) => {
    // Profesionales también pueden cargar sus turnos como clientes
    if (!isClient && !isProfessional) return;
    try {
      const fromDate = from || new Date(Date.now() - 30 * 24 * 60 * 60 * 1000).toISOString();
      const toDate = to || new Date(Date.now() + 180 * 24 * 60 * 60 * 1000).toISOString();
      const data = await ClientAPI.getAppointments(fromDate, toDate);
      
      //  FIX: El backend devuelve PageResponseDTO con campo 'content'
      const appointments = data?.content || data || [];
      logger.debug('[ClientContext] Loaded appointments:', { count: appointments.length });
      setAppointments(Array.isArray(appointments) ? appointments : []);
    } catch (error) {
      logger.error('Error al cargar turnos', error);
      setAppointments([]); //  FIX: Asegurar que siempre sea array
    }
  }, [isClient, isProfessional]);

  // Cargar perfil al iniciar si hay usuario autenticado (solo una vez)
  // También funciona para profesionales que actúan como clientes
  useEffect(() => {
    // Profesionales también pueden tener turnos como clientes
    if ((isClient || isProfessional) && (user?.ClientId || isProfessional) && !hasLoadedInitialData.current) {
      loadProfile();
      loadAppointments();
      hasLoadedInitialData.current = true;
    }
  }, [isClient, isProfessional, user?.ClientId, loadProfile, loadAppointments]);

  const updateProfile = useCallback(async (updates) => {
    if (!isClient) return;
    try {
      setLoading(true);
      const updated = await ClientAPI.updateProfile(updates);
      setProfile(updated);
    } catch (error) {
      logger.error('Error al actualizar perfil', error);
      throw error;
    } finally {
      setLoading(false);
    }
  }, [isClient]);

  /**
   * Reserva un turno usando bookAppointmentBySlot (flujo público).
   * Funciona tanto para clientes como para profesionales (que actúan como clientes).
   *
   *  Usa bookAppointmentBySlot — el endpoint correcto del backend.
   * Si falla, hace rollback automáticamente.
   *
   * @param {number} professionalId - ID del profesional (incluido en bookingData)
   * @param {Object} bookingData - Datos del turno { serviceId, branchId, professionalId, date, time }
   * @returns {Promise<Object>} Turno reservado (real del backend)
   */
  const addAppointment = useCallback(async (professionalId, bookingData) => {
    // Profesionales también pueden solicitar turnos con otros profesionales
    if (!isClient && !isProfessional) return;

    //  OPTIMISTIC UPDATE: Crear appointment temporal
    const tempAppointment = createOptimisticObject({
      ...bookingData,
      professionalId,
      status: 'BOOKED',
      professionalName: bookingData.professionalName || 'Profesional',
    });

    // Agregar inmediatamente al estado (optimistic update)
    setAppointments((prev) => [...prev, tempAppointment]);

    try {
      const newAppointment = await ClientAPI.bookAppointmentBySlot({
        ...bookingData,
        professionalId,
      });

      //  ÉXITO: Reemplazar appointment temporal con el real
      setAppointments((prev) => replaceOptimisticItem(prev, newAppointment, tempAppointment._tempId));

      logger.info('[ClientContext] Appointment reservado exitosamente', {
        tempId: tempAppointment._tempId,
        realId: newAppointment.id,
      });

      return newAppointment;
    } catch (error) {
      //  ROLLBACK: Remover appointment temporal si falla
      setAppointments((prev) => removeOptimisticItem(prev, tempAppointment._tempId));

      const typedError = parseAPIError(error, {
        endpoint: '/client/appointments/book-by-slot',
        data: bookingData,
      });

      logger.error('[ClientContext] Error al reservar turno, rollback realizado', {
        tempId: tempAppointment._tempId,
        error: typedError,
      });

      throw typedError;
    }
  }, [isClient, isProfessional]);

  const cancelAppointment = useCallback(async (appointmentId, cancellationReason = null) => {
    if (!isClient) return;
    try {
      setLoading(true);
      logger.debug('[ClientContext] Canceling appointment:', { appointmentId, cancellationReason });
      const updated = await ClientAPI.cancelAppointment(
        appointmentId,
        cancellationReason
      );
      logger.debug('[ClientContext] Appointment canceled successfully - reverting to AVAILABLE');
      
      //  El turno vuelve a AVAILABLE, ya no es del cliente
      // Removerlo del array de appointments del cliente
      setAppointments((prev) =>
        prev.filter((apt) => apt.id !== appointmentId)
      );
      
      return updated;
    } catch (error) {
      logger.error('Error al cancelar turno', error);
      throw error;
    } finally {
      setLoading(false);
    }
  }, [isClient]);

  const rescheduleAppointment = useCallback(async (appointmentId, rescheduleData) => {
    if (!isClient) return;
    try {
      setLoading(true);
      const updated = await ClientAPI.rescheduleAppointment(
        appointmentId,
        rescheduleData
      );
      setAppointments((prev) =>
        prev.map((apt) => (apt.id === appointmentId ? updated : apt))
      );
      return updated;
    } catch (error) {
      logger.error('Error al reprogramar turno', error);
      throw error;
    } finally {
      setLoading(false);
    }
  }, [isClient]);

  const getUpcomingAppointments = useCallback(() => {
    const now = new Date();
    return Array.isArray(appointments)
      ? appointments
          .filter((apt) => new Date(apt.startAt) > now && apt.status !== 'CANCELLED')
          .sort((a, b) => new Date(a.startAt) - new Date(b.startAt))
      : [];
  }, [appointments]);

  const getPastAppointments = useCallback(() => {
    const now = new Date();
    return Array.isArray(appointments)
      ? appointments
          .filter((apt) => new Date(apt.startAt) <= now || apt.status === 'CANCELLED')
          .sort((a, b) => new Date(b.startAt) - new Date(a.startAt))
      : [];
  }, [appointments]);

  const value = useMemo(() => ({
    profile,
    appointments,
    linkedProfessional,
    loading,
    updateProfile,
    addAppointment,
    cancelAppointment,
    rescheduleAppointment,
    getUpcomingAppointments,
    getPastAppointments,
    loadProfile,
    loadAppointments,
    setProfile,
    setLinkedProfessional,
  }), [
    profile,
    appointments,
    linkedProfessional,
    loading,
    updateProfile,
    addAppointment,
    cancelAppointment,
    rescheduleAppointment,
    getUpcomingAppointments,
    getPastAppointments,
    loadProfile,
    loadAppointments,
    setProfile,
    setLinkedProfessional,
  ]);

  return <ClientContext.Provider value={value}>{children}</ClientContext.Provider>;
};

