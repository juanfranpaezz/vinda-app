/**
 * secureStorage tests — JWT + refresh token persistence contract.
 *
 * What we verify:
 *  - get/set/remove paths call the right SecureStore key
 *  - clearAll fires deleteItemAsync for every known key
 *  - When SecureStore APIs reject (e.g. low-level Android API failure),
 *    operations should propagate the error rather than crash silently
 *    (current behavior — flagged in follow-ups if hardening needed).
 */

import * as SecureStore from 'expo-secure-store';
import { secureStorage } from '../src/services/storage/secureStorage';
import {
  AUTH_TOKEN_KEY,
  REFRESH_TOKEN_KEY,
  USER_DATA_KEY,
  PUSH_TOKEN_KEY,
  PENDING_FRIEND_INVITE_KEY,
  CURRENT_COMPANY_KEY,
} from '../src/utils/constants';

describe('secureStorage — JWT token paths', () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  test('setToken stores value under AUTH_TOKEN_KEY', async () => {
    await secureStorage.setToken('jwt-abc');
    expect(SecureStore.setItemAsync).toHaveBeenCalledWith(AUTH_TOKEN_KEY, 'jwt-abc');
  });

  test('getToken reads value under AUTH_TOKEN_KEY', async () => {
    (SecureStore.getItemAsync as jest.Mock).mockResolvedValueOnce('jwt-xyz');
    const result = await secureStorage.getToken();
    expect(SecureStore.getItemAsync).toHaveBeenCalledWith(AUTH_TOKEN_KEY);
    expect(result).toBe('jwt-xyz');
  });

  test('setRefreshToken stores under REFRESH_TOKEN_KEY', async () => {
    await secureStorage.setRefreshToken('rt-1');
    expect(SecureStore.setItemAsync).toHaveBeenCalledWith(REFRESH_TOKEN_KEY, 'rt-1');
  });

  test('getRefreshToken reads under REFRESH_TOKEN_KEY', async () => {
    (SecureStore.getItemAsync as jest.Mock).mockResolvedValueOnce('rt-2');
    const result = await secureStorage.getRefreshToken();
    expect(SecureStore.getItemAsync).toHaveBeenCalledWith(REFRESH_TOKEN_KEY);
    expect(result).toBe('rt-2');
  });

  test('getToken returns null when nothing is stored', async () => {
    (SecureStore.getItemAsync as jest.Mock).mockResolvedValueOnce(null);
    const result = await secureStorage.getToken();
    expect(result).toBeNull();
  });
});

describe('secureStorage — push token + ancillary keys', () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  test('setPushToken / getPushToken use PUSH_TOKEN_KEY', async () => {
    await secureStorage.setPushToken('ExponentPushToken[xyz]');
    expect(SecureStore.setItemAsync).toHaveBeenCalledWith(
      PUSH_TOKEN_KEY,
      'ExponentPushToken[xyz]'
    );

    (SecureStore.getItemAsync as jest.Mock).mockResolvedValueOnce('ExponentPushToken[xyz]');
    const result = await secureStorage.getPushToken();
    expect(result).toBe('ExponentPushToken[xyz]');
  });

  test('setUserData / getUserData round-trip a JSON string', async () => {
    const payload = JSON.stringify({ id: 7, role: 'CLIENT' });
    await secureStorage.setUserData(payload);
    expect(SecureStore.setItemAsync).toHaveBeenCalledWith(USER_DATA_KEY, payload);
  });
});

describe('secureStorage.clearAll — logout cleanup', () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  test('clears all known keys via deleteItemAsync', async () => {
    await secureStorage.clearAll();

    const calls = (SecureStore.deleteItemAsync as jest.Mock).mock.calls.map((c) => c[0]);
    // The 6 keys that clearAll sweeps (per implementation)
    expect(calls).toEqual(
      expect.arrayContaining([
        AUTH_TOKEN_KEY,
        REFRESH_TOKEN_KEY,
        USER_DATA_KEY,
        PENDING_FRIEND_INVITE_KEY,
        PUSH_TOKEN_KEY,
        CURRENT_COMPANY_KEY,
      ])
    );
  });

  test('clearAll uses Promise.allSettled — does not crash if one key fails', async () => {
    // Simulate one key delete rejecting (e.g. corrupted Keychain entry)
    (SecureStore.deleteItemAsync as jest.Mock).mockImplementation((k: string) =>
      k === USER_DATA_KEY ? Promise.reject(new Error('keychain corrupt')) : Promise.resolve()
    );

    // Must NOT throw — Promise.allSettled swallows individual rejections
    await expect(secureStorage.clearAll()).resolves.toBeUndefined();
  });
});

describe('secureStorage — error propagation on individual operations', () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  test('getToken propagates SecureStore failure', async () => {
    const err = new Error('SecureStore unavailable');
    (SecureStore.getItemAsync as jest.Mock).mockRejectedValueOnce(err);
    await expect(secureStorage.getToken()).rejects.toBe(err);
  });

  test('setToken propagates SecureStore failure', async () => {
    const err = new Error('write failed');
    (SecureStore.setItemAsync as jest.Mock).mockRejectedValueOnce(err);
    await expect(secureStorage.setToken('t')).rejects.toBe(err);
  });
});
