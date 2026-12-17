import React, { useState, useRef, useEffect, useCallback } from 'react';
import {
  View,
  Text,
  StyleSheet,
  Pressable,
  KeyboardAvoidingView,
  Platform,
  TextInput,
} from 'react-native';
import { useRouter, useLocalSearchParams } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Button } from '../../src/components/ui';
import { consumerVerifyOtp, consumerResendOtp } from '../../src/services/api/consumerAPI';
import { setAuthToken } from '../../src/services/api/httpClient';
import { secureStorage } from '../../src/services/storage/secureStorage';
import { colors, typography, spacing, borderRadius } from '../../src/theme';

const OTP_LENGTH = 6;
// Resend cooldown seconds — matches backend anti-spam window
const RESEND_COOLDOWN_SECONDS = 60;

/**
 * Consumer onboarding: Step 2 — enter OTP code sent to phone.
 * Six individual single-digit inputs for native-feeling entry (iOS SMS autofill compatible).
 *
 * Real endpoint: POST /api/consumer/verify-otp (Backend Worker-E, Batch 2)
 */
export default function ConsumerVerifyOtpScreen() {
  const router = useRouter();
  const { phone, fullName } = useLocalSearchParams<{ phone: string; fullName: string }>();

  const [digits, setDigits] = useState<string[]>(Array(OTP_LENGTH).fill(''));
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [resending, setResending] = useState(false);
  const [resendSuccess, setResendSuccess] = useState('');
  // Countdown timer so user knows when resend is available again
  const [cooldown, setCooldown] = useState(RESEND_COOLDOWN_SECONDS);

  // One ref per digit box for programmatic focus management
  const inputRefs = useRef<Array<TextInput | null>>(Array(OTP_LENGTH).fill(null));

  // Start cooldown on mount — OTP was just sent in the previous screen
  useEffect(() => {
    const interval = setInterval(() => {
      setCooldown((prev) => {
        if (prev <= 1) {
          clearInterval(interval);
          return 0;
        }
        return prev - 1;
      });
    }, 1000);
    return () => clearInterval(interval);
  }, []);

  const code = digits.join('');

  function handleDigitChange(value: string, index: number) {
    // Accept only one digit; handle paste of full 6-digit code
    const cleaned = value.replace(/\D/g, '');
    if (cleaned.length > 1) {
      // Paste scenario: distribute digits across boxes
      const pasted = cleaned.slice(0, OTP_LENGTH).split('');
      const newDigits = [...digits];
      pasted.forEach((d, i) => {
        if (index + i < OTP_LENGTH) newDigits[index + i] = d;
      });
      setDigits(newDigits);
      const nextFocus = Math.min(index + pasted.length, OTP_LENGTH - 1);
      inputRefs.current[nextFocus]?.focus();
      return;
    }
    const newDigits = [...digits];
    newDigits[index] = cleaned;
    setDigits(newDigits);
    if (cleaned && index < OTP_LENGTH - 1) {
      // Auto-advance to next box
      inputRefs.current[index + 1]?.focus();
    }
  }

  function handleKeyPress(key: string, index: number) {
    if (key === 'Backspace' && !digits[index] && index > 0) {
      // Go back to previous box on backspace when current is empty
      const newDigits = [...digits];
      newDigits[index - 1] = '';
      setDigits(newDigits);
      inputRefs.current[index - 1]?.focus();
    }
  }

  const handleVerify = useCallback(async () => {
    if (code.length !== OTP_LENGTH) {
      setError('Ingresá el código completo de 6 dígitos');
      return;
    }
    setLoading(true);
    setError('');
    try {
      const authResponse = await consumerVerifyOtp({ phone: phone ?? '', code });
      // Store consumer JWT so httpClient interceptor attaches it on subsequent calls
      // (getConsumerLinks, updateConsumerPermissions, revokeConsumerLink, grantConsent)
      await Promise.all([
        secureStorage.setToken(authResponse.token),
        secureStorage.setRefreshToken(authResponse.refreshToken),
      ]);
      // Update in-memory cache so next request doesn't need a SecureStore round-trip
      setAuthToken(authResponse.token);
      router.replace('/consumer');
    } catch (err: unknown) {
      const message =
        err instanceof Error ? err.message : 'Código incorrecto. Intentá de nuevo.';
      setError(message);
      // Clear digits so user can re-enter cleanly
      setDigits(Array(OTP_LENGTH).fill(''));
      inputRefs.current[0]?.focus();
    } finally {
      setLoading(false);
    }
  }, [code, phone, router]);

  // Auto-submit once all 6 digits are filled
  useEffect(() => {
    if (code.length === OTP_LENGTH && !loading) {
      handleVerify();
    }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [code]);

  async function handleResend() {
    if (cooldown > 0 || resending) return;
    setResending(true);
    setResendSuccess('');
    setError('');
    try {
      await consumerResendOtp({ phone: phone ?? '' });
      setResendSuccess('Nuevo código enviado');
      setCooldown(RESEND_COOLDOWN_SECONDS);
    } catch {
      setError('No se pudo reenviar el código. Intentá de nuevo.');
    } finally {
      setResending(false);
    }
  }

  const maskedPhone = phone
    ? phone.slice(0, -4).replace(/\d/g, '*') + phone.slice(-4)
    : '';

  return (
    <SafeAreaView style={styles.safe}>
      <KeyboardAvoidingView
        behavior={Platform.OS === 'ios' ? 'padding' : 'height'}
        style={styles.flex}
      >
        <View style={styles.container}>
          {/* Back */}
          <Pressable
            onPress={() => router.back()}
            style={styles.backBtn}
            accessibilityLabel="Volver"
            accessibilityRole="button"
          >
            <Text style={styles.backText}>← Volver</Text>
          </Pressable>

          {/* Header */}
          <View style={styles.header}>
            <View style={styles.iconCircle}>
              <Text style={styles.iconText}>🔐</Text>
            </View>
            <Text style={styles.title}>Verificá tu número</Text>
            <Text style={styles.subtitle}>
              Te enviamos un código de {OTP_LENGTH} dígitos a{'\n'}
              <Text style={styles.phoneHighlight}>{maskedPhone}</Text>
              {fullName ? `\nHola, ${fullName}!` : ''}
            </Text>
          </View>

          {/* OTP digit boxes */}
          <View style={styles.otpRow} accessibilityLabel="Código de verificación">
            {digits.map((digit, i) => (
              <TextInput
                key={i}
                ref={(el) => { inputRefs.current[i] = el; }}
                style={[styles.digitBox, digit ? styles.digitBoxFilled : null]}
                value={digit}
                onChangeText={(v) => handleDigitChange(v, i)}
                onKeyPress={({ nativeEvent }) => handleKeyPress(nativeEvent.key, i)}
                keyboardType="number-pad"
                maxLength={6} // Allow paste of full 6-digit code
                textAlign="center"
                selectTextOnFocus
                autoFocus={i === 0}
                accessibilityLabel={`Dígito ${i + 1} de ${OTP_LENGTH}`}
              />
            ))}
          </View>

          {/* Inline error */}
          {error !== '' && (
            <View style={styles.errorBanner}>
              <Text style={styles.errorText}>{error}</Text>
            </View>
          )}
          {resendSuccess !== '' && (
            <View style={styles.successBanner}>
              <Text style={styles.successText}>{resendSuccess}</Text>
            </View>
          )}

          {/* Verify button */}
          <Button
            title="Verificar"
            onPress={handleVerify}
            loading={loading}
            disabled={code.length !== OTP_LENGTH}
            fullWidth
            style={styles.verifyBtn}
          />

          {/* Resend */}
          <Pressable
            onPress={handleResend}
            disabled={cooldown > 0 || resending}
            style={styles.resendBtn}
            accessibilityRole="button"
            accessibilityLabel={
              cooldown > 0 ? `Reenviar en ${cooldown}s` : 'Reenviar código'
            }
          >
            <Text style={[styles.resendText, cooldown > 0 && styles.resendDisabled]}>
              {cooldown > 0
                ? `Reenviar código en ${cooldown}s`
                : resending
                ? 'Enviando...'
                : '¿No recibiste el código? Reenviar'}
            </Text>
          </Pressable>
        </View>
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
  container: {
    flex: 1,
    paddingHorizontal: spacing.xl,
    paddingTop: spacing.lg,
    paddingBottom: spacing.xxl,
  },
  backBtn: {
    minHeight: 44,
    justifyContent: 'center',
    alignSelf: 'flex-start',
    marginBottom: spacing.lg,
  },
  backText: {
    ...typography.bodySmall,
    color: colors.primary,
    fontWeight: '600',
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
    lineHeight: 20,
  },
  phoneHighlight: {
    ...typography.subtitle,
    color: colors.primary,
  },
  otpRow: {
    flexDirection: 'row',
    justifyContent: 'center',
    gap: spacing.sm,
    marginBottom: spacing.xl,
  },
  digitBox: {
    width: 48,
    height: 56,
    borderWidth: 1.5,
    borderColor: colors.border,
    borderRadius: borderRadius.md,
    ...typography.h2,
    color: colors.text,
    backgroundColor: colors.surface,
    // minHeight 44 is satisfied by the 56 explicit height above
  },
  digitBoxFilled: {
    borderColor: colors.primary,
    backgroundColor: colors.primary + '08',
  },
  errorBanner: {
    backgroundColor: colors.errorLight,
    paddingVertical: spacing.sm,
    paddingHorizontal: spacing.lg,
    borderRadius: borderRadius.md,
    marginBottom: spacing.lg,
  },
  errorText: {
    ...typography.bodySmall,
    color: colors.error,
    textAlign: 'center',
    fontWeight: '500',
  },
  successBanner: {
    backgroundColor: colors.successLight,
    paddingVertical: spacing.sm,
    paddingHorizontal: spacing.lg,
    borderRadius: borderRadius.md,
    marginBottom: spacing.lg,
  },
  successText: {
    ...typography.bodySmall,
    color: colors.success,
    textAlign: 'center',
    fontWeight: '500',
  },
  verifyBtn: {
    marginBottom: spacing.lg,
  },
  resendBtn: {
    minHeight: 44,
    alignItems: 'center',
    justifyContent: 'center',
  },
  resendText: {
    ...typography.bodySmall,
    color: colors.primary,
    fontWeight: '600',
  },
  resendDisabled: {
    color: colors.textTertiary,
  },
});
