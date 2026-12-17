/**
 * useGoogleSignIn — encapsulates Google Sign-In flow for CLIENT role.
 *
 * Requires EXPO_PUBLIC_GOOGLE_CLIENT_ID env var. If missing, isAvailable = false
 * and the button is hidden gracefully — no crash, no error.
 */
import { useCallback, useEffect, useState } from 'react';
import {
  GoogleSignin,
  statusCodes,
} from '@react-native-google-signin/google-signin';
import { authAPI } from '../services/api/authAPI';
import { useAuth } from '../state/AuthContext';
import type { LoginResponse } from '../types/api';

const GOOGLE_CLIENT_ID = process.env.EXPO_PUBLIC_GOOGLE_CLIENT_ID;

export function useGoogleSignIn() {
  const { loginDirect } = useAuth();
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const isAvailable = Boolean(GOOGLE_CLIENT_ID);

  useEffect(() => {
    if (!GOOGLE_CLIENT_ID) return;
    GoogleSignin.configure({
      webClientId: GOOGLE_CLIENT_ID,
      // TODO (OAUTH-9): Add iosClientId from Google Cloud Console once available.
      // iOS production builds should use iosClientId instead of webClientId.
      // webClientId works in Expo Go development mode.
      offlineAccess: false,
    });
  }, []);

  const signIn = useCallback(async (): Promise<boolean> => {
    if (!GOOGLE_CLIENT_ID) {
      setError('Google Sign-In no está configurado.');
      return false;
    }
    setLoading(true);
    setError(null);

    try {
      await GoogleSignin.hasPlayServices({ showPlayServicesUpdateDialog: true });
      const userInfo = await GoogleSignin.signIn();
      const idToken = userInfo.data?.idToken;

      if (!idToken) {
        setError('No se pudo obtener el token de Google. Intentá de nuevo.');
        return false;
      }

      const response: LoginResponse = await authAPI.loginWithGoogle({ idToken });
      await loginDirect(response);
      return true;
    } catch (err: unknown) {
      const code = (err as { code?: string })?.code;
      if (code === statusCodes.SIGN_IN_CANCELLED) {
        setError(null);
      } else if (code === statusCodes.IN_PROGRESS) {
        setError('Ya hay un inicio de sesión en curso.');
      } else if (code === statusCodes.PLAY_SERVICES_NOT_AVAILABLE) {
        setError('Google Play Services no está disponible en este dispositivo.');
      } else {
        const message =
          err && typeof err === 'object' && 'response' in err
            ? (err as { response?: { data?: { message?: string } } }).response?.data?.message
            : undefined;
        setError(message || 'No se pudo iniciar sesión con Google. Intentá de nuevo.');
      }
      return false;
    } finally {
      setLoading(false);
    }
  }, [loginDirect]);

  return { signIn, loading, error, isAvailable, clearError: () => setError(null) };
}
