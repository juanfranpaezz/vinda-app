import React, { useState } from 'react';
import {
  View,
  Text,
  ScrollView,
  KeyboardAvoidingView,
  Platform,
  StyleSheet,
} from 'react-native';
import { useRouter } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import { authAPI } from '../../src/services/api/authAPI';
import { Button, Input } from '../../src/components/ui';
import { colors, typography, spacing, borderRadius } from '../../src/theme';

/**
 * WAVE-B7 fix CAT08-01 (audit 2026-04-25).
 * Pantalla "Olvidé mi contraseña" — paridad con web ForgotPassword.jsx.
 *
 * Flujo:
 *   1. Usuario ingresa su email
 *   2. Backend responde 200 siempre (defensa anti-enumeration). Mostramos mensaje genérico.
 *   3. Usuario revisa email y abre link → vinda://reset-password?token=XXX
 *      (deep-link manejado por reset-password.tsx)
 */
export default function ForgotPasswordScreen() {
  const router = useRouter();
  const [email, setEmail] = useState('');
  const [loading, setLoading] = useState(false);
  const [errors, setErrors] = useState<{ email?: string }>({});
  const [submitted, setSubmitted] = useState(false);
  const [submitError, setSubmitError] = useState('');

  function validate(): boolean {
    const next: typeof errors = {};
    const trimmed = email.trim();
    if (!trimmed) next.email = 'El email es obligatorio';
    else if (!/\S+@\S+\.\S+/.test(trimmed)) next.email = 'Email inválido';
    setErrors(next);
    return Object.keys(next).length === 0;
  }

  async function handleSubmit() {
    if (!validate()) return;
    setLoading(true);
    setSubmitError('');
    try {
      await authAPI.forgotPassword(email.trim().toLowerCase());
      // Backend siempre devuelve 200 — mostramos confirmación independientemente
      // de si el email existía. Defensa anti-enumeration (R-04 / privacy by design).
      setSubmitted(true);
    } catch (err: unknown) {
      // Solo network/server errors caen acá — inválidos lógicos NO se exponen
      const message =
        err && typeof err === 'object' && 'response' in err
          ? (err as { response?: { data?: { message?: string } } }).response?.data?.message
          : undefined;
      setSubmitError(message || 'No pudimos procesar tu solicitud. Intentá de nuevo en unos minutos.');
    } finally {
      setLoading(false);
    }
  }

  if (submitted) {
    return (
      <SafeAreaView style={styles.safe}>
        <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
          <View style={styles.successContainer}>
            <View style={styles.iconCircle}>
              <Text style={styles.iconText}>✉</Text>
            </View>
            <Text style={styles.title}>Revisá tu correo</Text>
            <Text style={styles.message}>
              Si la dirección que ingresaste está registrada, te enviamos un email con instrucciones
              para crear una contraseña nueva.
            </Text>
            <Text style={styles.hint}>
              Revisá tu bandeja de entrada y la carpeta de spam. El link expira en unos minutos por
              seguridad.
            </Text>
            <Button
              title="Volver al login"
              onPress={() => router.replace('/(auth)/login')}
              variant="primary"
              fullWidth
              style={styles.actionButton}
              testID="forgot-back-to-login"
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
            <Text style={styles.subtitle}>Recuperar contraseña</Text>
          </View>

          <View style={styles.form}>
            <Text style={styles.intro}>
              Ingresá tu email y te enviaremos un link para restablecer tu contraseña.
            </Text>

            {submitError !== '' && (
              <View style={styles.errorBanner} testID="forgot-error-banner">
                <Text style={styles.errorBannerText}>{submitError}</Text>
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
              testID="forgot-email-input"
            />

            <Button
              title="Enviar instrucciones"
              onPress={handleSubmit}
              loading={loading}
              fullWidth
              style={styles.submitButton}
              testID="forgot-submit-button"
              accessibilityLabel="Enviar instrucciones para restablecer contraseña"
            />

            <Button
              title="Volver al login"
              onPress={() => router.back()}
              variant="ghost"
              fullWidth
              style={styles.backButton}
              testID="forgot-back-button"
              accessibilityLabel="Volver al login"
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
  backButton: {
    marginTop: spacing.md,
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
  iconText: {
    fontSize: 36,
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
    marginBottom: spacing.lg,
  },
  hint: {
    ...typography.caption,
    color: colors.textTertiary,
    textAlign: 'center',
    marginBottom: spacing.xl,
    paddingHorizontal: spacing.lg,
  },
  actionButton: {
    marginTop: spacing.md,
  },
});
