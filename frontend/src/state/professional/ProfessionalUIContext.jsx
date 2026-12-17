/**
 * ProfessionalUIContext - Contexto para estado de UI del profesional.
 * 
 * Contiene:
 * - loading: Estado de carga general
 * - availableSlots: Slots disponibles para selección
 * 
 *  FIX: Separado para evitar re-renders innecesarios cuando solo cambian datos.
 * 
 * @module ProfessionalUIContext
 */

import React, { createContext, useContext, useState, useCallback, useMemo } from 'react';
import { professionalAPI } from '../../services/api/professionalAPI';
import { useAuth } from '../AuthContext';
import { useProfessionalData } from './ProfessionalDataContext';
import logger from '../../utils/logger';
import { formatLocalDate } from '../../utils/weekdayUtils';

const ProfessionalUIContext = createContext(null);

export const useProfessionalUI = () => {
  const context = useContext(ProfessionalUIContext);
  if (!context) {
    throw new Error('useProfessionalUI debe usarse dentro de ProfessionalUIProvider');
  }
  return context;
};

export const ProfessionalUIProvider = ({ children }) => {
  const { isProfessional } = useAuth();
  const { profile } = useProfessionalData();
  const [loading, setLoading] = useState(false);
  const [availableSlots, setAvailableSlots] = useState([]);

  const loadAvailableSlots = useCallback(async (date, slotMinutes = null) => {
    if (!isProfessional || !date) return;
    try {
      const dateStr = formatLocalDate(new Date(date));
      const minutes = slotMinutes || profile?.defaultSlotMinutes || 45;
      const data = await professionalAPI.getAvailableSlots(dateStr, minutes);
      setAvailableSlots(data.slots || []);
      return data;
    } catch (error) {
      logger.error('[ProfessionalUIContext] Error al cargar slots disponibles', error);
      throw error;
    }
  }, [isProfessional, profile?.defaultSlotMinutes]);

  const setLoadingState = useCallback((isLoading) => {
    setLoading(isLoading);
  }, []);

  const value = useMemo(() => ({
    // UI State
    loading,
    availableSlots,
    // Actions
    loadAvailableSlots,
    setLoading: setLoadingState,
  }), [
    loading,
    availableSlots,
    loadAvailableSlots,
    setLoadingState,
  ]);

  return (
    <ProfessionalUIContext.Provider value={value}>
      {children}
    </ProfessionalUIContext.Provider>
  );
};

