import { useState, useEffect, useCallback, useRef } from 'react';
import { AppState, AppStateStatus } from 'react-native';
import * as Notifications from 'expo-notifications';
import { notificationAPI } from '../services/api/notificationAPI';

/**
 * Hook that tracks the unread notification count and refreshes it:
 * - On mount (when authenticated)
 * - When app returns to foreground
 * - When a push notification is received while the app is in foreground
 *
 * Usage:
 * ```tsx
 * const { unreadCount, refresh } = useNotificationBadge({ isAuthenticated });
 * ```
 */
export interface UseNotificationBadgeOptions {
  isAuthenticated: boolean;
}

export interface UseNotificationBadgeResult {
  unreadCount: number;
  refresh: () => void;
}

export function useNotificationBadge({
  isAuthenticated,
}: UseNotificationBadgeOptions): UseNotificationBadgeResult {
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

  // Fetch on auth state change
  useEffect(() => {
    fetchCount();
  }, [fetchCount]);

  // Refresh when app comes back to foreground
  useEffect(() => {
    const handleAppStateChange = (nextState: AppStateStatus) => {
      if (appState.current.match(/inactive|background/) && nextState === 'active') {
        fetchCount();
      }
      appState.current = nextState;
    };

    const sub = AppState.addEventListener('change', handleAppStateChange);
    return () => sub.remove();
  }, [fetchCount]);

  // Refresh when a push notification arrives while app is in foreground
  useEffect(() => {
    if (!isAuthenticated) return;

    notificationListener.current = Notifications.addNotificationReceivedListener(() => {
      // Small delay to allow backend to persist the notification before we query
      setTimeout(fetchCount, 500);
    });

    return () => {
      if (notificationListener.current) {
        notificationListener.current.remove();
        notificationListener.current = null;
      }
    };
  }, [isAuthenticated, fetchCount]);

  return { unreadCount, refresh: fetchCount };
}
