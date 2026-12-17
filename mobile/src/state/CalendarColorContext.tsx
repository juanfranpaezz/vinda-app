import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import { useAuth } from './AuthContext';
import { clientAPI } from '../services/api/clientAPI';
import {
  DEFAULT_CALENDAR_COLOR_SETTINGS,
  normalizeCalendarSettings,
} from '../utils/calendarColorPrefs';
import type { CalendarColorSettingsDTO } from '../types/api';

type SettingsState = typeof DEFAULT_CALENDAR_COLOR_SETTINGS;

type CalendarColorContextValue = {
  settings: SettingsState;
  loading: boolean;
  refresh: () => Promise<void>;
  updateSettings: (dto: CalendarColorSettingsDTO) => Promise<CalendarColorSettingsDTO>;
};

const CalendarColorContext = createContext<CalendarColorContextValue | null>(null);

export function CalendarColorProvider({ children }: { children: React.ReactNode }) {
  const { token, user } = useAuth();
  const [settings, setSettings] = useState<SettingsState>(DEFAULT_CALENDAR_COLOR_SETTINGS);
  const [loading, setLoading] = useState(false);

  const refresh = useCallback(async () => {
    if (!token || !user) {
      setSettings(DEFAULT_CALENDAR_COLOR_SETTINGS);
      return;
    }
    setLoading(true);
    try {
      const data = await clientAPI.getCalendarColorSettings();
      setSettings(normalizeCalendarSettings(data));
    } catch {
      setSettings(DEFAULT_CALENDAR_COLOR_SETTINGS);
    } finally {
      setLoading(false);
    }
  }, [token, user]);

  useEffect(() => {
    refresh();
  }, [refresh]);

  const updateSettings = useCallback(async (dto: CalendarColorSettingsDTO) => {
    const saved = await clientAPI.updateCalendarColorSettings(dto);
    setSettings(normalizeCalendarSettings(saved));
    return saved;
  }, []);

  const value = useMemo(
    () => ({
      settings,
      loading,
      refresh,
      updateSettings,
    }),
    [settings, loading, refresh, updateSettings]
  );

  return <CalendarColorContext.Provider value={value}>{children}</CalendarColorContext.Provider>;
}

export function useCalendarColors(): CalendarColorContextValue {
  const ctx = useContext(CalendarColorContext);
  if (!ctx) {
    return {
      settings: DEFAULT_CALENDAR_COLOR_SETTINGS,
      loading: false,
      refresh: async () => {},
      updateSettings: async () => {
        throw new Error('CalendarColorProvider no montado');
      },
    };
  }
  return ctx;
}
