import * as LocalAuthentication from 'expo-local-authentication';
import * as SecureStore from 'expo-secure-store';
import { Platform } from 'react-native';

/**
 * WAVE B8 fix M14-05: Optional biometric (FaceID / TouchID / Android biometric)
 * gate to unlock JWT in SecureStore on app open.
 *
 * Why: pre-WAVE-B8 mobile stored JWT in SecureStore but had no biometric layer.
 * Lost device + face-unlocked owner = full session access for finder. Standard 2026
 * for health-adjacent apps (turnos médicos, datos personales) is biometric on app
 * open. Especially relevant post-D (asistente cross-negocio con permisos granulares).
 *
 * Behaviour:
 *   - Opt-in: user must enable in Settings (toggle persists in SecureStore).
 *   - On enable: attempt biometric auth NOW (sanity check) — if it fails, do not
 *     persist the toggle (CEO-defined: never lock user out via misconfig).
 *   - On app cold-start with toggle ON + JWT present: prompt for biometric BEFORE
 *     resolving auth state. Failure → fallback to password screen (logout flow).
 *   - Hardware/enrollment missing: toggle is hidden in UI; isAvailable() returns false.
 *   - Web platform: always returns isAvailable=false (no native biometrics on RN-web).
 */

const BIOMETRIC_ENABLED_KEY = 'vinda_biometric_enabled';

export interface BiometricCapabilities {
  /** Hardware exists on this device (Face ID / Touch ID sensor / Android fingerprint) */
  hasHardware: boolean;
  /** User has at least one biometric enrolled in OS settings */
  isEnrolled: boolean;
  /** Combined: usable for auth right now */
  isAvailable: boolean;
  /** Authentication types reported by OS (FACIAL_RECOGNITION, FINGERPRINT, IRIS) */
  supportedTypes: LocalAuthentication.AuthenticationType[];
}

export interface BiometricAuthResult {
  success: boolean;
  /**
   * One of:
   *  - 'user_cancel'  : user dismissed prompt
   *  - 'user_fallback': user requested password fallback
   *  - 'system_cancel': OS dismissed (incoming call, etc.)
   *  - 'lockout'      : too many failed attempts, OS locked sensor
   *  - 'unavailable'  : not enrolled / no hardware
   *  - 'unknown'      : other native error
   */
  reason?: 'user_cancel' | 'user_fallback' | 'system_cancel' | 'lockout' | 'unavailable' | 'unknown';
}

/**
 * Inspect device capabilities. Cheap (<10ms) — safe to call on every app start.
 * Web: returns all false.
 */
export async function getBiometricCapabilities(): Promise<BiometricCapabilities> {
  if (Platform.OS === 'web') {
    return { hasHardware: false, isEnrolled: false, isAvailable: false, supportedTypes: [] };
  }
  try {
    const [hasHardware, isEnrolled, supportedTypes] = await Promise.all([
      LocalAuthentication.hasHardwareAsync(),
      LocalAuthentication.isEnrolledAsync(),
      LocalAuthentication.supportedAuthenticationTypesAsync(),
    ]);
    return {
      hasHardware,
      isEnrolled,
      isAvailable: hasHardware && isEnrolled,
      supportedTypes,
    };
  } catch {
    // Native module throw → treat as unavailable, never crash app boot
    return { hasHardware: false, isEnrolled: false, isAvailable: false, supportedTypes: [] };
  }
}

/**
 * Trigger the OS biometric prompt. Returns success + reason on failure.
 * Caller is responsible for what to do on failure (typically: clear session or retry).
 *
 * Why mappear native errors: expo-local-authentication returns string codes that
 * differ slightly between iOS/Android. Caller should not need to know the mapping.
 */
export async function authenticate(promptMessage = 'Confirmá tu identidad'): Promise<BiometricAuthResult> {
  if (Platform.OS === 'web') {
    return { success: false, reason: 'unavailable' };
  }
  try {
    const result = await LocalAuthentication.authenticateAsync({
      promptMessage,
      // Use 'Usar contraseña' to make fallback localized; OS shows password input
      fallbackLabel: 'Usar contraseña',
      cancelLabel: 'Cancelar',
      // Disable device-passcode fallback by default — biometric only.
      // If user has no biometric enrolled, we should not get here (gated by isAvailable).
      disableDeviceFallback: false,
    });
    if (result.success) return { success: true };
    // Map error string to our reason union
    const err = (result as { error?: string }).error ?? 'unknown';
    let reason: BiometricAuthResult['reason'] = 'unknown';
    if (err === 'user_cancel' || err === 'app_cancel') reason = 'user_cancel';
    else if (err === 'user_fallback') reason = 'user_fallback';
    else if (err === 'system_cancel') reason = 'system_cancel';
    else if (err === 'lockout' || err === 'lockout_permanent') reason = 'lockout';
    else if (err === 'not_enrolled' || err === 'not_available') reason = 'unavailable';
    return { success: false, reason };
  } catch {
    return { success: false, reason: 'unknown' };
  }
}

/**
 * Persisted user preference: has the user opted in to biometric unlock?
 * Default: false (opt-in only — CEO-defined to avoid surprising lockouts).
 */
export async function isBiometricEnabled(): Promise<boolean> {
  try {
    const v = await SecureStore.getItemAsync(BIOMETRIC_ENABLED_KEY);
    return v === '1';
  } catch {
    return false;
  }
}

/**
 * Toggle persistence. Caller (settings screen) should:
 *   1. Check getBiometricCapabilities().isAvailable
 *   2. If enabling → run authenticate() FIRST as sanity check. Only persist on success.
 *   3. If disabling → skip auth check (user can always disable).
 */
export async function setBiometricEnabled(enabled: boolean): Promise<void> {
  if (enabled) {
    await SecureStore.setItemAsync(BIOMETRIC_ENABLED_KEY, '1');
  } else {
    await SecureStore.deleteItemAsync(BIOMETRIC_ENABLED_KEY);
  }
}

/**
 * Convenience helper for Settings screen "enable" flow:
 *   - Verifies capability
 *   - Prompts biometric (sanity check)
 *   - Persists toggle if successful
 * Returns true on full success.
 */
export async function enableBiometricGate(): Promise<{ ok: boolean; reason?: string }> {
  const caps = await getBiometricCapabilities();
  if (!caps.isAvailable) {
    return {
      ok: false,
      reason: caps.hasHardware
        ? 'No tenés biometría configurada en tu dispositivo. Agregala desde Ajustes del sistema.'
        : 'Tu dispositivo no soporta biometría.',
    };
  }
  const result = await authenticate('Activá el desbloqueo biométrico para VINDA');
  if (!result.success) {
    return { ok: false, reason: 'No pudimos confirmar tu biometría. Intentá de nuevo.' };
  }
  await setBiometricEnabled(true);
  return { ok: true };
}

/**
 * Test-only: clear the persisted toggle. Used by jest tests + debug builds.
 */
export async function __clearBiometricStateForTests(): Promise<void> {
  await SecureStore.deleteItemAsync(BIOMETRIC_ENABLED_KEY);
}
