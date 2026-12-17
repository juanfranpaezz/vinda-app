// Jest setup for VINDA mobile (Expo SDK 55 + React Native 0.83)
// Mocks Expo native modules so tests can run in Node/jsdom environment.
// Why: native modules require an actual device/emulator; without these mocks
// any import chain that touches expo-secure-store / expo-notifications crashes.

jest.mock('expo-secure-store', () => ({
  getItemAsync: jest.fn(() => Promise.resolve(null)),
  setItemAsync: jest.fn(() => Promise.resolve()),
  deleteItemAsync: jest.fn(() => Promise.resolve()),
  // Newer expo-secure-store option enums — kept as no-ops
  WHEN_UNLOCKED: 'WHEN_UNLOCKED',
  WHEN_UNLOCKED_THIS_DEVICE_ONLY: 'WHEN_UNLOCKED_THIS_DEVICE_ONLY',
}));

jest.mock('expo-notifications', () => ({
  setNotificationHandler: jest.fn(),
  getPermissionsAsync: jest.fn(() => Promise.resolve({ status: 'granted' })),
  requestPermissionsAsync: jest.fn(() => Promise.resolve({ status: 'granted' })),
  getExpoPushTokenAsync: jest.fn(() =>
    Promise.resolve({ data: 'ExponentPushToken[xxxxxxxxxxxx]' })
  ),
  // WAVE B8 fix M14-11: cold-start tap reads "last notification response".
  // Default returns null (no buffered tap) so happy-path tests don't navigate unexpectedly.
  getLastNotificationResponseAsync: jest.fn(() => Promise.resolve(null)),
  addNotificationReceivedListener: jest.fn(() => ({ remove: jest.fn() })),
  addNotificationResponseReceivedListener: jest.fn(() => ({ remove: jest.fn() })),
  removeNotificationSubscription: jest.fn(),
}));

jest.mock('expo-haptics', () => ({
  impactAsync: jest.fn(() => Promise.resolve()),
  notificationAsync: jest.fn(() => Promise.resolve()),
  selectionAsync: jest.fn(() => Promise.resolve()),
  ImpactFeedbackStyle: { Light: 'light', Medium: 'medium', Heavy: 'heavy' },
  NotificationFeedbackType: { Success: 'success', Warning: 'warning', Error: 'error' },
}));

jest.mock('expo-linking', () => ({
  openURL: jest.fn(() => Promise.resolve(true)),
  canOpenURL: jest.fn(() => Promise.resolve(true)),
  createURL: jest.fn((path) => `vinda://${path}`),
}));

// WAVE B8 fix M14-07: deviceIdentity uses expo-application for native vendor IDs.
// Default mock returns null so deviceIdentity falls back to UUID generation;
// individual tests can override these with mockReturnValue / mockResolvedValue.
jest.mock('expo-application', () => ({
  getIosIdForVendorAsync: jest.fn(() => Promise.resolve(null)),
  getAndroidId: jest.fn(() => null),
  // Also stub commonly-used metadata fields in case other call sites import them
  applicationName: 'VINDA',
  applicationId: 'com.vinda.app',
  nativeApplicationVersion: '1.0.0',
  nativeBuildVersion: '1',
}));

// WAVE B8 fix M14-05: biometric auth uses expo-local-authentication.
// Default mock simulates a device WITHOUT biometric hardware so tests that don't
// care about biometrics (most) get a clean disabled path. Individual tests
// override per-call.
jest.mock('expo-local-authentication', () => ({
  hasHardwareAsync: jest.fn(() => Promise.resolve(false)),
  isEnrolledAsync: jest.fn(() => Promise.resolve(false)),
  supportedAuthenticationTypesAsync: jest.fn(() => Promise.resolve([])),
  authenticateAsync: jest.fn(() => Promise.resolve({ success: false, error: 'unavailable' })),
  AuthenticationType: { FINGERPRINT: 1, FACIAL_RECOGNITION: 2, IRIS: 3 },
}));

// WAVE B8 fix M14-04: MP checkout uses expo-web-browser. Mock so booking-flow
// tests don't try to open a real browser.
jest.mock('expo-web-browser', () => ({
  openBrowserAsync: jest.fn(() => Promise.resolve({ type: 'cancel' })),
  dismissBrowser: jest.fn(),
  WebBrowserResultType: { CANCEL: 'cancel', DISMISS: 'dismiss', OPENED: 'opened' },
}));

// Reanimated mock — required by RTL when components import animations
jest.mock('react-native-reanimated', () => {
  // Inline minimal mock; the full mock from reanimated/mock pulls react-native internals
  // which conflict with jest-expo's transform.
  const View = require('react-native').View;
  return {
    __esModule: true,
    default: { View, createAnimatedComponent: (c) => c },
    View,
    useSharedValue: (v) => ({ value: v }),
    useAnimatedStyle: () => ({}),
    withTiming: (v) => v,
    withSpring: (v) => v,
    runOnJS: (fn) => fn,
    interpolate: (v) => v,
    Extrapolate: { CLAMP: 'clamp' },
  };
});

// Silence the "act(...) is required" noise from RTL during async state updates in tests
// where we already wrap the assertions appropriately.
jest.spyOn(console, 'error').mockImplementation((...args) => {
  const first = args[0];
  if (typeof first === 'string' && first.includes('not wrapped in act')) return;
  // Forward other errors
  // eslint-disable-next-line no-console
  console.warn(...args);
});
