import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import { useAuth } from './AuthContext';
import { ClientAPI } from '../services/api/clientAPI';
import { DEFAULT_CALENDAR_COLOR_SETTINGS } from '../utils/calendarColorPrefs';

const CalendarColorContext = createContext(null);

export function CalendarColorProvider({ children }) {
  const { user, token } = useAuth();
  const [settings, setSettings] = useState(() => ({ ...DEFAULT_CALENDAR_COLOR_SETTINGS }));
  const [loading, setLoading] = useState(false);

  const refresh = useCallback(async () => {
    if (!token || !user) {
      setSettings({ ...DEFAULT_CALENDAR_COLOR_SETTINGS });
      return;
    }
    setLoading(true);
    try {
      const data = await ClientAPI.getCalendarColorSettings();
      if (data && typeof data === 'object') {
        setSettings({
          unifyBusiness: Boolean(data.unifyBusiness),
          appointment: data.appointment || DEFAULT_CALENDAR_COLOR_SETTINGS.appointment,
          fixedClass: data.fixedClass || DEFAULT_CALENDAR_COLOR_SETTINGS.fixedClass,
          membership: data.membership || DEFAULT_CALENDAR_COLOR_SETTINGS.membership,
          personalFixed: data.personalFixed || DEFAULT_CALENDAR_COLOR_SETTINGS.personalFixed,
          personalFlexible: data.personalFlexible || DEFAULT_CALENDAR_COLOR_SETTINGS.personalFlexible,
        });
      }
    } catch {
      setSettings({ ...DEFAULT_CALENDAR_COLOR_SETTINGS });
    } finally {
      setLoading(false);
    }
  }, [token, user]);

  useEffect(() => {
    refresh();
  }, [refresh]);

  const updateSettings = useCallback(async (dto) => {
    const saved = await ClientAPI.updateCalendarColorSettings(dto);
    setSettings({
      unifyBusiness: Boolean(saved.unifyBusiness),
      appointment: saved.appointment || DEFAULT_CALENDAR_COLOR_SETTINGS.appointment,
      fixedClass: saved.fixedClass || DEFAULT_CALENDAR_COLOR_SETTINGS.fixedClass,
      membership: saved.membership || DEFAULT_CALENDAR_COLOR_SETTINGS.membership,
      personalFixed: saved.personalFixed || DEFAULT_CALENDAR_COLOR_SETTINGS.personalFixed,
      personalFlexible: saved.personalFlexible || DEFAULT_CALENDAR_COLOR_SETTINGS.personalFlexible,
    });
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

export function useCalendarColors() {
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
