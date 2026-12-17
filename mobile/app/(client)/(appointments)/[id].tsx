import React, { useState, useCallback, useEffect } from 'react';
import { View, Text, StyleSheet, ScrollView, Alert, Linking } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { clientAPI } from '../../../src/services/api/clientAPI';
import { Button, Card, LoadingSpinner } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';
import { formatAppointmentDate, formatAppointmentTime } from '../../../src/utils/dateUtils';
import type { AppointmentDTO } from '../../../src/types/api';
import { APPOINTMENT_STATUS_LABELS } from '../../../src/utils/constants';
import { useAIScreenContext } from '../../../src/hooks/useAIScreenContext';
import FeedbackModal from '../../../src/components/client/FeedbackModal';

export default function AppointmentDetailScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  useAIScreenContext({ screen: 'appointment_detail', appointmentId: id });
  const router = useRouter();
  const [appointment, setAppointment] = useState<AppointmentDTO | null>(null);
  const [loading, setLoading] = useState(true);
  const [actionLoading, setActionLoading] = useState(false);
  const [feedbackVisible, setFeedbackVisible] = useState(false);
  const [hasRated, setHasRated] = useState(false);

  const loadDetail = useCallback(async () => {
    if (!id) return;
    try {
      const apt = await clientAPI.getAppointmentById(Number(id));
      setAppointment(apt);
    } catch {
      setAppointment(null);
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    loadDetail();
  }, [loadDetail]);

  const handleCancel = useCallback(() => {
    if (!appointment) return;
    Alert.alert(
      'Cancelar turno',
      '¿Estás seguro de que querés cancelar este turno?',
      [
        { text: 'No', style: 'cancel' },
        {
          text: 'Sí, cancelar',
          style: 'destructive',
          onPress: async () => {
            setActionLoading(true);
            try {
              await clientAPI.cancelAppointment(appointment.id);
              Alert.alert('Listo', 'Turno cancelado');
              router.back();
            } catch (e) {
              Alert.alert('Error', 'No se pudo cancelar el turno');
            } finally {
              setActionLoading(false);
            }
          },
        },
      ]
    );
  }, [appointment, router]);

  if (loading) {
    return <LoadingSpinner fullScreen message="Cargando..." />;
  }

  if (!appointment) {
    return (
      <SafeAreaView style={styles.safe}>
        <View style={styles.centered}>
          <Text style={styles.errorText}>No se encontró el turno</Text>
          <Button title="Volver" onPress={() => router.back()} variant="outline" />
        </View>
      </SafeAreaView>
    );
  }

  const canCancel =
    appointment.status === 'CONFIRMED' ||
    appointment.status === 'PENDING' ||
    appointment.status === 'PENDING_APPROVAL';
  // WAVE-B7 fix CAT08-05 (audit 2026-04-25): reschedule only on active future bookings.
  // Same status gating as cancel — backend additionally enforces minHoursBeforeChangeOrCancel.
  const canReschedule =
    appointment.status === 'CONFIRMED' || appointment.status === 'PENDING';
  const isCompleted = appointment.status === 'COMPLETED';
  const canRebook = isCompleted && appointment.companyId && appointment.branchId;
  const canRate = isCompleted && !hasRated;
  // WAVE-B7 fix CAT08-06 (audit 2026-04-25): show streamingUrl join button when set.
  // streamingUrl is populated by backend for virtual appointments (Zoom/Meet).
  const hasStreamingUrl = !!appointment.streamingUrl && appointment.streamingUrl.length > 0;
  const statusLabel = APPOINTMENT_STATUS_LABELS;

  const handleSubmitRating = useCallback(async (payload: {
    appointmentId: number;
    serviceRating: number;
    professionalRating?: number;
    reviewText?: string;
    source: 'IN_APP_MODAL';
  }) => {
    await clientAPI.createRating(payload);
    setHasRated(true);
  }, []);

  const handleRebook = useCallback(() => {
    if (!appointment?.companyId || !appointment?.branchId) return;
    // Navigate to company page to re-book the same service/professional
    router.push({
      pathname: '/(client)/(search)/branch/[branchId]',
      params: { branchId: String(appointment.branchId) },
    });
  }, [appointment, router]);

  // WAVE-B7 fix CAT08-05 (audit 2026-04-25): navigate to dedicated reschedule screen
  const handleReschedule = useCallback(() => {
    if (!appointment) return;
    router.push(`/(client)/(appointments)/reschedule/${appointment.id}` as never);
  }, [appointment, router]);

  // WAVE-B7 fix CAT08-06 (audit 2026-04-25): open streamingUrl in external browser/app.
  // Linking.openURL pasa al SO la decisión de qué app abrir (Zoom, Meet, browser).
  // Si la URL falla a abrir, mostramos error claro en lugar de fallar silenciosamente.
  const handleJoinStreaming = useCallback(async () => {
    if (!appointment?.streamingUrl) return;
    try {
      const supported = await Linking.canOpenURL(appointment.streamingUrl);
      if (!supported) {
        Alert.alert(
          'No se pudo abrir el link',
          'Tu dispositivo no puede abrir este link. Copialo y pegalo en tu navegador:\n\n' +
            appointment.streamingUrl
        );
        return;
      }
      await Linking.openURL(appointment.streamingUrl);
    } catch {
      Alert.alert('Error', 'No pudimos abrir el link de la videollamada.');
    }
  }, [appointment]);

  return (
    <SafeAreaView style={styles.safe}>
      <ScrollView contentContainerStyle={styles.scroll}>
        <Card style={styles.card}>
          <Text style={styles.statusBadge}>{statusLabel[appointment.status] ?? appointment.status}</Text>
          <Text style={styles.serviceName}>{appointment.serviceName || 'Turno'}</Text>
          <Text style={styles.professional}>{appointment.professionalName}</Text>
          <Text style={styles.company}>{appointment.companyName}</Text>
          {appointment.branchName && (
            <Text style={styles.branch}>Sucursal: {appointment.branchName}</Text>
          )}
          <View style={styles.dateTimeRow}>
            <Text style={styles.label}>Fecha y hora</Text>
            <Text style={styles.value}>
              {formatAppointmentDate(appointment.date, appointment.startTime)} ·{' '}
              {formatAppointmentTime(appointment.startTime, appointment.endTime)}
            </Text>
          </View>
          {appointment.roomName && (
            <Text style={styles.room}>Sala: {appointment.roomName}</Text>
          )}
        </Card>

        {/* WAVE-B7 fix CAT08-06 (audit 2026-04-25): join streaming for virtual appointments */}
        {hasStreamingUrl && (
          <Button
            title="Unirse a la videollamada"
            onPress={handleJoinStreaming}
            variant="primary"
            style={styles.rebookButton}
            testID="join-streaming-btn"
            accessibilityLabel="Unirse a la videollamada del turno"
          />
        )}

        {canRate && (
          <Button
            title="Calificar turno"
            onPress={() => setFeedbackVisible(true)}
            variant="primary"
            style={styles.rebookButton}
            testID="rate-appointment-btn"
            accessibilityLabel="Calificar turno"
          />
        )}

        {canRebook && (
          <Button
            title="Reservar de nuevo"
            onPress={handleRebook}
            variant="outline"
            style={styles.rebookButton}
            testID="rebook-appointment-btn"
            accessibilityLabel="Reservar de nuevo"
          />
        )}

        {/* WAVE-B7 fix CAT08-05 (audit 2026-04-25): reschedule from mobile, paridad con web */}
        {canReschedule && (
          <Button
            title="Reagendar turno"
            onPress={handleReschedule}
            variant="outline"
            style={styles.rebookButton}
            testID="reschedule-appointment-btn"
            accessibilityLabel="Reagendar turno"
          />
        )}

        {canCancel && (
          <Button
            title="Cancelar turno"
            onPress={handleCancel}
            variant="danger"
            loading={actionLoading}
            disabled={actionLoading}
            style={styles.cancelButton}
            testID="cancel-appointment-btn"
            accessibilityLabel="Cancelar turno"
          />
        )}

        <Button title="Volver" onPress={() => router.back()} variant="outline" style={styles.backButton} testID="back-btn" accessibilityLabel="Volver" />
      </ScrollView>

      <FeedbackModal
        visible={feedbackVisible}
        appointmentId={appointment.id}
        professionalName={appointment.professionalName}
        serviceName={appointment.serviceName}
        onClose={() => setFeedbackVisible(false)}
        onSubmit={handleSubmitRating}
      />
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: {
    flex: 1,
    backgroundColor: colors.background,
  },
  scroll: {
    padding: spacing.xl,
  },
  centered: {
    flex: 1,
    justifyContent: 'center',
    alignItems: 'center',
    padding: spacing.xl,
  },
  errorText: {
    ...typography.body,
    color: colors.textSecondary,
    marginBottom: spacing.lg,
  },
  card: {
    marginBottom: spacing.xl,
  },
  statusBadge: {
    ...typography.caption,
    color: colors.primary,
    marginBottom: spacing.sm,
    textTransform: 'uppercase',
  },
  serviceName: {
    ...typography.h2,
    color: colors.text,
    marginBottom: spacing.xs,
  },
  professional: {
    ...typography.body,
    color: colors.text,
    marginBottom: spacing.xxs,
  },
  company: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginBottom: spacing.xs,
  },
  branch: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginBottom: spacing.sm,
  },
  dateTimeRow: {
    marginTop: spacing.sm,
    paddingTop: spacing.sm,
    borderTopWidth: 1,
    borderTopColor: colors.borderLight,
  },
  label: {
    ...typography.caption,
    color: colors.textTertiary,
  },
  value: {
    ...typography.body,
    color: colors.text,
    marginTop: spacing.xxs,
  },
  room: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: spacing.xs,
  },
  rebookButton: {
    marginBottom: spacing.md,
  },
  cancelButton: {
    marginBottom: spacing.md,
  },
  backButton: {},
});
