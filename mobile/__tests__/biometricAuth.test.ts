/**
 * Biometric auth tests — verifies WAVE B8 M14-05 contract.
 *
 * What we verify:
 *  - getBiometricCapabilities returns {hasHardware, isEnrolled, isAvailable}
 *  - Web platform always returns isAvailable=false (no native biometrics)
 *  - authenticate() success path returns {success: true}
 *  - authenticate() error mapping → user_cancel / lockout / unavailable / unknown
 *  - isBiometricEnabled / setBiometricEnabled persist via SecureStore correctly
 *  - enableBiometricGate flow: caps check → authenticate → persist toggle
 *  - On caps failure (no hardware), enableBiometricGate returns ok=false without prompting
 *  - On user_cancel, enableBiometricGate returns ok=false and does NOT persist toggle
 */

import * as LocalAuthentication from 'expo-local-authentication';
import * as SecureStore from 'expo-secure-store';
import { Platform } from 'react-native';

// Mock expo-local-authentication
jest.mock('expo-local-authentication', () => ({
  hasHardwareAsync: jest.fn(),
  isEnrolledAsync: jest.fn(),
  supportedAuthenticationTypesAsync: jest.fn(),
  authenticateAsync: jest.fn(),
  AuthenticationType: { FINGERPRINT: 1, FACIAL_RECOGNITION: 2, IRIS: 3 },
}));

import {
  getBiometricCapabilities,
  authenticate,
  isBiometricEnabled,
  setBiometricEnabled,
  enableBiometricGate,
  __clearBiometricStateForTests,
} from '../src/services/auth/biometricAuth';

describe('biometricAuth — capabilities', () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  test('returns isAvailable=true when hardware + enrolled', async () => {
    (LocalAuthentication.hasHardwareAsync as jest.Mock).mockResolvedValue(true);
    (LocalAuthentication.isEnrolledAsync as jest.Mock).mockResolvedValue(true);
    (LocalAuthentication.supportedAuthenticationTypesAsync as jest.Mock).mockResolvedValue([2]);

    const caps = await getBiometricCapabilities();
    expect(caps.hasHardware).toBe(true);
    expect(caps.isEnrolled).toBe(true);
    expect(caps.isAvailable).toBe(true);
    expect(caps.supportedTypes).toEqual([2]);
  });

  test('returns isAvailable=false when hardware exists but not enrolled', async () => {
    (LocalAuthentication.hasHardwareAsync as jest.Mock).mockResolvedValue(true);
    (LocalAuthentication.isEnrolledAsync as jest.Mock).mockResolvedValue(false);
    (LocalAuthentication.supportedAuthenticationTypesAsync as jest.Mock).mockResolvedValue([]);

    const caps = await getBiometricCapabilities();
    expect(caps.hasHardware).toBe(true);
    expect(caps.isEnrolled).toBe(false);
    expect(caps.isAvailable).toBe(false);
  });

  test('returns all-false when native module throws', async () => {
    (LocalAuthentication.hasHardwareAsync as jest.Mock).mockRejectedValue(new Error('nope'));

    const caps = await getBiometricCapabilities();
    expect(caps.hasHardware).toBe(false);
    expect(caps.isAvailable).toBe(false);
  });

  test('web platform short-circuits — never calls native APIs', async () => {
    const orig = Platform.OS;
    Object.defineProperty(Platform, 'OS', { get: () => 'web', configurable: true });

    const caps = await getBiometricCapabilities();
    expect(caps.isAvailable).toBe(false);
    expect(LocalAuthentication.hasHardwareAsync).not.toHaveBeenCalled();

    Object.defineProperty(Platform, 'OS', { get: () => orig, configurable: true });
  });
});

describe('biometricAuth — authenticate()', () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  test('returns success:true when LocalAuthentication succeeds', async () => {
    (LocalAuthentication.authenticateAsync as jest.Mock).mockResolvedValue({ success: true });

    const result = await authenticate('Test');
    expect(result.success).toBe(true);
  });

  test('maps user_cancel error to reason=user_cancel', async () => {
    (LocalAuthentication.authenticateAsync as jest.Mock).mockResolvedValue({
      success: false,
      error: 'user_cancel',
    });
    const result = await authenticate();
    expect(result.success).toBe(false);
    expect(result.reason).toBe('user_cancel');
  });

  test('maps lockout error to reason=lockout', async () => {
    (LocalAuthentication.authenticateAsync as jest.Mock).mockResolvedValue({
      success: false,
      error: 'lockout',
    });
    const result = await authenticate();
    expect(result.reason).toBe('lockout');
  });

  test('maps unknown errors to reason=unknown', async () => {
    (LocalAuthentication.authenticateAsync as jest.Mock).mockResolvedValue({
      success: false,
      error: 'something-weird',
    });
    const result = await authenticate();
    expect(result.reason).toBe('unknown');
  });

  test('returns unavailable on web', async () => {
    const orig = Platform.OS;
    Object.defineProperty(Platform, 'OS', { get: () => 'web', configurable: true });

    const result = await authenticate();
    expect(result.success).toBe(false);
    expect(result.reason).toBe('unavailable');
    expect(LocalAuthentication.authenticateAsync).not.toHaveBeenCalled();

    Object.defineProperty(Platform, 'OS', { get: () => orig, configurable: true });
  });

  test('returns unknown reason when LocalAuthentication throws', async () => {
    (LocalAuthentication.authenticateAsync as jest.Mock).mockRejectedValue(new Error('boom'));
    const result = await authenticate();
    expect(result.success).toBe(false);
    expect(result.reason).toBe('unknown');
  });
});

describe('biometricAuth — toggle persistence', () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  test('isBiometricEnabled returns false by default', async () => {
    (SecureStore.getItemAsync as jest.Mock).mockResolvedValueOnce(null);
    expect(await isBiometricEnabled()).toBe(false);
  });

  test('isBiometricEnabled returns true after setBiometricEnabled(true)', async () => {
    await setBiometricEnabled(true);
    expect(SecureStore.setItemAsync).toHaveBeenCalledWith('vinda_biometric_enabled', '1');

    (SecureStore.getItemAsync as jest.Mock).mockResolvedValueOnce('1');
    expect(await isBiometricEnabled()).toBe(true);
  });

  test('setBiometricEnabled(false) deletes key', async () => {
    await setBiometricEnabled(false);
    expect(SecureStore.deleteItemAsync).toHaveBeenCalledWith('vinda_biometric_enabled');
  });

  test('isBiometricEnabled returns false on SecureStore error (defensive)', async () => {
    (SecureStore.getItemAsync as jest.Mock).mockRejectedValueOnce(new Error('keychain'));
    expect(await isBiometricEnabled()).toBe(false);
  });
});

describe('biometricAuth — enableBiometricGate flow', () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  test('refuses when no hardware', async () => {
    (LocalAuthentication.hasHardwareAsync as jest.Mock).mockResolvedValue(false);
    (LocalAuthentication.isEnrolledAsync as jest.Mock).mockResolvedValue(false);
    (LocalAuthentication.supportedAuthenticationTypesAsync as jest.Mock).mockResolvedValue([]);

    const result = await enableBiometricGate();
    expect(result.ok).toBe(false);
    expect(result.reason).toMatch(/no soporta/i);
    expect(LocalAuthentication.authenticateAsync).not.toHaveBeenCalled();
  });

  test('refuses when no biometric enrolled', async () => {
    (LocalAuthentication.hasHardwareAsync as jest.Mock).mockResolvedValue(true);
    (LocalAuthentication.isEnrolledAsync as jest.Mock).mockResolvedValue(false);
    (LocalAuthentication.supportedAuthenticationTypesAsync as jest.Mock).mockResolvedValue([]);

    const result = await enableBiometricGate();
    expect(result.ok).toBe(false);
    expect(result.reason).toMatch(/no tenés biometría/i);
  });

  test('does NOT persist toggle when biometric prompt fails', async () => {
    await __clearBiometricStateForTests();
    (LocalAuthentication.hasHardwareAsync as jest.Mock).mockResolvedValue(true);
    (LocalAuthentication.isEnrolledAsync as jest.Mock).mockResolvedValue(true);
    (LocalAuthentication.supportedAuthenticationTypesAsync as jest.Mock).mockResolvedValue([2]);
    (LocalAuthentication.authenticateAsync as jest.Mock).mockResolvedValue({
      success: false,
      error: 'user_cancel',
    });

    const result = await enableBiometricGate();
    expect(result.ok).toBe(false);
    // setItemAsync NOT called for the biometric key on failure
    const calls = (SecureStore.setItemAsync as jest.Mock).mock.calls;
    expect(calls.find((c) => c[0] === 'vinda_biometric_enabled')).toBeUndefined();
  });

  test('persists toggle when full flow succeeds', async () => {
    (LocalAuthentication.hasHardwareAsync as jest.Mock).mockResolvedValue(true);
    (LocalAuthentication.isEnrolledAsync as jest.Mock).mockResolvedValue(true);
    (LocalAuthentication.supportedAuthenticationTypesAsync as jest.Mock).mockResolvedValue([2]);
    (LocalAuthentication.authenticateAsync as jest.Mock).mockResolvedValue({ success: true });

    const result = await enableBiometricGate();
    expect(result.ok).toBe(true);
    expect(SecureStore.setItemAsync).toHaveBeenCalledWith('vinda_biometric_enabled', '1');
  });
});
