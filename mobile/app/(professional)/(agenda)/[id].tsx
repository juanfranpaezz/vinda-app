import React, { useState, useCallback, useEffect } from 'react';
import { View, Text, StyleSheet, ScrollView, Alert, TouchableOpacity, Linking } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { professionalAPI } from '../../../src/services/api/professionalAPI';
import { Button, Card, LoadingSpinner } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';
import { formatAppointmentDate, formatAppointmentTime } from '../../../src/utils/dateUtils';
import type { AppointmentDTO, ClientNoteDTO, CompanyNotePolicyDTO } from '../../../src/types/api';
import { APPOINTMENT_STATUS_LABELS } from '../../../src/utils/constants';

const statusLabel = APPOINTMENT_STATUS_LABELS;

export default function ProfessionalAppointmentDetailScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const router = useRouter();
  const [appointment, setAppointment] = useState<AppointmentDTO | null>(null);
  const [loading, setLoading] = useState(true);
  const [actionLoading, setActionLoading] = useState(false);
  const [clientNotes, setClientNotes] = useState<ClientNoteDTO[]>([]);
  const [notePolicy, setNotePolicy] = useState<CompanyNotePolicyDTO | null>(null);

  const loadDetail = useCallback(async () => {
    if (!id) return;
    try {
      const apt = await professionalAPI.getAppointmentById(Number(id));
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

  // F2-2: Load notes for this client
  useEffect(() => {
    if (!appointment?.clientId || !appointment?.companyId) return;
    professionalAPI
      .getClientNotes(appointment.clientId, appointment.companyId)
      .then(setClientNotes)
      .catch(() => {});
    professionalAPI
      .getNotePolicy(appointment.companyId)
      .then(setNotePolicy)
      .catch(() => {});
  }, [appointment?.clientId, appointment?.companyId]);

  const runAction = useCallback(
    async (
      action: () => Promise<AppointmentDTO>,
      successMessage: string
    ) => {
      setActionLoading(true);
      try {
        const updated = await action();
        setAppointment(updated);
        Alert.alert('Listo', successMessage);
      } catch (e: unknown) {
        const msg =
          e && typeof e === 'object' && 'response' in e
            ? (e as { response?: { data?: { message?: string } } }).response?.data?.message
            : undefined;
        Alert.alert('Error', msg ?? 'No se pudo completar la acción');
      } finally {
        setActionLoading(false);
      }
    },
    []
  );

  const handleConfirm = () =>
    runAction(() => professionalAPI.confirmAppointment(appointment!.id), 'Turno confirmado');

  const handleMarkAttended = () =>
    runAction(() => professionalAPI.markAttended(appointment!.id), 'Marcado como asistido');

  const handleNoShow = () => {
    Alert.alert(
      'Marcar no asistió',
      '¿El cliente no se presentó al turno?',
      [
        { text: 'Cancelar', style: 'cancel' },
        {
          text: 'Sí',
          onPress: () =>
            runAction(
              () => professionalAPI.markNoShow(appointment!.id),
              'Marcado como no asistió'
            ),
        },
      ]
    );
  };

  const handleCancel = () => {
    Alert.alert(
      'Cancelar turno',
      '¿Estás seguro?',
      [
        { text: 'No', style: 'cancel' },
        {
          text: 'Sí, cancelar',
          style: 'destructive',
          onPress: () =>
            runAction(
              () => professionalAPI.cancelAppointment(appointment!.id),
              'Turno cancelado'
            ).then(() => router.back()),
        },
      ]
    );
  };

  const handleRegisterPayment = (method: string) => {
    runAction(
      () =>
        professionalAPI.updatePayment(appointment!.id, {
          paid: true,
          paymentMethod: method,
        }),
      'Pago registrado'
    );
  };

  const showPaymentOptions = () => {
    Alert.alert('Registrar pago', 'Elegí el método de pago', [
      { text: 'Cancelar', style: 'cancel' },
      { text: 'Efectivo', onPress: () => handleRegisterPayment('CASH') },
      { text: 'Tarjeta', onPress: () => handleRegisterPayment('CARD') },
      { text: 'Transferencia', onPress: () => handleRegisterPayment('TRANSFER') },
      { text: 'Mercado Pago', onPress: () => handleRegisterPayment('MERCADO_PAGO') },
      { text: 'Otro', onPress: () => handleRegisterPayment('OTHER') },
    ]);
  };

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

  const canConfirm = appointment.status === 'PENDING' || appointment.status === 'PENDING_APPROVAL';
  const canMarkAttended =
    appointment.status === 'CONFIRMED' || appointment.status === 'NO_SHOW';
  const canNoShow = appointment.status === 'CONFIRMED';
  const canCancel =
    appointment.status !== 'CANCELLED' &&
    appointment.status !== 'COMPLETED' &&
    appointment.status !== 'NO_SHOW';
  const canRegisterPayment = !appointment.isPaid && appointment.status !== 'CANCELLED';

  const clientName =
    (appointment.clientNames && appointment.clientNames[0]) ?? appointment.clientName ?? '—';

  return (
    <SafeAreaView style={styles.safe}>
      <ScrollView contentContainerStyle={styles.scroll}>
        <View style={styles.header}>
          <Text style={styles.statusBadge}>
            {statusLabel[appointment.status] ?? appointment.status}
          </Text>
          <Text style={styles.serviceName}>{appointment.serviceName ?? 'Turno'}</Text>
          <Text style={styles.clientName}>{clientName}</Text>
          {appointment.clientPhone ? (
            <View style={styles.contactRow}>
              <TouchableOpacity
                style={styles.contactBtn}
                onPress={() => {
                  const cleaned = appointment.clientPhone!.replace(/[^+\d]/g, '');
                  Linking.openURL(`tel:${cleaned}`).catch(() => {});
                }}
                accessibilityLabel={`Llamar a ${clientName}`}
                accessibilityRole="button"
              >
                <Ionicons name="call-outline" size={18} color={colors.primary} />
                <Text style={styles.contactLabel}>Llamar</Text>
              </TouchableOpacity>
              <TouchableOpacity
                style={[styles.contactBtn, styles.waBtnDetail]}
                onPress={() => {
                  const cleaned = appointment.clientPhone!.replace(/[^+\d]/g, '');
                  const waNumber = cleaned.startsWith('+') ? cleaned.slice(1) : cleaned;
                  Linking.openURL(`https://wa.me/${waNumber}`).catch(() => {});
                }}
                accessibilityLabel={`Enviar WhatsApp a ${clientName}`}
                accessibilityRole="button"
              >
                <Ionicons name="logo-whatsapp" size={18} color="#25D366" />
                <Text style={[styles.contactLabel, { color: '#25D366' }]}>WhatsApp</Text>
              </TouchableOpacity>
            </View>
          ) : null}
          <Text style={styles.meta}>
            {formatAppointmentDate(appointment.date, appointment.startTime)} ·{' '}
            {formatAppointmentTime(appointment.startTime, appointment.endTime)}
          </Text>
          <Text style={styles.company}>{appointment.companyName}</Text>
          {appointment.branchName && (
            <Text style={styles.branch}>{appointment.branchName}</Text>
          )}
        </View>

        {appointment.isPaid && (
          <Card style={styles.paymentCard}>
            <View style={styles.paymentRow}>
              <Ionicons name="card-outline" size={20} color={colors.success} />
              <Text style={styles.paymentText}>
                Pagado
                {appointment.manualPaymentMethod && ` · ${appointment.manualPaymentMethod}`}
                {appointment.paidAmount != null && ` · $${appointment.paidAmount}`}
              </Text>
            </View>
          </Card>
        )}

        {/* F2-2: Client Notes (read-only) */}
        {clientNotes.length > 0 && (
          <Card style={styles.notesCard}>
            <View style={styles.notesSectionHeader}>
              <Text style={styles.notesSectionTitle}>Notas del cliente</Text>
              {notePolicy && (
                <View style={[
                  styles.visibilityBadge,
                  { backgroundColor: notePolicy.ownerCanReadNotes ? '#fff3e0' : '#e8f5e9' },
                ]}>
                  <Ionicons
                    name={notePolicy.ownerCanReadNotes ? 'eye-outline' : 'lock-closed-outline'}
                    size={12}
                    color={notePolicy.ownerCanReadNotes ? '#e65100' : '#2e7d32'}
                  />
                  <Text style={[
                    styles.visibilityText,
                    { color: notePolicy.ownerCanReadNotes ? '#e65100' : '#2e7d32' },
                  ]}>
                    {notePolicy.ownerCanReadNotes ? 'Visible al dueño' : 'Solo vos'}
                  </Text>
                </View>
              )}
            </View>
            {clientNotes
              .filter(n => n.noteType === 'STICKY')
              .map(note => (
                <View key={note.id} style={styles.stickyNote}>
                  <Text style={styles.noteLabel}>NOTA FIJA</Text>
                  <Text style={styles.noteContent}>{note.content}</Text>
                </View>
              ))}
            {clientNotes
              .filter(n => n.noteType === 'SESSION')
              .slice(0, 3)
              .map(note => (
                <View key={note.id} style={styles.sessionNote}>
                  <Text style={styles.noteContent}>{note.content}</Text>
                  <Text style={styles.noteDate}>
                    {new Date(note.createdAt).toLocaleDateString('es-AR', {
                      day: '2-digit', month: '2-digit', year: '2-digit',
                    })}
                  </Text>
                </View>
              ))}
          </Card>
        )}

        <View style={styles.actions}>
          {canConfirm && (
            <Button
              title="Confirmar turno"
              onPress={handleConfirm}
              loading={actionLoading}
              disabled={actionLoading}
              fullWidth
              style={styles.actionBtn}
              testID="confirm-appointment-btn"
              accessibilityLabel="Confirmar turno"
            />
          )}
          {canMarkAttended && (
            <Button
              title="Marcar asistencia"
              onPress={handleMarkAttended}
              variant="secondary"
              loading={actionLoading}
              disabled={actionLoading}
              fullWidth
              style={styles.actionBtn}
              testID="mark-attended-btn"
              accessibilityLabel="Marcar como asistido"
            />
          )}
          {canNoShow && (
            <Button
              title="No asistió"
              onPress={handleNoShow}
              variant="outline"
              loading={actionLoading}
              disabled={actionLoading}
              fullWidth
              style={styles.actionBtn}
              testID="mark-no-show-btn"
              accessibilityLabel="Marcar como no asistió"
            />
          )}
          {canRegisterPayment && (
            <Button
              title="Registrar pago"
              onPress={showPaymentOptions}
              variant="outline"
              loading={actionLoading}
              disabled={actionLoading}
              fullWidth
              style={styles.actionBtn}
              testID="register-payment-btn"
              accessibilityLabel="Registrar pago del turno"
            />
          )}
          {canCancel && (
            <Button
              title="Cancelar turno"
              onPress={handleCancel}
              variant="danger"
              loading={actionLoading}
              disabled={actionLoading}
              fullWidth
              style={styles.actionBtn}
              testID="cancel-appointment-btn"
              accessibilityLabel="Cancelar turno"
            />
          )}
        </View>

        <Button title="Volver" onPress={() => router.back()} variant="ghost" fullWidth testID="back-btn" accessibilityLabel="Volver a la agenda" />
      </ScrollView>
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
  header: {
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
  clientName: {
    ...typography.subtitle,
    color: colors.text,
    marginBottom: spacing.xs,
  },
  meta: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginBottom: spacing.xs,
  },
  company: {
    ...typography.bodySmall,
    color: colors.textSecondary,
  },
  branch: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
  },
  paymentCard: {
    marginBottom: spacing.xl,
  },
  paymentRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
  },
  paymentText: {
    ...typography.body,
    color: colors.success,
  },
  actions: {
    marginBottom: spacing.xl,
  },
  actionBtn: {
    marginBottom: spacing.sm,
  },
  contactRow: {
    flexDirection: 'row',
    gap: spacing.md,
    marginTop: spacing.sm,
    marginBottom: spacing.xs,
  },
  contactBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    paddingVertical: spacing.xs,
    paddingHorizontal: spacing.md,
    borderRadius: 20,
    borderWidth: 1,
    borderColor: colors.border ?? '#e5e5e5',
    backgroundColor: colors.background,
  },
  waBtnDetail: {
    borderColor: '#25D366',
    backgroundColor: '#f0fdf4',
  },
  contactLabel: {
    ...typography.bodySmall,
    color: colors.primary,
    fontWeight: '600',
  },
  // F2-2: Notes styles
  notesCard: {
    marginBottom: spacing.xl,
  },
  notesSectionHeader: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginBottom: spacing.md,
  },
  notesSectionTitle: {
    ...typography.subtitle,
    color: colors.text,
  },
  visibilityBadge: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 4,
    paddingHorizontal: spacing.sm,
    paddingVertical: 2,
    borderRadius: 12,
  },
  visibilityText: {
    fontSize: 11,
    fontWeight: '500',
  },
  stickyNote: {
    backgroundColor: '#fffbcc',
    borderRadius: 8,
    padding: spacing.md,
    marginBottom: spacing.sm,
    borderLeftWidth: 3,
    borderLeftColor: '#f5c518',
  },
  noteLabel: {
    fontSize: 10,
    fontWeight: '700',
    color: '#92400e',
    marginBottom: 4,
    letterSpacing: 0.5,
  },
  sessionNote: {
    backgroundColor: '#f9fafb',
    borderRadius: 8,
    padding: spacing.md,
    marginBottom: spacing.sm,
    borderLeftWidth: 2,
    borderLeftColor: '#d4d4d4',
  },
  noteContent: {
    ...typography.bodySmall,
    color: colors.text,
  },
  noteDate: {
    fontSize: 11,
    color: colors.textSecondary,
    marginTop: 4,
  },
});
