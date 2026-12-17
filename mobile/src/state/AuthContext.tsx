import React, {
  createContext,
  useContext,
  useState,
  useEffect,
  useCallback,
  useRef,
} from 'react';
import { Platform } from 'react-native';
import { useRouter, useSegments } from 'expo-router';
import { authAPI } from '../services/api/authAPI';
import { clientAPI } from '../services/api/clientAPI';
import { deviceTokenAPI } from '../services/api/deviceTokenAPI';
import { secureStorage } from '../services/storage/secureStorage';
import { getDeviceId } from '../services/device/deviceIdentity';
// WAVE B8 fix M14-05: biometric gate at restore-session time.
// Why import here (not in restoreSession): keep dependency surface visible at top of file.
import { isBiometricEnabled, authenticate as biometricAuthenticate } from '../services/auth/biometricAuth';
import { setAuthToken, registerForcedLogoutHandler, unregisterForcedLogoutHandler } from '../services/api/httpClient';
import type { User, AuthState, CurrentCompany } from '../types/models';
import type { LoginRequest, LoginResponse, RegisterRequest, RegisterResponse, UserRolesResponse, CompanyRole } from '../types/api';

interface AuthContextType extends AuthState {
  login: (data: LoginRequest) => Promise<void>;
  /** Aplica directamente una LoginResponse ya obtenida (usado por Google OAuth). */
  loginDirect: (response: LoginResponse) => Promise<void>;
  /** Registra usuario. NO hace auto-login. Retorna RegisterResponse. Caller navega a verify-email. */
  register: (data: RegisterRequest) => Promise<RegisterResponse>;
  logout: () => Promise<void>;
  loadUserRoles: () => Promise<UserRolesResponse | null>;
  switchRole: (role: 'CLIENT' | 'PROFESSIONAL', company?: CurrentCompany) => void;
}

const AuthContext = createContext<AuthContextType | null>(null);

export function useAuth(): AuthContextType {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
}

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [token, setToken] = useState<string | null>(null);
  const [refreshToken, setRefreshToken] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [currentCompany, setCurrentCompany] = useState<CurrentCompany | null>(null);
  const [currentRole, setCurrentRole] = useState<'CLIENT' | 'PROFESSIONAL' | null>(null);
  const [isProfessional, setIsProfessional] = useState(false);
  const [isClient, setIsClient] = useState(false);

  const router = useRouter();
  const segments = useSegments();
  const initDone = useRef(false);
  /** Tras login, navegar aquí en lugar del home por defecto (ej. invitación amigos). */
  const postLoginTarget = useRef<string | null>(null);

  const isAuthenticated = !!token && !!user;

  useEffect(() => {
    if (initDone.current) return;
    initDone.current = true;
    restoreSession();
  }, []);

  // Register forced-logout handler so httpClient can trigger navigation on refresh failure
  useEffect(() => {
    registerForcedLogoutHandler(() => {
      setToken(null);
      setRefreshToken(null);
      setUser(null);
      setCurrentCompany(null);
      setCurrentRole(null);
      setIsProfessional(false);
      setIsClient(false);
      router.replace('/(auth)/login');
    });
    return () => {
      unregisterForcedLogoutHandler();
    };
  }, [router]);

  useEffect(() => {
    if (loading) return;

    const inAuthGroup = segments[0] === '(auth)';
    const inInvite = (segments[0] as string | undefined) === 'invite';

    if (!isAuthenticated && !inAuthGroup && !inInvite) {
      router.replace('/(auth)/login');
    } else if (isAuthenticated && inAuthGroup) {
      if (postLoginTarget.current) {
        const target = postLoginTarget.current;
        postLoginTarget.current = null;
        router.replace(target as never);
      } else {
        navigateToRoleHome();
      }
    }
  }, [isAuthenticated, segments, loading, router]);

  async function restoreSession() {
    try {
      const [savedToken, savedUser] = await Promise.all([
        secureStorage.getToken(),
        secureStorage.getUserData(),
      ]);

      if (savedToken && savedUser) {
        // WAVE B8 fix M14-05: biometric gate before activating session.
        // If user opted-in to biometric unlock, prompt BEFORE we set token in
        // memory or notify httpClient. Failure (or user dismiss) clears the
        // session locally and routes to login — same UX as a forced-logout.
        // Web platform is short-circuited inside biometricAuthenticate (no native API).
        try {
          const biometricOn = await isBiometricEnabled();
          if (biometricOn) {
            const result = await biometricAuthenticate('Desbloqueá VINDA');
            if (!result.success) {
              // Don't fully clearAll() — keep token + userData so the user can retry
              // by re-opening the app. Only invalidate the in-memory session and
              // route to login (login screen will show password fallback path too).
              setLoading(false);
              return;
            }
          }
        } catch {
          // biometric subsystem itself crashed — fail-open (let user in) rather than
          // fail-closed (locked out by a bug we shipped). Conservative for v1.
        }

        const userData: User = JSON.parse(savedUser);
        setToken(savedToken);
        setAuthToken(savedToken);
        setUser(userData);

        const baseRole = userData.role;
        if (baseRole === 'CLIENT') {
          setCurrentRole('CLIENT');
          setIsClient(true);
        } else if (baseRole === 'PROFESSIONAL') {
          setCurrentRole('PROFESSIONAL');
          setIsProfessional(true);
        }

        // Restore persisted currentCompany (prevents losing context on app restart)
        const savedCompany = await secureStorage.getCurrentCompany();
        if (savedCompany) {
          try {
            setCurrentCompany(JSON.parse(savedCompany));
          } catch {
            // ignore corrupted data
          }
        }

        try {
          const roles = await authAPI.getUserRoles();
          applyRoles(roles, userData.role);
        } catch {
          // offline: use cached role
        }
      }
    } catch {
      await secureStorage.clearAll();
    } finally {
      setLoading(false);
    }
  }

  function applyRoles(roles: UserRolesResponse, baseRole: string) {
    setIsProfessional(roles.isProfessional);
    setIsClient(baseRole === 'CLIENT' || !roles.isProfessional);

    if (roles.isProfessional && roles.companies.length > 0) {
      const firstPro = roles.companies.find((c: CompanyRole) => c.role === 'PROFESSIONAL');
      if (firstPro) {
        const company: CurrentCompany = {
          companyId: firstPro.companyId,
          companyName: firstPro.companyName,
          role: firstPro.role,
          branchId: firstPro.branchId,
          branchName: firstPro.branchName,
          scheduleOnly: firstPro.scheduleOnly === true,
        };
        setCurrentCompany(company);
        // Persist so it survives app restarts
        secureStorage.setCurrentCompany(JSON.stringify(company)).catch(() => {});
      }
    }
  }

  function navigateToRoleHome() {
    if (currentRole === 'PROFESSIONAL') {
      router.replace('/(professional)/(agenda)');
    } else {
      router.replace('/(client)/(home)');
    }
  }

  /**
   * Core login flow: persists tokens, sets auth state, loads roles, handles pending invites.
   * Called by both login() (email/password) and loginDirect() (Google OAuth).
   */
  async function applyLoginResponse(response: LoginResponse) {
    // Derive firstName/lastName: backend does not include them in LoginResponseDTO.
    // Fetch from ClientProfile after login for CLIENT/PROFESSIONAL roles.
    let firstName = response.firstName;
    let lastName = response.lastName;
    let fullName = response.fullName;

    if (response.role === 'CLIENT' || response.role === 'PROFESSIONAL') {
      try {
        // Set token first so the profile request is authenticated
        setAuthToken(response.token);
        const profile = await clientAPI.getProfile();
        fullName = profile.fullName;
        const parts = profile.fullName ? profile.fullName.trim().split(/\s+/) : [];
        firstName = parts[0] ?? '';
        lastName = parts.slice(1).join(' ') ?? '';
      } catch {
        // Profile fetch failed — use email prefix as fallback, not ideal but non-blocking
        const emailPrefix = response.email.split('@')[0] ?? '';
        firstName = firstName ?? emailPrefix;
        lastName = lastName ?? '';
      }
    }

    const userData: User = {
      userId: response.userId,
      email: response.email,
      firstName,
      lastName,
      fullName,
      role: response.role,
      profileId: response.profileId,
    };

    await Promise.all([
      secureStorage.setToken(response.token),
      secureStorage.setRefreshToken(response.refreshToken),
      secureStorage.setUserData(JSON.stringify(userData)),
    ]);

    setToken(response.token);
    setAuthToken(response.token);
    setRefreshToken(response.refreshToken);
    setUser(userData);

    const baseRole = response.role;
    if (baseRole === 'CLIENT') {
      setCurrentRole('CLIENT');
      setIsClient(true);
    } else if (baseRole === 'PROFESSIONAL') {
      setCurrentRole('PROFESSIONAL');
      setIsProfessional(true);
    }

    try {
      const roles = await authAPI.getUserRoles();
      applyRoles(roles, baseRole);
    } catch {
      // continue without roles detail
    }

    const pendingInvite = await secureStorage.getPendingFriendInvite();
    if (pendingInvite) {
      await secureStorage.clearPendingFriendInvite();
      try {
        await clientAPI.acceptInviteToken(pendingInvite);
      } catch {
        // usuario puede completar desde Amigos
      }
      postLoginTarget.current = '/(client)/(friends)';
    }
  }

  const login = useCallback(async (data: LoginRequest) => {
    const response = await authAPI.login(data);
    await applyLoginResponse(response);
  }, []); // eslint-disable-line react-hooks/exhaustive-deps

  /**
   * Aplica directamente una LoginResponse ya obtenida (usado por Google OAuth).
   * El hook useGoogleSignIn obtiene la response del backend y la pasa aquí.
   */
  const loginDirect = useCallback(async (response: LoginResponse) => {
    // REVIEW-10: Assert that the backend returned CLIENT role as expected.
    // Google OAuth endpoint only creates/authenticates CLIENT accounts.
    // If a non-CLIENT role appears here, it's either a backend bug or a tampered JWT.
    if (response.role !== 'CLIENT') {
      console.error('[AuthContext] loginDirect received unexpected role:', response.role);
      throw new Error('Rol inesperado desde Google OAuth. Contactá soporte.');
    }
    await applyLoginResponse(response);
  }, []); // eslint-disable-line react-hooks/exhaustive-deps

  /**
   * Registra un nuevo usuario.
   * NO hace auto-login: el backend retorna RegisterResponseDTO sin token.
   * La verificación de email es requerida antes de poder iniciar sesión.
   * El caller es responsable de navegar a la pantalla de verificación de email.
   */
  const register = useCallback(async (data: RegisterRequest): Promise<RegisterResponse> => {
    const response = await authAPI.register(data);
    // No setToken, no setUser, no setAuthToken.
    // El usuario debe verificar su email antes de iniciar sesión.
    return response;
  }, []);

  const logout = useCallback(async () => {
    // Best-effort: unregister push token before clearing session.
    // WAVE B8 M14-07: include deviceId so backend can resolve (user, device) row precisely.
    try {
      const pushToken = await secureStorage.getPushToken();
      if (pushToken) {
        const platform = Platform.OS === 'ios' ? 'IOS' : 'ANDROID';
        const deviceId = await getDeviceId();
        await deviceTokenAPI.unregisterToken({ token: pushToken, platform, deviceId });
      }
    } catch {
      // Silently ignore — unregistration is best-effort, do not block logout
    }

    try {
      // Enviar el refreshToken al backend para que lo revoque en la DB.
      // Primero intentar desde el estado de React; si no está disponible,
      // leer desde SecureStore antes de limpiar. El logout local siempre procede.
      const tokenToRevoke = refreshToken ?? await secureStorage.getRefreshToken();
      await authAPI.logout(tokenToRevoke ?? '');
    } catch {
      // ignore logout API errors — local cleanup always proceeds
    }
    setAuthToken(null);
    await secureStorage.clearAll(); // clearAll already removes CURRENT_COMPANY_KEY
    setToken(null);
    setRefreshToken(null);
    setUser(null);
    setCurrentCompany(null);
    setCurrentRole(null);
    setIsProfessional(false);
    setIsClient(false);
  }, [refreshToken]);

  const loadUserRoles = useCallback(async () => {
    try {
      const roles = await authAPI.getUserRoles();
      if (user) {
        applyRoles(roles, user.role);
      }
      return roles;
    } catch {
      return null;
    }
  }, [user]);

  const switchRole = useCallback(
    (role: 'CLIENT' | 'PROFESSIONAL', company?: CurrentCompany) => {
      setCurrentRole(role);
      if (company) {
        setCurrentCompany(company);
        secureStorage.setCurrentCompany(JSON.stringify(company)).catch(() => {});
      }

      if (role === 'PROFESSIONAL') {
        router.replace('/(professional)/(agenda)');
      } else {
        router.replace('/(client)/(home)');
      }
    },
    [router],
  );

  const value: AuthContextType = {
    user,
    token,
    refreshToken,
    isAuthenticated,
    loading,
    currentCompany,
    currentRole,
    isProfessional,
    isClient,
    login,
    loginDirect,
    register,
    logout,
    loadUserRoles,
    switchRole,
  };

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
