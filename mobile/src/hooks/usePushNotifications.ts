import { useEffect, useRef } from 'react';
import * as Notifications from 'expo-notifications';
import { Platform } from 'react-native';
import { deviceTokenAPI } from '../services/api/deviceTokenAPI';
import { secureStorage } from '../services/storage/secureStorage';
import { getDeviceId } from '../services/device/deviceIdentity';
import type { PushNotificationData } from '../types/api';

const EXPO_PROJECT_ID = '52b1df5c-37dd-445e-8652-5fe437972098';

/**
 * Configura cómo se muestran las notificaciones cuando la app está en primer plano.
 * Debe llamarse una vez al inicio de la app (antes de cualquier componente).
 */
Notifications.setNotificationHandler({
  handleNotification: async () => ({
    shouldShowAlert: true,
    shouldPlaySound: true,
    shouldSetBadge: false,
    // En iOS, mostrar la notificación aunque la app esté en primer plano
    shouldShowBanner: true,
    shouldShowList: true,
  }),
});

/**
 * Hook para gestionar push notifications via Expo.
 *
 * Uso:
 * ```tsx
 * // En el componente raíz (después de login):
 * usePushNotifications({
 *   isAuthenticated: true,
 *   onConfirmAttendance: (appointmentId) => { ... },
 * });
 * ```
 *
 * Qué hace:
 * 1. Solicita permisos de notificación al usuario
 * 2. Obtiene el Expo Push Token y lo registra en el backend (con deviceId estable)
 * 3. Escucha notificaciones recibidas (foreground)
 * 4. Escucha taps en notificaciones (background/killed)
 * 5. Si la notificación tiene action=CONFIRM_ATTENDANCE, llama onConfirmAttendance
 * 6. WAVE B8 M14-11: al mount, también procesa la notificación INICIAL (cold-start tap)
 *    via getLastNotificationResponseAsync — sin esto, tapear una push desde el lockscreen
 *    abría la app pero quedaba en home, no navegaba al destino correcto.
 *
 * Limitaciones Expo Go:
 * - Expo Go en Android usa el projectId de Expo para routing interno
 * - En producción (EAS Build) se usa el projectId del proyecto
 * - Los push tokens funcionan en Expo Go para testing
 */
export interface UsePushNotificationsOptions {
  /** true cuando el usuario está autenticado y tiene JWT válido */
  isAuthenticated: boolean;
  /** Callback cuando el usuario toca "Confirmar asistencia" en una push */
  onConfirmAttendance?: (appointmentId: number) => void;
  /** Callback cuando el usuario toca cualquier push (para navegar) */
  onNotificationTap?: (data: PushNotificationData) => void;
}

/**
 * Internal: dispatches a tap-response payload through the same callbacks used
 * by the runtime listener. Extracted so cold-start taps and runtime taps share
 * the exact same code path (avoid drift between two impls).
 */
function dispatchNotificationResponse(
  response: Notifications.NotificationResponse,
  onConfirmAttendance?: (appointmentId: number) => void,
  onNotificationTap?: (data: PushNotificationData) => void,
): void {
  const data = response.notification.request.content.data as PushNotificationData;
  if (!data) return;

  if (__DEV__) console.log('[Push] Tap dispatched:', data?.type, data?.action);

  if (data.action === 'CONFIRM_ATTENDANCE' && data.appointmentId != null) {
    const appointmentId = Number(data.appointmentId);
    if (!isNaN(appointmentId)) {
      onConfirmAttendance?.(appointmentId);
    }
  }

  onNotificationTap?.(data);
}

export function usePushNotifications({
  isAuthenticated,
  onConfirmAttendance,
  onNotificationTap,
}: UsePushNotificationsOptions): void {
  const notificationListener = useRef<Notifications.EventSubscription | null>(null);
  const responseListener = useRef<Notifications.EventSubscription | null>(null);
  const tokenRegistered = useRef(false);
  /**
   * WAVE B8 M14-11: guard so we only process the cold-start "initial response"
   * once per app session. Without this, a navigation triggered by getLast... could
   * fire again if the hook re-runs (auth state change), accidentally re-navigating.
   */
  const initialResponseProcessed = useRef(false);

  useEffect(() => {
    if (!isAuthenticated) {
      tokenRegistered.current = false;
      return;
    }

    // Web no soporta push de Expo — skip silencioso
    if (Platform.OS === 'web') {
      return;
    }

    let isMounted = true;

    const registerForPushNotifications = async () => {
      try {
        // Verificar permisos existentes
        const { status: existingStatus } = await Notifications.getPermissionsAsync();
        let finalStatus = existingStatus;

        // Si no tenemos permisos, los pedimos
        if (existingStatus !== 'granted') {
          const { status } = await Notifications.requestPermissionsAsync();
          finalStatus = status;
        }

        if (finalStatus !== 'granted') {
          // Usuario rechazó permisos — no mostramos error, las notificaciones son opcionales
          if (__DEV__) console.log('[Push] Permission not granted by user');
          return;
        }

        // Obtener el Expo Push Token
        const tokenData = await Notifications.getExpoPushTokenAsync({
          projectId: EXPO_PROJECT_ID,
        });

        if (!isMounted || tokenRegistered.current) return;

        const token = tokenData.data;
        const platform = Platform.OS === 'ios' ? 'IOS' : 'ANDROID';
        // WAVE B8 M14-07: stable per-installation device id for backend dedup
        const deviceId = await getDeviceId();

        // Registrar en el backend
        await deviceTokenAPI.registerToken({ token, platform, deviceId });
        // Persist token locally so logout can unregister it
        await secureStorage.setPushToken(token);
        tokenRegistered.current = true;
        if (__DEV__) console.log('[Push] Token registered:', token.slice(0, 30) + '...', 'device:', deviceId.slice(0, 8));

      } catch (error) {
        // No mostramos error al usuario — push es best-effort
        if (__DEV__) console.error('[Push] Error registering token:', error);
      }
    };

    registerForPushNotifications();

    /**
     * WAVE B8 fix M14-11: cold-start tap navigation.
     *
     * `addNotificationResponseReceivedListener` only captures taps while the
     * listener is alive in JS. If the app was KILLED and the user tapped a push
     * from the lockscreen / notification center, iOS/Android launch the app and
     * the response is buffered as the "last response". Without explicitly reading
     * it, that initial tap is lost — user lands on home instead of the intended
     * route (e.g. appointment detail).
     *
     * Idempotent via `initialResponseProcessed` ref so re-renders don't re-navigate.
     */
    Notifications.getLastNotificationResponseAsync()
      .then((response) => {
        if (!isMounted || !response || initialResponseProcessed.current) return;
        initialResponseProcessed.current = true;
        dispatchNotificationResponse(response, onConfirmAttendance, onNotificationTap);
      })
      .catch((error) => {
        if (__DEV__) console.error('[Push] Error reading last response:', error);
      });

    // Listener para notificaciones recibidas mientras la app está en primer plano
    notificationListener.current = Notifications.addNotificationReceivedListener(
      (notification) => {
        const data = notification.request.content.data as PushNotificationData;
        if (__DEV__) console.log('[Push] Received in foreground:', data?.type);
        // La notificación ya se muestra automáticamente gracias a setNotificationHandler
      }
    );

    // Listener para cuando el usuario toca una notificación (desde background o killed)
    responseListener.current = Notifications.addNotificationResponseReceivedListener(
      (response) => {
        dispatchNotificationResponse(response, onConfirmAttendance, onNotificationTap);
      }
    );

    return () => {
      isMounted = false;
      if (notificationListener.current) {
        notificationListener.current.remove();
      }
      if (responseListener.current) {
        responseListener.current.remove();
      }
    };
  }, [isAuthenticated, onConfirmAttendance, onNotificationTap]);
}
