import * as Application from 'expo-application';
import * as SecureStore from 'expo-secure-store';
import { Platform } from 'react-native';

/**
 * WAVE B8 fix M14-07: stable per-installation device identifier so backend
 * deduplicates push tokens by (user, device) instead of (user, token).
 *
 * Why: pre-WAVE-B8 the mobile sent only `{token, platform}`. If user A had iPhone
 * + iPad and refreshed Expo Push Token (rotates over time), backend stored both
 * (user_A, oldToken) and (user_A, newToken) under the same device → duplicate
 * push notifications to the same physical device.
 *
 * Strategy: hash a per-installation persistent ID stored in SecureStore. We can't
 * use Apple's IDFA (privacy + tracking opt-out). We can't use Android ANDROID_ID
 * directly (deprecated, often null). Instead:
 *   - iOS:  Application.getIosIdForVendorAsync() → stable per (vendor, device)
 *   - Android: Application.getAndroidId() → stable per (app install, device)
 *   - Fallback: random UUID generated on first call, persisted in SecureStore
 *
 * The identifier is stored in SecureStore under `vinda_device_id` so it survives
 * Expo OTA updates but resets on app uninstall — which is the desired semantics
 * (uninstall = "this device no longer wants pushes for this app").
 */

const DEVICE_ID_KEY = 'vinda_device_id';

/**
 * In-memory cache so we hit SecureStore once per session.
 */
let cachedDeviceId: string | null = null;

/**
 * Generates a UUID v4 without bringing in a crypto polyfill — RFC 4122 compliant
 * via Math.random (acceptable for non-cryptographic device identification).
 */
function uuidv4(): string {
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    const v = c === 'x' ? r : (r & 0x3) | 0x8;
    return v.toString(16);
  });
}

/**
 * Returns a stable identifier for this app installation on this device.
 * Best-effort; never throws. If everything fails, returns a random UUID
 * cached only in memory (re-generated on next cold start) — that's still
 * better than `null`.
 */
export async function getDeviceId(): Promise<string> {
  if (cachedDeviceId) return cachedDeviceId;

  try {
    // Layer 1: persisted UUID from previous session
    const persisted = await SecureStore.getItemAsync(DEVICE_ID_KEY);
    if (persisted) {
      cachedDeviceId = persisted;
      return persisted;
    }

    // Layer 2: native vendor/install identifier (preferred for first-write)
    let nativeId: string | null = null;
    if (Platform.OS === 'ios') {
      try {
        nativeId = await Application.getIosIdForVendorAsync();
      } catch {
        /* fall through to UUID */
      }
    } else if (Platform.OS === 'android') {
      try {
        // Application.getAndroidId() is sync in expo-application
        nativeId = Application.getAndroidId();
      } catch {
        /* fall through to UUID */
      }
    }

    const id = nativeId ?? uuidv4();
    try {
      await SecureStore.setItemAsync(DEVICE_ID_KEY, id);
    } catch {
      // SecureStore write failure shouldn't break push registration
    }
    cachedDeviceId = id;
    return id;
  } catch {
    const fallback = uuidv4();
    cachedDeviceId = fallback;
    return fallback;
  }
}

/**
 * Test reset — drops in-memory + persisted ID so the next call re-generates.
 * Only intended for jest tests.
 */
export async function __resetDeviceIdForTests(): Promise<void> {
  cachedDeviceId = null;
  try {
    await SecureStore.deleteItemAsync(DEVICE_ID_KEY);
  } catch {
    /* ignore */
  }
}
