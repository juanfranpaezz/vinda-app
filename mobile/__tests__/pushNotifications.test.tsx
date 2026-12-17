/**
 * Push notification tests — exercise usePushNotifications hook contract.
 *
 * Why no standalone registerForPushNotificationsAsync function exists: the project
 * uses a React hook (src/hooks/usePushNotifications.ts) that handles the full
 * permission → token → backend registration cycle internally.
 *
 * What we verify:
 *  - Permissions GRANTED → getExpoPushTokenAsync called → deviceTokenAPI.registerToken called
 *  - Permissions DENIED → no token fetch, no backend call, no crash
 *  - isAuthenticated=false → no work attempted
 *  - Web platform → silent skip
 */

// Mocks BEFORE imports
jest.mock('../src/services/api/deviceTokenAPI', () => ({
  deviceTokenAPI: {
    registerToken: jest.fn(() => Promise.resolve()),
  },
}));

import React from 'react';
import { render, waitFor } from '@testing-library/react-native';
import * as Notifications from 'expo-notifications';
import { Platform } from 'react-native';
import { usePushNotifications } from '../src/hooks/usePushNotifications';
import { deviceTokenAPI } from '../src/services/api/deviceTokenAPI';

const TestHarness: React.FC<{ isAuthenticated: boolean }> = ({ isAuthenticated }) => {
  usePushNotifications({ isAuthenticated });
  return null;
};

describe('usePushNotifications hook', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    (Notifications.getPermissionsAsync as jest.Mock).mockResolvedValue({ status: 'granted' });
    (Notifications.requestPermissionsAsync as jest.Mock).mockResolvedValue({ status: 'granted' });
    (Notifications.getExpoPushTokenAsync as jest.Mock).mockResolvedValue({
      data: 'ExponentPushToken[abcd1234]',
    });
  });

  test('does nothing when isAuthenticated=false', async () => {
    render(<TestHarness isAuthenticated={false} />);
    // Wait one tick — no async work should fire
    await new Promise((r) => setImmediate(r));
    expect(Notifications.getPermissionsAsync).not.toHaveBeenCalled();
    expect(deviceTokenAPI.registerToken).not.toHaveBeenCalled();
  });

  test('registers token with backend when permission granted', async () => {
    render(<TestHarness isAuthenticated={true} />);

    await waitFor(() => {
      expect(deviceTokenAPI.registerToken).toHaveBeenCalledTimes(1);
    });
    const call = (deviceTokenAPI.registerToken as jest.Mock).mock.calls[0][0];
    expect(call.token).toBe('ExponentPushToken[abcd1234]');
    expect(['IOS', 'ANDROID']).toContain(call.platform);
  });

  test('skips registration silently if user denies permission', async () => {
    (Notifications.getPermissionsAsync as jest.Mock).mockResolvedValue({ status: 'denied' });
    (Notifications.requestPermissionsAsync as jest.Mock).mockResolvedValue({ status: 'denied' });

    render(<TestHarness isAuthenticated={true} />);

    // Wait until any pending promise chain resolves
    await new Promise((r) => setImmediate(r));
    await new Promise((r) => setImmediate(r));

    expect(Notifications.getExpoPushTokenAsync).not.toHaveBeenCalled();
    expect(deviceTokenAPI.registerToken).not.toHaveBeenCalled();
  });

  test('does not crash if getExpoPushTokenAsync throws (best-effort path)', async () => {
    (Notifications.getExpoPushTokenAsync as jest.Mock).mockRejectedValue(
      new Error('FCM unavailable')
    );

    expect(() => render(<TestHarness isAuthenticated={true} />)).not.toThrow();

    // No backend call should be made if token fetch failed
    await new Promise((r) => setImmediate(r));
    await new Promise((r) => setImmediate(r));
    expect(deviceTokenAPI.registerToken).not.toHaveBeenCalled();
  });

  test('skips on web platform', async () => {
    const originalOS = Platform.OS;
    Object.defineProperty(Platform, 'OS', { get: () => 'web', configurable: true });

    render(<TestHarness isAuthenticated={true} />);
    await new Promise((r) => setImmediate(r));

    expect(Notifications.getPermissionsAsync).not.toHaveBeenCalled();
    expect(deviceTokenAPI.registerToken).not.toHaveBeenCalled();

    Object.defineProperty(Platform, 'OS', { get: () => originalOS, configurable: true });
  });
});
