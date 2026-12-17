/**
 * ProfessionalContext - Contexto unificado para compatibilidad hacia atrás.
 * 
 *  FIX: Ahora es un wrapper que combina 3 contextos separados:
 * - ProfessionalDataContext: Datos estáticos (profile, schedule, clients, etc.)
 * - ProfessionalAppointmentsContext: Appointments (appointments, addAppointment, etc.)
 * - ProfessionalUIContext: Estado de UI (loading, availableSlots)
 * 
 * Esto mejora el performance al evitar re-renders innecesarios.
 * 
 * @module ProfessionalContext
 */

import React, { createContext, useContext, useMemo } from 'react';
import { ProfessionalDataProvider, useProfessionalData } from './professional/ProfessionalDataContext';
import { ProfessionalAppointmentsProvider, useProfessionalAppointments } from './professional/ProfessionalAppointmentsContext';
import { ProfessionalUIProvider, useProfessionalUI } from './professional/ProfessionalUIContext';

const ProfessionalContext = createContext(null);

export const useProfessional = () => {
  const context = useContext(ProfessionalContext);
  if (!context) {
    // En lugar de lanzar error, retornar objeto con valores por defecto
    // Esto permite usar el hook sin errores cuando no hay datos de profesional
    return {
      schedule: [],
      clients: [],
      profile: null,
      scheduleExceptions: [],
      appointments: [],
      loading: false,
      availableSlots: [],
      loadProfile: () => Promise.resolve(),
      loadSchedule: () => Promise.resolve(),
      loadClients: () => Promise.resolve(),
      updateSchedule: () => Promise.resolve(),
      addClient: () => Promise.resolve(),
      updateClientNote: () => Promise.resolve(),
      loadScheduleExceptions: () => Promise.resolve(),
      addScheduleException: () => Promise.resolve(),
      deleteScheduleException: () => Promise.resolve(),
      updateMinHours: () => Promise.resolve(),
      setProfile: () => {},
      loadAppointments: () => Promise.resolve(),
      addAppointment: () => Promise.resolve(),
      confirmAppointment: () => Promise.resolve(),
      cancelAppointment: () => Promise.resolve(),
      rescheduleAppointment: () => Promise.resolve(),
      getAppointmentsByDate: () => [],
      loadAvailableSlots: () => Promise.resolve(),
      setLoading: () => {},
    };
  }
  return context;
};

/**
 * Hook interno que combina los 3 contextos separados.
 * Solo se usa dentro de ProfessionalProvider.
 */
const useCombinedProfessional = () => {
  const data = useProfessionalData();
  const appointments = useProfessionalAppointments();
  const ui = useProfessionalUI();

  // Combinar todos los valores en un solo objeto para compatibilidad hacia atrás
  return useMemo(() => ({
    // Data
    schedule: data.schedule,
    clients: data.clients,
    profile: data.profile,
    scheduleExceptions: data.scheduleExceptions,
    // Appointments
    appointments: appointments.appointments,
    // UI
    loading: ui.loading,
    availableSlots: ui.availableSlots,
    // Data Actions
    loadProfile: data.loadProfile,
    loadSchedule: data.loadSchedule,
    loadClients: data.loadClients,
    updateSchedule: data.updateSchedule,
    addClient: data.addClient,
    updateClientNote: data.updateClientNote,
    loadScheduleExceptions: data.loadScheduleExceptions,
    addScheduleException: data.addScheduleException,
    deleteScheduleException: data.deleteScheduleException,
    updateMinHours: data.updateMinHours,
    setProfile: data.setProfile,
    // Appointments Actions
    loadAppointments: appointments.loadAppointments,
    addAppointment: appointments.addAppointment,
    confirmAppointment: appointments.confirmAppointment,
    cancelAppointment: appointments.cancelAppointment,
    rescheduleAppointment: appointments.rescheduleAppointment,
    getAppointmentsByDate: appointments.getAppointmentsByDate,
    // UI Actions
    loadAvailableSlots: ui.loadAvailableSlots,
    setLoading: ui.setLoading,
  }), [data, appointments, ui]);
};

export const ProfessionalProvider = ({ children }) => {

  return (
    <ProfessionalDataProvider>
      <ProfessionalAppointmentsProvider>
        <ProfessionalUIProvider>
          <ProfessionalContextInner>{children}</ProfessionalContextInner>
        </ProfessionalUIProvider>
      </ProfessionalAppointmentsProvider>
    </ProfessionalDataProvider>
  );
};

/**
 * Componente interno que proporciona el contexto combinado.
 */
const ProfessionalContextInner = ({ children }) => {
  const combinedValue = useCombinedProfessional();

  return (
    <ProfessionalContext.Provider value={combinedValue}>
      {children}
    </ProfessionalContext.Provider>
  );
};

