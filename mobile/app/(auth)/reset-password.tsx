import React, { useState, useEffect } from 'react';
import {
  View,
  Text,
  ScrollView,
  KeyboardAvoidingView,
  Platform,
  StyleSheet,
} from 'react-native';
import { useRouter, useLocalSearchParams } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import { authAPI } from '../../src/services/api/authAPI';
import { Button, Input } from '../../src/components/ui';
import { colors, typography, spacing, borderRadius } from '../../src/theme';

/**
 * WAVE-B7 fix CAT08-01 (audit 2026-04-25).
 * Pantalla "Restablecer contraseña" — paridad con web ResetPassword.jsx.
 *
 * Entrada:
 *   - Deep-link: vinda://reset-password?token=XXX (desde email)
 *   - El token también puede venir en query string al navegar desde la web
 *
 * Backend valida token (1-uso, expirable). Sin token => mensaje de error claro.
 * Mínimo 8 chars (validado server-side via PasswordResetDTO).
 */
export default function ResetPasswordScreen() {
  const router = useRouter();
  const params = useLocalSearchParams<{ token?: string }>();
  const token = (params.token ?? '').trim();

  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [errors, setErrors] = useState<{ newPassword?: string; confirmPassword?: string }>({});
  const [submitError, setSubmitError] = useState('');
  const [loading, setLoading] = useState(false);
  const [success, setSuccess] = useState(false);
  const [missingToken, setMissingToken] = useState(false);

  useEffect(() => {
    if (!token) {
      setMissingToken(true);
    }
  }, [token]);

  function validate(): boolean {
    const next: typeof errors = {};
    // Backend exige >= 8 chars (PasswordResetDTO @Size(min=8)).
    // Validamos client-side para feedback inmediato sin un round-trip.
    if (!newPassword) next.newPassword = 'La contraseña es obligatoria';
    else if (newPassword.length < 8) next.newPassword = 'Mínimo 8 caracteres';
    if (!confirmPassword) next.confirmPassword = 'Confirmá tu contraseña';
    else if (confirmPassword !== newPassword)
      next.confirmPassword = 'Las contraseñas no coinciden';
    setErrors(next);
    return Object.keys(next).length === 0;
  }

  async function handleSubmit() {
    if (!token || !validate()) return;
    setLoading(true);
    setSubmitError('');
    try {
      await authAPI.resetPassword(token, newPassword);
      setSuccess(true);
    } catch (err: unknown) {
      const status =
        err && typeof err === 'object' && 'response' in err
          ? (err as { response?: { status?: number } }).response?.status
          : undefined;
      const message =
        err && typeof err === 'object' && 'response' in err
          ? (err as { response?: { data?: { message?: string } } }).response?.data?.message
          : undefined;
      // Backend retorna 400 si el token es inválido/expirado.
      // Mensaje específico: el usuario debe pedir un link nuevo, no reintentar este.
      if (status === 400) {
        setSubmitError(
          message ||
            'El link expiró o ya se usó. Pedí uno nuevo desde "Olvidé mi contraseña".'
        );
      } else {
        setSubmitError(message || 'No pudimos cambiar tu contraseña. Intentá de nuevo.');
      }
    } finally {
      setLoading(false);
    }
  }

  if (missingToken) {
    return (
      <SafeAreaView style={styles.safe}>
        <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
          <View style={styles.successContainer}>
            <View style={[styles.iconCircle, styles.iconCircleError]}>
              <Text style={styles.iconText}>!</Text>
            </View>
            <Text style={styles.title}>Link inválido</Text>
            <Text style={styles.message}>
              Este link no incluye un código de restablecimiento. Pedí uno nuevo desde "Olvidé mi
              contraseña".
            </Text>
            <Button
              title="Pedir un link nuevo"
              onPress={() => router.replace('/(auth)/forgot-password')}
              variant="primary"
              fullWidth
              style={styles.actionButton}
              testID="reset-no-token-cta"
            />
          </View>
        </ScrollView>
      </SafeAreaView>
    );
  }

  if (success) {
    return (
      <SafeAreaView style={styles.safe}>
        <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
          <View style={styles.successContainer}>
            <View style={styles.iconCircle}>
              <Text style={styles.iconText}>✓</Text>
            </View>
            <Text style={styles.title}>Listo</Text>
            <Text style={styles.message}>
              Tu contraseña fue actualizada correctamente. Ya podés iniciar sesión.
            </Text>
            <Button
              title="Ir al login"
              onPress={() => router.replace('/(auth)/login')}
              variant="primary"
              fullWidth
              style={styles.actionButton}
              testID="reset-success-cta"
            />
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
        <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
          <View style={styles.header}>
            <Text style={styles.brand}>VINDA</Text>
            <Text style={styles.subtitle}>Nueva contraseña</Text>
          </View>

          <View style={styles.form}>
            <Text style={styles.intro}>
              Elegí una contraseña nueva. Mínimo 8 caracteres.
            </Text>

            {submitError !== '' && (
              <View style={styles.errorBanner} testID="reset-error-banner">
                <Text style={styles.errorBannerText}>{submitError}</Text>
              </View>
            )}

            <Input
              label="Contraseña nueva"
              value={newPassword}
              onChangeText={setNewPassword}
              error={errors.newPassword}
              placeholder="Mínimo 8 caracteres"
              isPassword
              autoComplete="password-new"
              textContentType="newPassword"
              testID="reset-newpw-input"
            />

            <Input
              label="Repetí la contraseña"
              value={confirmPassword}
              onChangeText={setConfirmPassword}
              error={errors.confirmPassword}
              placeholder="Repetir contraseña"
              isPassword
              autoComplete="password-new"
              textContentType="newPassword"
              testID="reset-confirm-input"
            />

            <Button
              title="Cambiar contraseña"
              onPress={handleSubmit}
              loading={loading}
              fullWidth
              style={styles.submitButton}
              testID="reset-submit-button"
              accessibilityLabel="Confirmar nueva contraseña"
            />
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
    marginBottom: spacing.xxl,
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
  intro: {
    ...typography.body,
    color: colors.textSecondary,
    textAlign: 'center',
    marginBottom: spacing.xl,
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
  submitButton: {
    marginTop: spacing.sm,
  },
  successContainer: {
    alignItems: 'center',
    width: '100%',
  },
  iconCircle: {
    width: 80,
    height: 80,
    borderRadius: 40,
    backgroundColor: colors.successLight,
    alignItems: 'center',
    justifyContent: 'center',
    marginBottom: spacing.xl,
  },
  iconCircleError: {
    backgroundColor: colors.errorLight,
  },
  iconText: {
    fontSize: 36,
    fontWeight: '700',
    color: colors.text,
  },
  title: {
    ...typography.h2,
    color: colors.text,
    textAlign: 'center',
    marginBottom: spacing.md,
  },
  message: {
    ...typography.body,
    color: colors.textSecondary,
    textAlign: 'center',
    marginBottom: spacing.xl,
  },
  actionButton: {
    marginTop: spacing.md,
  },
});
