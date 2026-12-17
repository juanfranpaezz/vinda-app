import React, { createContext, useContext, useCallback, useRef, useState, useEffect } from 'react';
import { AppState, AppStateStatus } from 'react-native';
import * as Notifications from 'expo-notifications';
import { notificationAPI } from '../services/api/notificationAPI';
import { useAuth } from './AuthContext';

interface NotificationBadgeContextType {
  /** Number of unread in-app notifications */
  unreadCount: number;
  /** Manually trigger a refresh of the unread count */
  refreshBadge: () => void;
  /** Decrement count by 1 (for optimistic update when marking one notification read) */
  decrementBadge: () => void;
  /** Reset count to 0 (for optimistic update when marking all read) */
  clearBadge: () => void;
}

const NotificationBadgeContext = createContext<NotificationBadgeContextType | null>(null);

export function useNotificationBadgeContext(): NotificationBadgeContextType {
  const ctx = useContext(NotificationBadgeContext);
  if (!ctx) {
    throw new Error('useNotificationBadgeContext must be used within NotificationBadgeProvider');
  }
  return ctx;
}

export function NotificationBadgeProvider({ children }: { children: React.ReactNode }) {
  const { isAuthenticated } = useAuth();
  const [unreadCount, setUnreadCount] = useState(0);
  const appState = useRef(AppState.currentState);
  const notificationListener = useRef<Notifications.EventSubscription | null>(null);

  const fetchCount = useCallback(async () => {
    if (!isAuthenticated) {
      setUnreadCount(0);
      return;
    }
    try {
      const result = await notificationAPI.getUnreadCount();
      setUnreadCount(result.count ?? 0);
    } catch {
      // Silently ignore — badge is best-effort
    }
  }, [isAuthenticated]);

  // Initial fetch + re-fetch on auth changes
  useEffect(() => {
    fetchCount();
  }, [fetchCount]);

  // Re-fetch when app returns to foreground
  useEffect(() => {
    const handleChange = (nextState: AppStateStatus) => {
      if (appState.current.match(/inactive|background/) && nextState === 'active') {
        fetchCount();
      }
      appState.current = nextState;
    };

    const sub = AppState.addEventListener('change', handleChange);
    return () => sub.remove();
  }, [fetchCount]);

  // Increment badge when push received in foreground
  useEffect(() => {
    if (!isAuthenticated) return;

    notificationListener.current = Notifications.addNotificationReceivedListener(() => {
      // Optimistic increment — then reconcile with server after a short delay
      setUnreadCount((prev) => prev + 1);
      setTimeout(fetchCount, 1000);
    });

    return () => {
      if (notificationListener.current) {
        notificationListener.current.remove();
        notificationListener.current = null;
      }
    };
  }, [isAuthenticated, fetchCount]);

  const refreshBadge = useCallback(() => {
    fetchCount();
  }, [fetchCount]);

  const decrementBadge = useCallback(() => {
    setUnreadCount((prev) => Math.max(0, prev - 1));
  }, []);

  const clearBadge = useCallback(() => {
    setUnreadCount(0);
  }, []);

  return (
    <NotificationBadgeContext.Provider
      value={{ unreadCount, refreshBadge, decrementBadge, clearBadge }}
    >
      {children}
    </NotificationBadgeContext.Provider>
  );
}
