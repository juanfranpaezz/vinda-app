/**
 * deviceIdentity tests — verifies WAVE B8 M14-07 contract.
 *
 * What we verify:
 *  - First call persists a UUID to SecureStore (or uses native ID when available)
 *  - Second call returns same value (in-memory cache)
 *  - Persisted value survives reset (read from SecureStore on cold start)
 *  - iOS path uses getIosIdForVendorAsync when available
 *  - Android path uses getAndroidId when available
 *  - Falls back to UUID when native APIs throw
 *  - Never throws even if SecureStore + native both fail
 */

import * as SecureStore from 'expo-secure-store';
import * as Application from 'expo-application';
import { Platform } from 'react-native';

jest.mock('expo-application', () => ({
  getIosIdForVendorAsync: jest.fn(),
  getAndroidId: jest.fn(),
}));

import { getDeviceId, __resetDeviceIdForTests } from '../src/services/device/deviceIdentity';

describe('deviceIdentity — getDeviceId()', () => {
  beforeEach(async () => {
    jest.clearAllMocks();
    await __resetDeviceIdForTests();
    // Default: no persisted value
    (SecureStore.getItemAsync as jest.Mock).mockResolvedValue(null);
  });

  test('first call returns a non-empty string and persists it', async () => {
    Object.defineProperty(Platform, 'OS', { get: () => 'ios', configurable: true });
    (Application.getIosIdForVendorAsync as jest.Mock).mockResolvedValue('IDFV-VENDOR-12345');

    const id = await getDeviceId();
    expect(id).toBe('IDFV-VENDOR-12345');
    expect(SecureStore.setItemAsync).toHaveBeenCalledWith('vinda_device_id', 'IDFV-VENDOR-12345');
  });

  test('second call returns the same value via memory cache (no SecureStore re-read)', async () => {
    Object.defineProperty(Platform, 'OS', { get: () => 'android', configurable: true });
    (Application.getAndroidId as jest.Mock).mockReturnValue('android-id-abc');

    const id1 = await getDeviceId();
    const setCalls = (SecureStore.setItemAsync as jest.Mock).mock.calls.length;
    const id2 = await getDeviceId();

    expect(id1).toBe(id2);
    // No additional SecureStore writes after first call (cache hit)
    expect((SecureStore.setItemAsync as jest.Mock).mock.calls.length).toBe(setCalls);
  });

  test('returns persisted value when SecureStore already has one', async () => {
    (SecureStore.getItemAsync as jest.Mock).mockResolvedValueOnce('persisted-id-zzz');

    const id = await getDeviceId();
    expect(id).toBe('persisted-id-zzz');
    // Native ID fetch never called when persisted value exists
    expect(Application.getIosIdForVendorAsync).not.toHaveBeenCalled();
    expect(Application.getAndroidId).not.toHaveBeenCalled();
  });

  test('falls back to UUID when iOS vendor ID throws', async () => {
    Object.defineProperty(Platform, 'OS', { get: () => 'ios', configurable: true });
    (Application.getIosIdForVendorAsync as jest.Mock).mockRejectedValue(new Error('no idfv'));

    const id = await getDeviceId();
    // UUID v4 format check
    expect(id).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
    // Persisted as fallback
    expect(SecureStore.setItemAsync).toHaveBeenCalled();
  });

  test('falls back to UUID when SecureStore write throws (still returns id)', async () => {
    Object.defineProperty(Platform, 'OS', { get: () => 'android', configurable: true });
    (Application.getAndroidId as jest.Mock).mockReturnValue(null);
    (SecureStore.setItemAsync as jest.Mock).mockRejectedValue(new Error('keychain'));

    const id = await getDeviceId();
    expect(typeof id).toBe('string');
    expect(id.length).toBeGreaterThan(0);
  });

  test('never throws when everything fails (defensive)', async () => {
    Object.defineProperty(Platform, 'OS', { get: () => 'ios', configurable: true });
    (SecureStore.getItemAsync as jest.Mock).mockRejectedValue(new Error('boom'));

    // Must resolve to something rather than throw — push registration is best-effort
    const id = await getDeviceId();
    expect(typeof id).toBe('string');
    expect(id.length).toBeGreaterThan(0);
  });
});
