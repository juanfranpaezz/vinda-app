import { httpClient } from './httpClient';
import type {
  LoginRequest,
  LoginResponse,
  RegisterRequest,
  RegisterResponse,
  UserRolesResponse,
  GoogleAuthRequest,
} from '../../types/api';

export const authAPI = {
  async login(data: LoginRequest): Promise<LoginResponse> {
    const res = await httpClient.post<LoginResponse>('/api/auth/login', data);
    return res.data;
  },

  /**
   * Registra un nuevo usuario. El backend retorna RegisterResponseDTO — NO hay token.
   * El flujo correcto post-registro es mostrar pantalla de verificación de email.
   * No llamar a setToken() con el resultado de este método.
   */
  async register(data: RegisterRequest): Promise<RegisterResponse> {
    const res = await httpClient.post<RegisterResponse>('/api/auth/register', data);
    return res.data;
  },

  /**
   * Alias de register(). Registro sin auto-login.
   * En dev (SMTP no configurado) el backend auto-verifica el email.
   */
  async registerOnly(data: RegisterRequest): Promise<RegisterResponse> {
    const res = await httpClient.post<RegisterResponse>('/api/auth/register', data);
    return res.data;
  },

  /** Reenviar email de verificación */
  async resendVerification(email: string): Promise<{ message: string }> {
    const res = await httpClient.post<{ message: string }>('/api/auth/resend-verification', { email });
    return res.data;
  },

  async refreshToken(refreshToken: string): Promise<LoginResponse> {
    const res = await httpClient.post<LoginResponse>('/api/auth/refresh', {
      refreshToken,
    });
    return res.data;
  },

  /** Revoca el refreshToken en el backend. Pasar el token almacenado en SecureStore. */
  async logout(refreshToken: string): Promise<void> {
    await httpClient.post('/api/auth/logout', { refreshToken });
  },

  async getUserRoles(): Promise<UserRolesResponse> {
    const res = await httpClient.get<UserRolesResponse>('/api/auth/user/roles');
    return res.data;
  },

  /** Autentica con Google OAuth. Backend valida el idToken de Google y retorna JWT. */
  async loginWithGoogle(data: GoogleAuthRequest): Promise<LoginResponse> {
    const res = await httpClient.post<LoginResponse>('/api/auth/google', data);
    return res.data;
  },

  async checkProfessionalSetup(): Promise<{ hasCompany: boolean }> {
    const res = await httpClient.get<{ hasCompany: boolean }>(
      '/api/auth/professional/check-setup',
    );
    return res.data;
  },

  /**
   * OR-07 Ley 25.326 Art 5.2: records user's acceptance of the current ToS and PP versions.
   * Called by LegalReacceptModal after the user checks the consent checkbox.
   * POST /api/auth/accept-legal is whitelisted from TosAcceptanceFilter to avoid deadlock.
   */
  async acceptLegal(tosVersion: number, privacyVersion: number): Promise<void> {
    await httpClient.post('/api/auth/accept-legal', { tosVersion, privacyVersion });
  },

  // WAVE-B7 fix CAT08-01/04 (audit 2026-04-25): mobile parity for password reset.
  // Backend AuthController.forgotPassword/resetPassword exist (lines 103-115); mobile lacked client.
  // Without this, mobile users who forget password are locked out until they open the web.

  /**
   * Solicita el envío de un email con link de reseteo de contraseña.
   * Backend always responds 200 (no enumera emails existentes — defensa contra harvesting).
   * El usuario recibe email con un link que contiene un token de un solo uso.
   */
  async forgotPassword(email: string): Promise<void> {
    await httpClient.post('/api/auth/forgot-password', { email });
  },

  /**
   * Resetea la contraseña usando el token recibido por email.
   * Token expira tras un único uso o tras vencimiento (TTL definido en backend).
   * newPassword: mínimo 8 caracteres (validado server-side via PasswordResetDTO).
   */
  async resetPassword(token: string, newPassword: string): Promise<void> {
    await httpClient.post('/api/auth/reset-password', { token, newPassword });
  },
};
