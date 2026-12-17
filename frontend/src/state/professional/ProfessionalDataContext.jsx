/**
 * ProfessionalDataContext - Contexto para datos estáticos del profesional.
 * 
 * Contiene:
 * - profile: Perfil del profesional
 * - schedule: Horarios de trabajo
 * - clients: Lista de clientes
 * - scheduleExceptions: Excepciones de horario
 * 
 *  FIX: Separado para evitar re-renders innecesarios cuando solo cambian appointments.
 * 
 * @module ProfessionalDataContext
 */

import React, { createContext, useContext, useState, useEffect, useMemo, useCallback } from 'react';
import { professionalAPI } from '../../services/api/professionalAPI';
import { useAuth } from '../AuthContext';
import logger from '../../utils/logger';
import { formatLocalDate } from '../../utils/weekdayUtils';
import scheduleRepository from '../../repositories/ScheduleRepository';

const ProfessionalDataContext = createContext(null);

export const useProfessionalData = () => {
  const context = useContext(ProfessionalDataContext);
  if (!context) {
    throw new Error('useProfessionalData debe usarse dentro de ProfessionalDataProvider');
  }
  return context;
};

export const ProfessionalDataProvider = ({ children }) => {
  const { user, isProfessional } = useAuth();
  const [schedule, setSchedule] = useState([]);
  const [clients, setClients] = useState([]);
  const [profile, setProfile] = useState(null);
  const [scheduleExceptions, setScheduleExceptions] = useState([]);

  // Cargar datos al iniciar
  useEffect(() => {
    if (isProfessional && user?.professionalId) {
      loadProfile();
      loadSchedule();
      loadClients();
    }
  }, [isProfessional, user?.professionalId]);

  const loadProfile = useCallback(async () => {
    if (!isProfessional) return;
    try {
      const data = await professionalAPI.getProfile();
      setProfile(data);
    } catch (error) {
      logger.error('[ProfessionalDataContext] Error al cargar perfil', error);
    }
  }, [isProfessional]);

  const loadSchedule = useCallback(async () => {
    if (!isProfessional) return;
    try {
      const data = await professionalAPI.getSchedule();
      setSchedule(data);
    } catch (error) {
      logger.error('[ProfessionalDataContext] Error al cargar horarios', error);
    }
  }, [isProfessional]);

  const loadClients = useCallback(async () => {
    if (!isProfessional) return;
    try {
      const data = await professionalAPI.getClients();
      setClients(data);
    } catch (error) {
      logger.error('[ProfessionalDataContext] Error al cargar clientes', error);
    }
  }, [isProfessional]);

  const updateSchedule = useCallback(async (blocks) => {
    if (!isProfessional) return;
    try {
      await professionalAPI.updateSchedule({ blocks });
      await loadSchedule();
      
      //  FIX: Invalidar caché de schedules para que se recarguen en el calendario
      scheduleRepository.invalidateCache();
      logger.debug('[ProfessionalDataContext] Schedule cache invalidated after update');
    } catch (error) {
      logger.error('[ProfessionalDataContext] Error al actualizar horarios', error);
      throw error;
    }
    // Nota: loading se maneja en el componente que llama, no aquí
  }, [isProfessional, loadSchedule]);

  const addClient = useCallback(async (clientEmail, internalNotes = null, fullName = null, phone = null) => {
    if (!isProfessional) return;
    try {
      await professionalAPI.linkClient({
        clientEmail,
        internalNotes,
        ...(fullName && { fullName }),
        ...(phone && { phone }),
      });
      await loadClients();
    } catch (error) {
      logger.error('[ProfessionalDataContext] Error al agregar cliente', error);
      throw error;
    }
  }, [isProfessional, loadClients]);

  const updateClientNote = useCallback(async (ClientId, internalNotes) => {
    if (!isProfessional) return;
    try {
      await professionalAPI.updateClientNote(ClientId, {
        internalNotes,
      });
      await loadClients();
    } catch (error) {
      logger.error('[ProfessionalDataContext] Error al actualizar notas', error);
      throw error;
    }
  }, [isProfessional, loadClients]);

  const loadScheduleExceptions = useCallback(async (date = null) => {
    if (!isProfessional) return;
    try {
      const dateStr = date ? formatLocalDate(new Date(date)) : null;
      const data = await professionalAPI.getScheduleExceptions(dateStr);
      setScheduleExceptions(data);
    } catch (error) {
      logger.error('[ProfessionalDataContext] Error al cargar excepciones de horario', error);
    }
  }, [isProfessional]);

  const addScheduleException = useCallback(async (exceptionData) => {
    if (!isProfessional) return;
    try {
      const newException = await professionalAPI.createScheduleException(exceptionData);
      setScheduleExceptions((prev) => [...prev, newException]);
      return newException;
    } catch (error) {
      logger.error('[ProfessionalDataContext] Error al crear excepción de horario', error);
      throw error;
    }
  }, [isProfessional]);

  const deleteScheduleException = useCallback(async (exceptionId) => {
    if (!isProfessional) return;
    try {
      await professionalAPI.deleteScheduleException(exceptionId);
      setScheduleExceptions((prev) => prev.filter((ex) => ex.id !== exceptionId));
    } catch (error) {
      logger.error('[ProfessionalDataContext] Error al eliminar excepción de horario', error);
      throw error;
    }
  }, [isProfessional]);

  const updateMinHours = useCallback(async (minHours) => {
    if (!isProfessional) return;
    try {
      const updated = await professionalAPI.updateMinHours(minHours);
      setProfile(updated);
      return updated;
    } catch (error) {
      logger.error('[ProfessionalDataContext] Error al actualizar horas mínimas', error);
      throw error;
    }
  }, [isProfessional]);

  const value = useMemo(() => ({
    // Data
    schedule,
    clients,
    profile,
    scheduleExceptions,
    // Actions
    loadProfile,
    loadSchedule,
    loadClients,
    updateSchedule,
    addClient,
    updateClientNote,
    loadScheduleExceptions,
    addScheduleException,
    deleteScheduleException,
    updateMinHours,
    setProfile,
  }), [
    schedule,
    clients,
    profile,
    scheduleExceptions,
    loadProfile,
    loadSchedule,
    loadClients,
    updateSchedule,
    addClient,
    updateClientNote,
    loadScheduleExceptions,
    addScheduleException,
    deleteScheduleException,
    updateMinHours,
  ]);

  return (
    <ProfessionalDataContext.Provider value={value}>
      {children}
    </ProfessionalDataContext.Provider>
  );
};

