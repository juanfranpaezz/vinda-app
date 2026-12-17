import React, { useState } from 'react';
import { View, Text, StyleSheet, ScrollView } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useLocalSearchParams, useRouter } from 'expo-router';
import * as Haptics from 'expo-haptics';
import * as WebBrowser from 'expo-web-browser';
import { clientAPI } from '../../../src/services/api/clientAPI';
import { paymentAPI } from '../../../src/services/api/paymentAPI';
import { Button, StepIndicator } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';

function formatDateHuman(dateStr: string): string {
  if (!dateStr) return '';
  try {
    const date = new Date(dateStr + 'T12:00:00');
    const result = date.toLocaleDateString('es-AR', {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
    });
    // Capitalise first letter
    return result.charAt(0).toUpperCase() + result.slice(1);
  } catch {
    return dateStr;
  }
}

type Step = 'confirm' | 'payment';

export default function ConfirmBookingScreen() {
  const params = useLocalSearchParams<{
    branchId: string;
    serviceId: string;
    date: string;
    time: string;
    professionalId?: string;
    serviceName?: string;
    branchName?: string;
    companyId?: string;
    depositRequired?: string;
    depositAmount?: string;
  }>();
  const router = useRouter();
  const [loading, setLoading] = useState(false);
  const [payingDeposit, setPayingDeposit] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [step, setStep] = useState<Step>('confirm');
  const [bookedAppointmentId, setBookedAppointmentId] = useState<number | null>(null);

  const branchId = params.branchId ? Number(params.branchId) : 0;
  const serviceId = params.serviceId ? Number(params.serviceId) : 0;
  const date = params.date ?? '';
  const time = params.time ?? '';
  const professionalId = params.professionalId ? Number(params.professionalId) : undefined;
  const companyId = params.companyId ? Number(params.companyId) : null;
  const depositRequired = params.depositRequired === 'true';
  const depositAmountRaw = params.depositAmount ? Number(params.depositAmount) : null;

  const handleConfirm = async () => {
    if (!branchId || !serviceId || !date || !time) {
      setErrorMsg('Faltan datos para confirmar el turno');
      return;
    }
    setErrorMsg(null);
    setLoading(true);
    try {
      const appointment = await clientAPI.bookAppointmentBySlot({
        serviceId,
        branchId,
        professionalId,
        date,
        time: time.length === 5 ? time : time.slice(0, 5),
      });

      await Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success);

      // D4: If deposit required, show payment step instead of navigating directly to success
      if (depositRequired && companyId) {
        setBookedAppointmentId(appointment.id);
        setStep('payment');
        return;
      }

      // No deposit — navigate directly to success screen
      // eslint-disable-next-line @typescript-eslint/no-explicit-any
      router.replace({
        pathname: '/(client)/(search)/booking-success' as any,
        params: {
          serviceName: params.serviceName ?? '',
          branchName: params.branchName ?? '',
          date,
          time: time.length >= 5 ? time.slice(0, 5) : time,
        },
      });
    } catch (e: unknown) {
      await Haptics.notificationAsync(Haptics.NotificationFeedbackType.Error);
      const message =
        e && typeof e === 'object' && 'response' in e
          ? (e as { response?: { data?: { message?: string } } }).response?.data?.message
          : undefined;
      setErrorMsg(message ?? 'No se pudo reservar el turno. Intentá de nuevo.');
    } finally {
      setLoading(false);
    }
  };

  /**
   * Opens MercadoPago Checkout Pro in an in-app browser (WAVE B8 fix M14-04).
   *
   * Why WebBrowser instead of Linking.openURL:
   *   - Apple Guideline §4.7 (2025 enforcement) prefers in-app browsers
   *     (SFSafariViewController on iOS, Chrome Custom Tabs on Android) for
   *     external payment flows. Linking.openURL launches Safari standalone,
   *     accepted but creates context-switch friction (user might lose return path).
   *   - WebBrowser closes itself when MP redirects to back_urls (deep-link),
   *     so user is automatically returned to the app.
   *   - Confirmation of payment is asynchronous via webhook — the screen just
   *     proceeds to "turno reservado" regardless of WebBrowser outcome.
   */
  const handlePayDeposit = async () => {
    if (!bookedAppointmentId || !companyId) return;
    setPayingDeposit(true);
    setErrorMsg(null);
    try {
      const preference = await paymentAPI.createPaymentPreference(bookedAppointmentId, companyId);
      // In sandbox mode use sandboxInitPoint, in production use initPoint
      const payUrl = preference.sandboxInitPoint || preference.initPoint;
      if (!payUrl) {
        throw new Error('No se recibió la URL de pago de MercadoPago');
      }
      // Open in in-app browser — MercadoPago handles the checkout.
      // openBrowserAsync resolves when user closes the browser OR when the
      // back_url redirect completes. We don't await success/failure of payment
      // (webhook is the source of truth) — just relay to the success screen.
      const result = await WebBrowser.openBrowserAsync(payUrl, {
        // Tint matches VINDA brand on iOS toolbar
        toolbarColor: '#0f3a5a',
        controlsColor: '#ffffff',
        // Show URL bar so user can verify they're on mercadopago.com (anti-phishing)
        showTitle: true,
      });
      if (__DEV__) console.log('[MP] WebBrowser closed, type:', result.type);
      // After closing the WebBrowser, navigate to success screen
      // (payment confirmation will arrive via webhook; the screen just shows "turno reservado")
      // eslint-disable-next-line @typescript-eslint/no-explicit-any
      router.replace({
        pathname: '/(client)/(search)/booking-success' as any,
        params: {
          serviceName: params.serviceName ?? '',
          branchName: params.branchName ?? '',
          date,
          time: time.length >= 5 ? time.slice(0, 5) : time,
        },
      });
    } catch (e: unknown) {
      await Haptics.notificationAsync(Haptics.NotificationFeedbackType.Error);
      const message =
        e && typeof e === 'object' && 'message' in e
          ? (e as { message?: string }).message
          : undefined;
      setErrorMsg(message ?? 'Error al iniciar el pago. Podés pagarlo desde "Mis turnos".');
    } finally {
      setPayingDeposit(false);
    }
  };

  const handleSkipDeposit = () => {
    // Appointment is already booked — just navigate to success
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    router.replace({
      pathname: '/(client)/(search)/booking-success' as any,
      params: {
        serviceName: params.serviceName ?? '',
        branchName: params.branchName ?? '',
        date,
        time: time.length >= 5 ? time.slice(0, 5) : time,
      },
    });
  };

  const timeDisplay = time.length >= 5 ? time.slice(0, 5) : time;

  // ── Payment step (shown after booking when depositRequired) ──
  if (step === 'payment') {
    const displayAmount =
      depositAmountRaw != null && depositAmountRaw > 0
        ? depositAmountRaw.toLocaleString('es-AR', { minimumFractionDigits: 2 })
        : null;

    return (
      <SafeAreaView style={styles.safe}>
        <ScrollView contentContainerStyle={styles.scroll}>
          <Text style={styles.successIcon}>OK</Text>
          <Text style={styles.title}>¡Turno confirmado!</Text>
          <Text style={styles.depositSubtitle}>
            Este servicio requiere el pago de una seña para garantizar tu reserva.
          </Text>

          {displayAmount != null && (
            <View style={styles.depositBox}>
              <Text style={styles.depositLabel}>Seña a pagar</Text>
              <Text style={styles.depositValue}>
                ${displayAmount} {params.depositAmount ? 'ARS' : ''}
              </Text>
            </View>
          )}

          <Text style={styles.depositHint}>
            Al tocar "Pagar seña" se abrirá Mercado Pago en una ventana segura dentro de la app para completar el pago.
          </Text>

          {errorMsg ? (
            <View style={styles.errorBanner}>
              <Text style={styles.errorText}>{errorMsg}</Text>
            </View>
          ) : null}

          <Button
            title={
              payingDeposit
                ? 'Iniciando pago...'
                : displayAmount
                ? `Pagar seña de $${displayAmount}`
                : 'Pagar seña'
            }
            onPress={handlePayDeposit}
            loading={payingDeposit}
            disabled={payingDeposit}
            fullWidth
            style={styles.payButton}
          />
          <Button
            title="Pagar después"
            onPress={handleSkipDeposit}
            variant="ghost"
            fullWidth
            disabled={payingDeposit}
            style={styles.skipButton}
          />
        </ScrollView>
      </SafeAreaView>
    );
  }

  // ── Booking confirmation step ──
  return (
    <SafeAreaView style={styles.safe}>
      <StepIndicator
        currentStep={3}
        totalSteps={3}
        labels={['Sucursal', 'Horario', 'Confirmar']}
      />
      <ScrollView contentContainerStyle={styles.scroll}>
        <Text style={styles.title}>Confirmar turno</Text>

        <View style={styles.summary}>
          <SummaryRow label="Servicio" value={params.serviceName ?? `Servicio #${serviceId}`} />
          <SummaryRow label="Sucursal" value={params.branchName ?? `Sucursal #${branchId}`} />
          <SummaryRow label="Fecha" value={formatDateHuman(date) || date} />
          <SummaryRow label="Hora" value={timeDisplay} />
          {depositRequired && (
            <SummaryRow
              label="Seña"
              value={
                depositAmountRaw != null && depositAmountRaw > 0
                  ? `$${depositAmountRaw.toLocaleString('es-AR', { minimumFractionDigits: 2 })} ARS`
                  : 'Requerida'
              }
            />
          )}
        </View>

        {errorMsg ? (
          <View style={styles.errorBanner}>
            <Text style={styles.errorText}>{errorMsg}</Text>
          </View>
        ) : null}

        <Button
          title="Confirmar turno"
          onPress={handleConfirm}
          loading={loading}
          disabled={loading}
          fullWidth
          style={styles.confirmButton}
        />
        <Button
          title="Volver"
          onPress={() => router.back()}
          variant="ghost"
          fullWidth
          disabled={loading}
          style={styles.backButton}
        />
      </ScrollView>
    </SafeAreaView>
  );
}

function SummaryRow({ label, value }: { label: string; value: string }) {
  return (
    <View style={summaryStyles.row}>
      <Text style={summaryStyles.label}>{label}</Text>
      <Text style={summaryStyles.value}>{value}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  safe: {
    flex: 1,
    backgroundColor: colors.background,
  },
  scroll: {
    padding: spacing.xl,
    paddingBottom: spacing.xxxl,
    flexGrow: 1,
  },
  title: {
    ...typography.h2,
    color: colors.text,
    marginBottom: spacing.xl,
  },
  summary: {
    marginBottom: spacing.xxl,
    padding: spacing.lg,
    backgroundColor: colors.backgroundSecondary,
    borderRadius: 10,
  },
  errorBanner: {
    backgroundColor: colors.errorLight,
    borderRadius: 8,
    padding: spacing.md,
    marginBottom: spacing.lg,
  },
  errorText: {
    ...typography.bodySmall,
    color: colors.error,
  },
  confirmButton: {
    marginBottom: spacing.md,
    minHeight: 52,
  },
  backButton: {
    minHeight: 44,
  },
  // Payment step styles
  successIcon: {
    fontSize: 56,
    textAlign: 'center',
    marginBottom: spacing.md,
  },
  depositSubtitle: {
    ...typography.body,
    color: colors.textSecondary,
    textAlign: 'center',
    marginBottom: spacing.xl,
    lineHeight: 22,
  },
  depositBox: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    backgroundColor: '#f0fdf4',
    borderRadius: 10,
    padding: spacing.lg,
    marginBottom: spacing.xl,
  },
  depositLabel: {
    ...typography.subtitle,
    color: '#15803d',
  },
  depositValue: {
    ...typography.h3,
    color: '#15803d',
  },
  depositHint: {
    ...typography.caption,
    color: colors.textSecondary,
    textAlign: 'center',
    marginBottom: spacing.xl,
    lineHeight: 18,
  },
  payButton: {
    marginBottom: spacing.md,
    minHeight: 52,
    backgroundColor: '#009ee3',
  },
  skipButton: {
    minHeight: 44,
  },
});

const summaryStyles = StyleSheet.create({
  row: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    paddingVertical: spacing.sm,
    borderBottomWidth: 1,
    borderBottomColor: colors.borderLight,
  },
  label: {
    ...typography.bodySmall,
    color: colors.textSecondary,
  },
  value: {
    ...typography.body,
    color: colors.text,
  },
});
