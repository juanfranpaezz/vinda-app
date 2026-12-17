import React, { useState } from 'react';
import {
  View,
  Text,
  ScrollView,
  KeyboardAvoidingView,
  Platform,
  StyleSheet,
} from 'react-native';
import { Link, useRouter } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import { authAPI } from '../../src/services/api/authAPI';
import { Button, Input } from '../../src/components/ui';
import { GoogleSignInButton } from '../../src/components/auth/GoogleSignInButton';
import { OAuthDivider } from '../../src/components/auth/OAuthDivider';
import { useGoogleSignIn } from '../../src/hooks/useGoogleSignIn';
import { colors, typography, spacing, borderRadius } from '../../src/theme';

export default function RegisterScreen() {
  const router = useRouter();
  const { signIn: googleSignIn, loading: googleLoading, error: googleError, isAvailable: googleAvailable } = useGoogleSignIn();
  const [firstName, setFirstName] = useState('');
  const [lastName, setLastName] = useState('');
  const [email, setEmail] = useState('');
  const [phone, setPhone] = useState('');
  const [password, setPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [registered, setRegistered] = useState(false);
  const [registerError, setRegisterError] = useState('');

  function validate(): boolean {
    const e: Record<string, string> = {};
    if (!firstName.trim()) e.firstName = 'Obligatorio';
    if (!lastName.trim()) e.lastName = 'Obligatorio';
    if (!email.trim()) e.email = 'Obligatorio';
    else if (!/\S+@\S+\.\S+/.test(email)) e.email = 'Email inválido';
    if (!phone.trim()) e.phone = 'Obligatorio';
    else if (phone.replace(/\D/g, '').length < 10) e.phone = 'Mínimo 10 dígitos';
    if (!password) e.password = 'Obligatorio';
    else if (password.length < 8) e.password = 'Mínimo 8 caracteres';
    setErrors(e);
    return Object.keys(e).length === 0;
  }

  async function handleRegister() {
    if (!validate()) return;
    setLoading(true);
    setRegisterError('');
    try {
      await authAPI.registerOnly({
        email: email.trim().toLowerCase(),
        password,
        fullName: `${firstName.trim()} ${lastName.trim()}`.trim(),
        phone: phone.trim(),
        role: 'CLIENT',
      });
      setRegistered(true);
    } catch (err: unknown) {
      const message =
        err && typeof err === 'object' && 'response' in err
          ? (err as { response?: { data?: { message?: string } } }).response?.data?.message
          : undefined;
      setRegisterError(message || 'No se pudo registrar. Intentá de nuevo.');
    } finally {
      setLoading(false);
    }
  }

  if (registered) {
    return (
      <SafeAreaView style={styles.safe}>
        <ScrollView
          contentContainerStyle={styles.successScroll}
          keyboardShouldPersistTaps="handled"
        >
          <View style={styles.successContainer}>
            <View style={styles.iconCircle}>
              <Text style={styles.iconText}>✉</Text>
            </View>
            <Text style={styles.successTitle}>Verificá tu email</Text>
            <Text style={styles.successMessage}>
              Te enviamos un enlace de verificación a{'\n'}
              <Text style={styles.emailHighlight}>{email.trim().toLowerCase()}</Text>
            </Text>
            <Text style={styles.successHint}>
              Revisá tu bandeja de entrada (y spam) y hacé clic en el enlace para activar tu cuenta.
            </Text>

            <Button
              title="Ir al inicio de sesión"
              onPress={() => router.replace('/(auth)/login')}
              fullWidth
              style={styles.goLoginButton}
            />

            <Text style={styles.successCaption}>
              ¿No recibiste el email? Podés reenviar la verificación desde la pantalla de login.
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
            <Text style={styles.title}>Crear cuenta</Text>
            <Text style={styles.subtitle}>Empezá a usar VINDA</Text>
          </View>

          {/* [UX-LOCK] Google OAuth above form — highest-leverage conversion improvement. PO_GOOGLE_OAUTH_2026-04-06 */}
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

          {registerError !== '' && (
            <View style={styles.errorBanner}>
              <Text style={styles.errorBannerText}>{registerError}</Text>
            </View>
          )}

          <View style={styles.form}>
            <Input
              label="Nombre"
              value={firstName}
              onChangeText={setFirstName}
              error={errors.firstName}
              placeholder="Tu nombre"
              autoCapitalize="words"
            />
            <Input
              label="Apellido"
              value={lastName}
              onChangeText={setLastName}
              error={errors.lastName}
              placeholder="Tu apellido"
              autoCapitalize="words"
            />
            <Input
              label="Email"
              value={email}
              onChangeText={setEmail}
              error={errors.email}
              placeholder="tu@email.com"
              keyboardType="email-address"
              autoCapitalize="none"
              autoComplete="email"
            />
            <Input
              label="Teléfono (WhatsApp)"
              value={phone}
              onChangeText={setPhone}
              error={errors.phone}
              placeholder="+54 11 1234-5678"
              keyboardType="phone-pad"
              autoComplete="tel"
            />
            <Input
              label="Contraseña"
              value={password}
              onChangeText={setPassword}
              error={errors.password}
              placeholder="Mínimo 8 caracteres"
              isPassword
              autoComplete="new-password"
            />

            <Button
              title="Registrarme"
              onPress={handleRegister}
              loading={loading}
              fullWidth
              style={styles.registerButton}
            />

            <View style={styles.loginRow}>
              <Text style={styles.loginText}>¿Ya tenés cuenta? </Text>
              <Link href="/(auth)/login" style={styles.loginLink}>
                Iniciá sesión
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
    paddingHorizontal: spacing.xl,
    paddingTop: spacing.xxxl,
    paddingBottom: spacing.xxl,
  },
  header: {
    marginBottom: spacing.xl,
  },
  title: {
    ...typography.h1,
    color: colors.text,
  },
  subtitle: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: spacing.xs,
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
  form: {
    width: '100%',
  },
  registerButton: {
    marginTop: spacing.sm,
  },
  loginRow: {
    flexDirection: 'row',
    justifyContent: 'center',
    marginTop: spacing.xl,
  },
  loginText: {
    ...typography.bodySmall,
    color: colors.textSecondary,
  },
  loginLink: {
    ...typography.bodySmall,
    color: colors.primary,
    fontWeight: '600',
  },

  // Pantalla de éxito post-registro
  successScroll: {
    flexGrow: 1,
    justifyContent: 'center',
    paddingHorizontal: spacing.xl,
  },
  successContainer: {
    alignItems: 'center',
  },
  iconCircle: {
    width: 80,
    height: 80,
    borderRadius: 40,
    backgroundColor: colors.primary + '15',
    alignItems: 'center',
    justifyContent: 'center',
    marginBottom: spacing.xl,
  },
  iconText: {
    fontSize: 36,
  },
  successTitle: {
    ...typography.h1,
    color: colors.text,
    textAlign: 'center',
    marginBottom: spacing.md,
  },
  successMessage: {
    ...typography.body,
    color: colors.textSecondary,
    textAlign: 'center',
    marginBottom: spacing.md,
  },
  emailHighlight: {
    ...typography.subtitle,
    color: colors.primary,
  },
  successHint: {
    ...typography.bodySmall,
    color: colors.textTertiary,
    textAlign: 'center',
    marginBottom: spacing.xxl,
    paddingHorizontal: spacing.lg,
  },
  goLoginButton: {
    marginBottom: spacing.xl,
  },
  successCaption: {
    ...typography.caption,
    color: colors.textTertiary,
    textAlign: 'center',
    paddingHorizontal: spacing.lg,
  },
});
