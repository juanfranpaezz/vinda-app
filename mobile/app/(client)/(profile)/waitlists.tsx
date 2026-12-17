import React, { useState, useCallback, useEffect } from 'react';
import { View, Text, StyleSheet, ScrollView, Pressable, Alert } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { clientAPI } from '../../../src/services/api/clientAPI';
import { Button, Card, LoadingSpinner } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';
import type { WaitlistEntryDTO, AppointmentWaitlistType } from '../../../src/types/api';

const OFFER_TIMEOUT_HOURS = 24;
const OFFER_TIMEOUT_MS = OFFER_TIMEOUT_HOURS * 60 * 60 * 1000;

function typeLabel(t?: AppointmentWaitlistType): string {
  return t === 'CANCELLATION' ? 'Adelantar turno' : 'Nuevos turnos';
}

function offerBadge(notifiedAt?: string | null): { text: string; expired: boolean } | null {
  if (!notifiedAt) return null;
  const expires = new Date(new Date(notifiedAt).getTime() + OFFER_TIMEOUT_MS);
  const now = Date.now();
  const minsLeft = Math.max(0, Math.round((expires.getTime() - now) / 60000));
  if (minsLeft <= 0) return { text: 'Oferta expirada', expired: true };
  const hoursLeft = Math.floor(minsLeft / 60);
  const mins = minsLeft % 60;
  const timeStr = hoursLeft > 0 ? `${hoursLeft}h ${mins}min` : `${minsLeft} min`;
  return { text: `Turno ofrecido — ${timeStr} restantes`, expired: false };
}

export default function MyWaitlistsScreen() {
  const router = useRouter();
  const [waitlists, setWaitlists] = useState<WaitlistEntryDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [acting, setActing] = useState<number | null>(null);
  const [, setTick] = useState(0);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const data = await clientAPI.getMyWaitlists();
      setWaitlists(Array.isArray(data) ? data : []);
    } catch {
      setWaitlists([]);
      Alert.alert('Error', 'No se pudo cargar la lista de espera.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  useEffect(() => {
    const id = setInterval(() => setTick((t) => t + 1), 30000);
    return () => clearInterval(id);
  }, []);

  const handleAccept = async (id: number) => {
    setActing(id);
    try {
      await clientAPI.acceptWaitlistOffer(id);
      Alert.alert('Listo', 'Turno aceptado. Revisá tus turnos en la agenda.');
      load();
    } catch (e: unknown) {
      const msg =
        e && typeof e === 'object' && 'response' in e
          ? String((e as { response?: { data?: { message?: string } } }).response?.data?.message)
          : '';
      Alert.alert('Error', msg || 'No se pudo aceptar el turno.');
    } finally {
      setActing(null);
    }
  };

  const handleReject = async (id: number) => {
    setActing(id);
    try {
      await clientAPI.rejectWaitlistOffer(id);
      Alert.alert('Listo', 'Turno rechazado. Te avisamos si hay otro disponible.');
      load();
    } catch (e: unknown) {
      const msg =
        e && typeof e === 'object' && 'response' in e
          ? String((e as { response?: { data?: { message?: string } } }).response?.data?.message)
          : '';
      Alert.alert('Error', msg || 'No se pudo rechazar.');
    } finally {
      setActing(null);
    }
  };

  const handleCancel = (id: number) => {
    Alert.alert('Cancelar inscripción', '¿Salir de esta lista de espera?', [
      { text: 'No', style: 'cancel' },
      {
        text: 'Sí, cancelar',
        style: 'destructive',
        onPress: async () => {
          setActing(id);
          try {
            await clientAPI.cancelWaitlist(id);
            Alert.alert('Listo', 'Inscripción cancelada.');
            load();
          } catch {
            Alert.alert('Error', 'No se pudo cancelar.');
          } finally {
            setActing(null);
          }
        },
      },
    ]);
  };

  if (loading) {
    return (
      <SafeAreaView style={styles.safe}>
        <LoadingSpinner fullScreen message="Cargando…" />
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={styles.safe} edges={['top']}>
      <ScrollView contentContainerStyle={styles.scroll}>
        <Pressable
          onPress={() => router.back()}
          style={styles.backRow}
          accessibilityRole="button"
          accessibilityLabel="Volver atrás"
        >
          <Ionicons name="arrow-back" size={24} color={colors.text} />
          <Text style={styles.backText}>Volver</Text>
        </Pressable>

        <Text style={styles.title}>Mis listas de espera</Text>
        <Text style={styles.subtitle}>Turnos ofrecidos y solicitudes activas.</Text>

        {waitlists.length === 0 ? (
          <Card style={styles.emptyCard}>
            <Text style={styles.emptyEmoji}>🕐</Text>
            <Text style={styles.emptyTitle}>Sin listas de espera activas</Text>
            <Text style={styles.emptyHint}>
              Cuando te anotes en una lista desde el flujo de reserva, aparecerá aquí.
            </Text>
          </Card>
        ) : (
          waitlists.map((w) => {
            const badge = offerBadge(w.notifiedAt);
            const hasNotified = !!w.notifiedAt;
            const busy = acting === w.id;
            const showOfferActions = hasNotified && badge && !badge.expired;

            return (
              <Card
                key={w.id}
                style={[styles.card, hasNotified && styles.cardOffer]}
              >
                {badge ? (
                  <View style={[styles.badge, badge.expired && styles.badgeExpired]}>
                    <Text style={styles.badgeText}>{badge.text}</Text>
                  </View>
                ) : null}

                <View style={styles.rowTop}>
                  <View style={{ flex: 1 }}>
                    <Text style={styles.svcName}>{w.serviceName ?? 'Servicio'}</Text>
                    <Text style={styles.meta}>
                      {w.companyName ?? ''}
                      {w.professionalName ? ` · ${w.professionalName}` : ''}
                    </Text>
                  </View>
                  <View
                    style={[
                      styles.typePill,
                      w.waitlistType === 'CANCELLATION' ? styles.pillAmber : styles.pillGreen,
                    ]}
                  >
                    <Text
                      style={[
                        styles.typePillText,
                        w.waitlistType === 'CANCELLATION' ? styles.pillTextAmber : styles.pillTextGreen,
                      ]}
                    >
                      {typeLabel(w.waitlistType)}
                    </Text>
                  </View>
                </View>

                {showOfferActions ? (
                  <View style={styles.actionsRow}>
                    <Button
                      title={busy ? '…' : 'Aceptar turno'}
                      onPress={() => handleAccept(w.id)}
                      disabled={busy}
                      style={styles.btnAccept}
                    />
                    <Button
                      title="Rechazar"
                      variant="outline"
                      onPress={() => handleReject(w.id)}
                      disabled={busy}
                      style={styles.btnReject}
                    />
                  </View>
                ) : null}

                {!showOfferActions ? (
                  <Pressable
                    onPress={() => handleCancel(w.id)}
                    disabled={busy}
                    style={styles.cancelLink}
                    accessibilityRole="button"
                    accessibilityLabel={`Cancelar inscripción a ${w.serviceName ?? 'servicio'}`}
                  >
                    <Text style={[styles.cancelText, busy && styles.cancelDisabled]}>
                      {busy ? 'Procesando…' : 'Cancelar inscripción'}
                    </Text>
                  </Pressable>
                ) : null}
              </Card>
            );
          })
        )}
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1, backgroundColor: colors.background },
  scroll: { padding: spacing.xl, paddingBottom: spacing.xxl },
  backRow: { flexDirection: 'row', alignItems: 'center', gap: spacing.sm, marginBottom: spacing.md },
  backText: { ...typography.body, color: colors.text },
  title: { ...typography.h1, color: colors.text },
  subtitle: { ...typography.body, color: colors.textSecondary, marginBottom: spacing.lg },
  emptyCard: { alignItems: 'center', paddingVertical: spacing.xxl },
  emptyEmoji: { fontSize: 40, marginBottom: spacing.sm },
  emptyTitle: { ...typography.subtitle, color: colors.text, textAlign: 'center' },
  emptyHint: { ...typography.bodySmall, color: colors.textTertiary, textAlign: 'center', marginTop: spacing.sm },
  card: { marginBottom: spacing.md },
  cardOffer: { borderWidth: 1.5, borderColor: colors.info },
  badge: {
    alignSelf: 'flex-start',
    backgroundColor: colors.info,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xxs,
    borderRadius: 6,
    marginBottom: spacing.md,
  },
  badgeExpired: { backgroundColor: colors.textTertiary },
  badgeText: { color: colors.textInverse, fontSize: 12, fontWeight: '600' },
  rowTop: { flexDirection: 'row', justifyContent: 'space-between', gap: spacing.sm },
  svcName: { ...typography.subtitle, color: colors.text },
  meta: { ...typography.bodySmall, color: colors.textSecondary, marginTop: 2 },
  typePill: { borderRadius: 6, paddingHorizontal: spacing.sm, paddingVertical: 4 },
  pillGreen: { backgroundColor: colors.successLight },
  pillAmber: { backgroundColor: colors.warningLight },
  typePillText: { fontSize: 12, fontWeight: '600' },
  pillTextGreen: { color: colors.success },
  pillTextAmber: { color: colors.warning },
  actionsRow: { flexDirection: 'row', gap: spacing.sm, marginTop: spacing.md },
  btnAccept: { flex: 1 },
  btnReject: { flex: 1 },
  cancelLink: { marginTop: spacing.md, alignSelf: 'flex-end', minHeight: 44, justifyContent: 'center' },
  cancelText: { ...typography.bodySmall, color: colors.error, fontWeight: '500' },
  cancelDisabled: { color: colors.textTertiary },
});
