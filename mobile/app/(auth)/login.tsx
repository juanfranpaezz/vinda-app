import React, { useState } from 'react';
import {
  View,
  Text,
  ScrollView,
  KeyboardAvoidingView,
  Platform,
  StyleSheet,
} from 'react-native';
import { Link } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useAuth } from '../../src/state/AuthContext';
import { authAPI } from '../../src/services/api/authAPI';
import { Button, Input } from '../../src/components/ui';
import { GoogleSignInButton } from '../../src/components/auth/GoogleSignInButton';
import { OAuthDivider } from '../../src/components/auth/OAuthDivider';
import { useGoogleSignIn } from '../../src/hooks/useGoogleSignIn';
import { colors, typography, spacing, borderRadius } from '../../src/theme';

export default function LoginScreen() {
  const { login } = useAuth();
  const { signIn: googleSignIn, loading: googleLoading, error: googleError, isAvailable: googleAvailable } = useGoogleSignIn();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [errors, setErrors] = useState<{ email?: string; password?: string }>({});
  const [loginError, setLoginError] = useState('');

  // Estado para pantalla de email no verificado
  const [showVerification, setShowVerification] = useState(false);
  const [verificationEmail, setVerificationEmail] = useState('');
  const [resending, setResending] = useState(false);
  const [resendSuccess, setResendSuccess] = useState(false);

  function validate(): boolean {
    const newErrors: typeof errors = {};
    if (!email.trim()) newErrors.email = 'El email es obligatorio';
    else if (!/\S+@\S+\.\S+/.test(email)) newErrors.email = 'Email inválido';
    if (!password) newErrors.password = 'La contraseña es obligatoria';
    else if (password.length < 8) newErrors.password = 'Mínimo 8 caracteres';
    setErrors(newErrors);
    return Object.keys(newErrors).length === 0;
  }

  function isEmailNotVerifiedError(err: unknown): boolean {
    if (!err || typeof err !== 'object' || !('response' in err)) return false;
    const resp = (err as { response?: { status?: number; data?: { error?: string } } }).response;
    return resp?.status === 403 && resp?.data?.error === 'EMAIL_NOT_VERIFIED';
  }

  async function handleLogin() {
    if (!validate()) return;
    setLoading(true);
    setLoginError('');
    try {
      await login({ email: email.trim().toLowerCase(), password });
    } catch (err: unknown) {
      if (isEmailNotVerifiedError(err)) {
        setVerificationEmail(email.trim().toLowerCase());
        setShowVerification(true);
        setResendSuccess(false);
      } else {
        const message =
          err && typeof err === 'object' && 'response' in err
            ? (err as { response?: { data?: { message?: string } } }).response?.data?.message
            : undefined;
        setLoginError(message || 'No se pudo iniciar sesión. Verificá tus datos.');
      }
    } finally {
      setLoading(false);
    }
  }

  async function handleResendVerification() {
    setResending(true);
    setResendSuccess(false);
    try {
      await authAPI.resendVerification(verificationEmail);
      setResendSuccess(true);
    } catch {
      setResendSuccess(false);
    } finally {
      setResending(false);
    }
  }

  function handleBackToLogin() {
    setShowVerification(false);
    setResendSuccess(false);
  }

  if (showVerification) {
    return (
      <SafeAreaView style={styles.safe}>
        <ScrollView
          contentContainerStyle={styles.verificationScroll}
          keyboardShouldPersistTaps="handled"
        >
          <View style={styles.verificationContainer}>
            <View style={styles.iconCircle}>
              <Text style={styles.iconText}>✉</Text>
            </View>
            <Text style={styles.verificationTitle}>
              Tu cuenta aún no fue verificada
            </Text>
            <Text style={styles.verificationMessage}>
              Para iniciar sesión, primero verificá tu email haciendo clic en el enlace que te enviamos a{'\n'}
              <Text style={styles.emailHighlight}>{verificationEmail}</Text>
            </Text>

            {resendSuccess && (
              <View style={styles.successBanner}>
                <Text style={styles.successBannerText}>
                  Email de verificación reenviado correctamente
                </Text>
              </View>
            )}

            <Button
              title="Reenviar email de verificación"
              onPress={handleResendVerification}
              loading={resending}
              variant="primary"
              fullWidth
              style={styles.resendButton}
            />

            <Button
              title="Volver al login"
              onPress={handleBackToLogin}
              variant="outline"
              fullWidth
            />

            <Text style={styles.verificationHint}>
              Revisá tu bandeja de entrada y la carpeta de spam.
            </Text>
          </View>
        </ScrollView>
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={styles.safe}>
      <KeyboardAvoidingView
        behavior={Platform.OS === 'ios' ? 'padding' : 'height'}
        style={styles.flex}
      >
        <ScrollView
          contentContainerStyle={styles.scroll}
          keyboardShouldPersistTaps="handled"
        >
          <View style={styles.header}>
            <Text style={styles.brand}>VINDA</Text>
            <Text style={styles.subtitle}>Gestión de turnos inteligente</Text>
          </View>

          <View style={styles.form}>
            {/* [UX-LOCK] Google OAuth button shown above email form — Von Restorff: most prominent action first. PO_GOOGLE_OAUTH_2026-04-06 */}
            {googleAvailable && (
              <>
                <GoogleSignInButton
                  onPress={googleSignIn}
                  loading={googleLoading}
                  disabled={loading}
                />
                {googleError ? (
                  <View style={styles.errorBanner}>
                    <Text style={styles.errorBannerText}>{googleError}</Text>
                  </View>
                ) : null}
                <OAuthDivider />
              </>
            )}

            {loginError !== '' && (
              <View style={styles.errorBanner} testID="login-error-banner">
                <Text style={styles.errorBannerText}>{loginError}</Text>
              </View>
            )}
            <Input
              label="Email"
              value={email}
              onChangeText={setEmail}
              error={errors.email}
              placeholder="tu@email.com"
              keyboardType="email-address"
              autoCapitalize="none"
              autoComplete="email"
              textContentType="emailAddress"
              testID="login-email-input"
            />
            <Input
              label="Contraseña"
              value={password}
              onChangeText={setPassword}
              error={errors.password}
              placeholder="Tu contraseña"
              isPassword
              autoComplete="password"
              textContentType="password"
              testID="login-password-input"
            />

            <Button
              title="Iniciar sesión"
              onPress={handleLogin}
              loading={loading}
              fullWidth
              style={styles.loginButton}
              testID="login-submit-button"
            />

            {/* WAVE-B7 fix CAT08-01 (audit 2026-04-25): forgot password CTA — table-stakes flow */}
            <View style={styles.forgotRow}>
              <Link
                href="/(auth)/forgot-password"
                style={styles.forgotLink}
                testID="login-forgot-link"
              >
                ¿Olvidaste tu contraseña?
              </Link>
            </View>

            <View style={styles.registerRow}>
              <Text style={styles.registerText}>¿No tenés cuenta? </Text>
              <Link href="/(auth)/register" style={styles.registerLink} testID="login-register-link">
                Registrate
              </Link>
            </View>
          </View>
        </ScrollView>
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: {
    flex: 1,
    backgroundColor: colors.background,
  },
  flex: {
    flex: 1,
  },
  scroll: {
    flexGrow: 1,
    justifyContent: 'center',
    paddingHorizontal: spacing.xl,
  },
  header: {
    alignItems: 'center',
    marginBottom: spacing.xxxl,
  },
  brand: {
    ...typography.h1,
    color: colors.primary,
    fontSize: 34,
    fontWeight: '800',
    letterSpacing: 2,
  },
  subtitle: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: spacing.sm,
  },
  form: {
    width: '100%',
  },
  errorBanner: {
    backgroundColor: colors.errorLight,
    paddingVertical: spacing.md,
    paddingHorizontal: spacing.lg,
    borderRadius: borderRadius.md,
    marginBottom: spacing.lg,
  },
  errorBannerText: {
    ...typography.bodySmall,
    color: colors.error,
    textAlign: 'center',
    fontWeight: '500',
  },
  loginButton: {
    marginTop: spacing.sm,
  },
  forgotRow: {
    flexDirection: 'row',
    justifyContent: 'center',
    marginTop: spacing.lg,
  },
  forgotLink: {
    ...typography.bodySmall,
    color: colors.primary,
    fontWeight: '600',
    minHeight: 44,
    paddingVertical: spacing.sm,
    textAlign: 'center',
  },
  registerRow: {
    flexDirection: 'row',
    justifyContent: 'center',
    marginTop: spacing.xl,
  },
  registerText: {
    ...typography.bodySmall,
    color: colors.textSecondary,
  },
  registerLink: {
    ...typography.bodySmall,
    color: colors.primary,
    fontWeight: '600',
  },

  // Pantalla de verificación de email
  verificationScroll: {
    flexGrow: 1,
    justifyContent: 'center',
    paddingHorizontal: spacing.xl,
  },
  verificationContainer: {
    alignItems: 'center',
  },
  iconCircle: {
    width: 80,
    height: 80,
    borderRadius: 40,
    backgroundColor: colors.warningLight,
    alignItems: 'center',
    justifyContent: 'center',
    marginBottom: spacing.xl,
  },
  iconText: {
    fontSize: 36,
  },
  verificationTitle: {
    ...typography.h2,
    color: colors.text,
    textAlign: 'center',
    marginBottom: spacing.md,
  },
  verificationMessage: {
    ...typography.body,
    color: colors.textSecondary,
    textAlign: 'center',
    marginBottom: spacing.xl,
  },
  emailHighlight: {
    ...typography.subtitle,
    color: colors.primary,
  },
  successBanner: {
    backgroundColor: colors.successLight,
    paddingVertical: spacing.md,
    paddingHorizontal: spacing.lg,
    borderRadius: borderRadius.md,
    marginBottom: spacing.lg,
    width: '100%',
  },
  successBannerText: {
    ...typography.bodySmall,
    color: colors.success,
    textAlign: 'center',
    fontWeight: '600',
  },
  resendButton: {
    marginBottom: spacing.md,
  },
  verificationHint: {
    ...typography.caption,
    color: colors.textTertiary,
    textAlign: 'center',
    marginTop: spacing.xl,
    paddingHorizontal: spacing.lg,
  },
});
