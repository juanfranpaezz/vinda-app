import { Stack, useRouter } from 'expo-router';
import * as SplashScreen from 'expo-splash-screen';
import * as Linking from 'expo-linking';
import { useEffect, useCallback, useState, useRef } from 'react';
import { StatusBar } from 'expo-status-bar';
import 'react-native-reanimated';

import { AuthProvider, useAuth } from '../src/state/AuthContext';
import { NotificationBadgeProvider } from '../src/state/NotificationBadgeContext';
import { LoadingSpinner, OfflineBanner } from '../src/components/ui';
import { usePushNotifications } from '../src/hooks/usePushNotifications';
import { useNetworkStatus } from '../src/hooks/useNetworkStatus';
import { deviceTokenAPI } from '../src/services/api/deviceTokenAPI';
import { registerLegalReacceptHandler, unregisterLegalReacceptHandler } from '../src/services/api/httpClient';
import LegalReacceptModal from '../src/components/legal/LegalReacceptModal';
import type { PushNotificationData } from '../src/types/api';
// WAVE B8 fix M14-03: Sentry crash reporting. Must init at module-load
// (before any provider renders) so early crashes are captured. No-op if DSN missing.
import { initSentry, wrapRoot } from '../src/services/monitoring/sentry';

export { ErrorBoundary } from 'expo-router';

SplashScreen.preventAutoHideAsync().catch(() => {});

// WAVE B8 fix M14-03: kick off Sentry as side-effect of module evaluation.
// Side-effect call (not inside any React lifecycle) is intentional — captures
// any error that fires during the initial JS bundle execution itself.
initSentry();

function InviteDeepLinkHandler() {
  const router = useRouter();
  const { loading } = useAuth();

  useEffect(() => {
    if (loading) return;

    const openUrl = (url: string | null) => {
      if (!url) return;

      // Handle friend invite deep-links: vinda://invite/:token
      const mInvite = url.match(/invite[/\\]([^/?#]+)/i);
      if (mInvite?.[1]) {
        router.push(`/invite/${mInvite[1]}` as never);
        return;
      }

      // Handle consumer permission deep-links: vinda://permissions/:username
      // Sent by WA messages when consumer needs to grant/edit business permissions.
      // Routes to consumer/business/[username] regardless of auth state so
      // unauthenticated consumers are prompted to register first.
      const mPerms = url.match(/permissions[/\\]([^/?#]+)/i);
      if (mPerms?.[1]) {
        router.push(`/consumer/business/${mPerms[1]}` as never);
        return;
      }

      // WAVE-B7 fix CAT08-01 (audit 2026-04-25): password reset deep-link.
      // Email link uses vinda://reset-password?token=XXX. Route is reachable without auth
      // since users following the email flow are inherently unauthenticated.
      const mReset = url.match(/reset-password[?]?[^?#]*[?&]?token=([^&#]+)/i);
      if (mReset?.[1]) {
        const token = decodeURIComponent(mReset[1]);
        router.push(`/(auth)/reset-password?token=${encodeURIComponent(token)}` as never);
      }
    };

    Linking.getInitialURL().then(openUrl);
    const sub = Linking.addEventListener('url', (e) => openUrl(e.url));
    return () => sub.remove();
  }, [loading, router]);

  return null;
}

/**
 * Resolves a push notification tap to an in-app route.
 * Handles appointment types, coordination, and generic actionUrl fallback.
 */
function resolveNotificationRoute(data: PushNotificationData): string | null {
  // Direct appointment-related types
  if (
    data.type === 'APPOINTMENT_REMINDER' ||
    data.type === 'APPOINTMENT_CONFIRMED' ||
    data.type === 'APPOINTMENT_CANCELLED' ||
    data.type === 'APPOINTMENT_RESCHEDULED'
  ) {
    if (data.appointmentId) {
      return `/(client)/(appointments)/${data.appointmentId}`;
    }
    return '/(client)/(appointments)';
  }

  // Friend / social notifications
  if (data.type === 'FRIEND_REQUEST_RECEIVED' || data.type === 'FRIEND_REQUEST_ACCEPTED') {
    return '/(client)/(friends)';
  }

  // Professional daily briefing — routes to professional agenda screen
  if (data.type === 'DAILY_BRIEFING') {
    return '/(professional)/(agenda)';
  }

  // Coordination notifications
  if (data.type?.startsWith('COORDINATION_')) {
    if (data.actionUrl) {
      const mCoord = data.actionUrl.match(/\/client\/coordination\/(\d+)/);
      if (mCoord) return `/(client)/(coordination)/${mCoord[1]}`;
    }
    return '/(client)/(coordination)';
  }

  // Generic actionUrl fallback
  if (data.actionUrl) {
    const path = data.actionUrl.replace(/^https?:\/\/[^/]+/i, '');
    const mAppt = path.match(/\/client\/appointments\/(\d+)/);
    if (mAppt) return `/(client)/(appointments)/${mAppt[1]}`;
    if (path.includes('/client/agenda')) return '/(client)/(appointments)';
    const mCoord = path.match(/\/client\/coordination\/(\d+)/);
    if (mCoord) return `/(client)/(coordination)/${mCoord[1]}`;
    if (path.includes('/client/coordination')) return '/(client)/(coordination)';
    if (path.includes('friends')) return '/(client)/(friends)';
  }

  return null;
}

function RootNavigator() {
  const { isAuthenticated, loading } = useAuth();
  const { isConnected } = useNetworkStatus();
  const router = useRouter();

  // OR-07 Ley 25.326 Art 5.2: legal re-acceptance gate.
  // When httpClient receives 412 LEGAL_REACCEPT_REQUIRED, it calls the registered handler
  // which sets legalReacceptVisible=true. The pending resolver is called by LegalReacceptModal
  // after the user accepts, triggering a retry of the original blocked request.
  const [legalReacceptVisible, setLegalReacceptVisible] = useState(false);
  // Ref keeps the pending resolver between renders without triggering re-renders
  const legalReacceptResolver = useRef<(() => void) | null>(null);

  useEffect(() => {
    // Register handler: httpClient calls this when 412 is received
    registerLegalReacceptHandler((resolver) => {
      legalReacceptResolver.current = resolver;
      setLegalReacceptVisible(true);
    });
    return () => {
      unregisterLegalReacceptHandler();
    };
  }, []);

  const handleLegalAccepted = useCallback(() => {
    setLegalReacceptVisible(false);
    // Call resolver to retry the original blocked request
    const resolve = legalReacceptResolver.current;
    legalReacceptResolver.current = null;
    resolve?.();
  }, []);

  // Handle confirm-attendance action from push tap
  const handleConfirmAttendance = useCallback(async (appointmentId: number) => {
    try {
      await deviceTokenAPI.confirmAttendance(appointmentId);
    } catch {
      // Best-effort — user can also confirm from the detail screen
    }
    // Navigate to appointment detail regardless of API result
    router.push(`/(client)/(appointments)/${appointmentId}` as never);
  }, [router]);

  // Handle generic push tap — navigate to relevant screen
  const handleNotificationTap = useCallback((data: PushNotificationData) => {
    const route = resolveNotificationRoute(data);
    if (route) {
      router.push(route as never);
    }
  }, [router]);

  // Wire push notifications — only activates when user is authenticated
  usePushNotifications({
    isAuthenticated,
    onConfirmAttendance: handleConfirmAttendance,
    onNotificationTap: handleNotificationTap,
  });

  useEffect(() => {
    if (!loading) {
      SplashScreen.hideAsync().catch(() => {});
    }
  }, [loading]);

  if (loading) {
    return <LoadingSpinner fullScreen message="Cargando..." />;
  }

  return (
    <>
      <StatusBar style="dark" />
      {!isConnected && <OfflineBanner />}
      <InviteDeepLinkHandler />
      <Stack screenOptions={{ headerShown: false }}>
        <Stack.Screen name="(auth)" />
        <Stack.Screen name="(client)" />
        <Stack.Screen name="(professional)" />
        <Stack.Screen name="consumer" />
        <Stack.Screen name="invite" />
        <Stack.Screen name="+not-found" />
      </Stack>
      {/* OR-07: blocking modal rendered above all navigation — non-dismissible by design */}
      <LegalReacceptModal
        visible={legalReacceptVisible}
        onAccepted={handleLegalAccepted}
      />
    </>
  );
}

function RootLayout() {
  return (
    <AuthProvider>
      <NotificationBadgeProvider>
        <RootNavigator />
      </NotificationBadgeProvider>
    </AuthProvider>
  );
}

// WAVE B8 fix M14-03: wrap root with Sentry HOC for navigation tracing + error
// boundary. wrapRoot is a no-op when initSentry didn't run (dev / no DSN), so
// dev experience is unchanged.
export default wrapRoot(RootLayout);
