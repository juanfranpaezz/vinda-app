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
import { Button, Input } from '../../src/components/ui';
import { consumerRegister } from '../../src/services/api/consumerAPI';
import { colors, typography, spacing, borderRadius } from '../../src/theme';

/**
 * Consumer onboarding: Step 1 — phone + name registration.
 * Phone is primary identity (E.164) for WA-first D flow.
 * Email is optional — only needed for cross-device access.
 *
 * Real endpoint: POST /api/consumer/register (Backend Worker-E, Batch 2)
 */
export default function ConsumerRegisterScreen() {
  const router = useRouter();

  const [phone, setPhone] = useState('');
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [loading, setLoading] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [submitError, setSubmitError] = useState('');

  function validate(): boolean {
    const e: Record<string, string> = {};
    if (!phone.trim()) {
      e.phone = 'Tu WhatsApp es obligatorio';
    } else if (phone.replace(/\D/g, '').length < 10) {
      e.phone = 'Ingresá un número válido (mín. 10 dígitos)';
    }
    if (!fullName.trim()) {
      e.fullName = 'Ingresá tu nombre';
    }
    if (email.trim() && !/\S+@\S+\.\S+/.test(email)) {
      e.email = 'Email inválido';
    }
    setErrors(e);
    return Object.keys(e).length === 0;
  }

  async function handleRegister() {
    if (!validate()) return;
    setLoading(true);
    setSubmitError('');
    try {
      await consumerRegister({
        phone: phone.trim(),
        fullName: fullName.trim(),
        email: email.trim() || undefined,
      });
      // Navigate to OTP verification, passing phone so the screen can display it
      // Using `as never` because the Expo Router TS types don't yet include the
      // consumer/ segment (router.d.ts regenerates on build, not on file creation).
      router.push({
        pathname: '/consumer/verify-otp' as never,
        params: { phone: phone.trim(), fullName: fullName.trim() },
      });
    } catch (err: unknown) {
      const message =
        err instanceof Error ? err.message : 'No se pudo registrar. Intentá de nuevo.';
      setSubmitError(message);
    } finally {
      setLoading(false);
    }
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
          {/* Header */}
          <View style={styles.header}>
            <View style={styles.iconCircle}>
              <Text style={styles.iconText}>💬</Text>
            </View>
            <Text style={styles.title}>Creá tu cuenta VINDA</Text>
            <Text style={styles.subtitle}>
              Coordiná turnos con tus negocios favoritos desde WhatsApp o la app
            </Text>
          </View>

          {/* Inline submit error */}
          {submitError !== '' && (
            <View style={styles.errorBanner}>
              <Text style={styles.errorBannerText}>{submitError}</Text>
            </View>
          )}

          <View style={styles.form}>
            {/* Phone is the primary identity field — placed first intentionally.
                [UX-LOCK] Phone before name: WA-first flow; phone is the natural key.
                D_UX_FLOW_2026-04-19 section A.1 */}
            <Input
              label="Número de WhatsApp"
              value={phone}
              onChangeText={setPhone}
              error={errors.phone}
              placeholder="+54 9 11 1234-5678"
              keyboardType="phone-pad"
              autoComplete="tel"
              returnKeyType="next"
              autoFocus
            />

            <Input
              label="Nombre completo"
              value={fullName}
              onChangeText={setFullName}
              error={errors.fullName}
              placeholder="¿Cómo te llamás?"
              autoCapitalize="words"
              returnKeyType="next"
            />

            <Input
              label="Email (opcional)"
              value={email}
              onChangeText={setEmail}
              error={errors.email}
              placeholder="tu@email.com"
              keyboardType="email-address"
              autoCapitalize="none"
              autoComplete="email"
              returnKeyType="done"
              onSubmitEditing={handleRegister}
            />

            <Text style={styles.privacyHint}>
              Al continuar aceptás los Términos y la Política de Privacidad de VINDA.
              Podés revocar el acceso a cualquier negocio en cualquier momento.
            </Text>

            <Button
              title="Continuar"
              onPress={handleRegister}
              loading={loading}
              fullWidth
              style={styles.ctaButton}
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
    paddingHorizontal: spacing.xl,
    paddingTop: spacing.xxl,
    paddingBottom: spacing.xxl,
  },
  header: {
    alignItems: 'center',
    marginBottom: spacing.xxl,
  },
  iconCircle: {
    width: 72,
    height: 72,
    borderRadius: 36,
    backgroundColor: colors.primary + '15',
    alignItems: 'center',
    justifyContent: 'center',
    marginBottom: spacing.lg,
  },
  iconText: {
    fontSize: 32,
  },
  title: {
    ...typography.h2,
    color: colors.text,
    textAlign: 'center',
    marginBottom: spacing.sm,
  },
  subtitle: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    textAlign: 'center',
    paddingHorizontal: spacing.lg,
    lineHeight: 20,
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
  privacyHint: {
    ...typography.caption,
    color: colors.textTertiary,
    textAlign: 'center',
    marginBottom: spacing.lg,
    paddingHorizontal: spacing.sm,
    lineHeight: 16,
  },
  ctaButton: {
    marginTop: spacing.xs,
  },
});
