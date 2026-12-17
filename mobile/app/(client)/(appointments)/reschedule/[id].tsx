import React, { useState, useEffect, useCallback } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  Pressable,
  Alert,
  ActivityIndicator,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { addDays, format } from 'date-fns';
import { es } from 'date-fns/locale/es';
import { clientAPI } from '../../../../src/services/api/clientAPI';
import { publicAPI } from '../../../../src/services/api/publicAPI';
import { Button, Card, LoadingSpinner } from '../../../../src/components/ui';
import { colors, typography, spacing, borderRadius } from '../../../../src/theme';
import type { AppointmentDTO, AvailabilitySlotDTO } from '../../../../src/types/api';

/**
 * WAVE-B7 fix CAT08-05 (audit 2026-04-25).
 * Pantalla "Reagendar turno" — paridad con web RescheduleModal (AgendaView.jsx).
 *
 * Flujo:
 *   1. Cargar turno actual (clientAPI.getAppointmentById) — necesita branchId + serviceId
 *      para fetchear disponibilidad.
 *   2. Mostrar slots de los próximos 14 días para el mismo branch+service+professional.
 *   3. Al confirmar slot: clientAPI.rescheduleAppointment con startAt/endAt en LocalDateTime ISO.
 *   4. Volver al detalle del turno.
 *
 * Backend valida ventanas mínimas y disponibilidad real al recibir el PATCH.
 */
export default function RescheduleAppointmentScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const router = useRouter();

  const [appointment, setAppointment] = useState<AppointmentDTO | null>(null);
  const [slots, setSlots] = useState<AvailabilitySlotDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [selectedDate, setSelectedDate] = useState<string | null>(null);
  const [selectedSlot, setSelectedSlot] = useState<AvailabilitySlotDTO | null>(null);
  const [error, setError] = useState('');

  const load = useCallback(async () => {
    if (!id) return;
    setLoading(true);
    setError('');
    try {
      const apt = await clientAPI.getAppointmentById(Number(id));
      setAppointment(apt);

      if (!apt.branchId || !apt.serviceId) {
        // Datos insuficientes: el backend no nos envió branchId/serviceId, no podemos consultar slots.
        // Esto puede pasar si el turno tiene relaciones rotas — caso raro, nunca esperado en V1.
        setError(
          'No pudimos calcular los horarios disponibles para reagendar este turno. ' +
            'Cancelá el turno y reservá uno nuevo.'
        );
        setSlots([]);
        return;
      }

      const start = new Date();
      const end = addDays(start, 14);
      const av = await publicAPI.getBranchServiceAvailability(apt.branchId, apt.serviceId, {
        startDate: format(start, 'yyyy-MM-dd'),
        endDate: format(end, 'yyyy-MM-dd'),
        professionalId: apt.professionalId,
      });

      const list = av.slots ?? [];
      setSlots(list);
      if (list.length > 0) {
        setSelectedDate(list[0].date);
      }
    } catch (err: any) {
      const msg =
        err?.response?.data?.message || 'No pudimos cargar los horarios. Intentá de nuevo.';
      setError(msg);
      setSlots([]);
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    load();
  }, [load]);

  const slotsByDate = slots.reduce<Record<string, AvailabilitySlotDTO[]>>((acc, s) => {
    if (!acc[s.date]) acc[s.date] = [];
    acc[s.date].push(s);
    return acc;
  }, {});
  const dates = Object.keys(slotsByDate).sort();
  const currentDate = selectedDate ?? dates[0];
  const slotsToday = currentDate ? slotsByDate[currentDate] ?? [] : [];

  function buildIsoDateTime(date: string, time: string): string {
    // Backend AppointmentRescheduleDTO espera LocalDateTime ISO (sin TZ),
    // ej. "2026-04-30T10:30:00". El backend interpreta en su zona AR.
    // Garantizamos formato HH:mm:ss.
    const t = time.length === 5 ? `${time}:00` : time;
    return `${date}T${t}`;
  }

  function computeEndTime(startTime: string, durationMinutes: number): string {
    // startTime puede venir "HH:mm" o "HH:mm:ss". Normalizamos a minutos del día.
    const [h, m] = startTime.split(':').map((n) => parseInt(n, 10));
    const total = h * 60 + m + durationMinutes;
    const eh = Math.floor(total / 60) % 24;
    const em = total % 60;
    return `${String(eh).padStart(2, '0')}:${String(em).padStart(2, '0')}:00`;
  }

  const handleConfirm = useCallback(() => {
    if (!appointment || !selectedSlot) return;
    const startAt = buildIsoDateTime(selectedSlot.date, selectedSlot.time);
    const endTime = computeEndTime(selectedSlot.time, selectedSlot.durationMinutes);
    const endAt = buildIsoDateTime(selectedSlot.date, endTime);

    Alert.alert(
      'Confirmar nuevo horario',
      `¿Reagendar el turno al ${formatHumanDate(selectedSlot.date)} ${selectedSlot.time}?`,
      [
        { text: 'Cancelar', style: 'cancel' },
        {
          text: 'Confirmar',
          onPress: async () => {
            setSubmitting(true);
            setError('');
            try {
              await clientAPI.rescheduleAppointment(appointment.id, { startAt, endAt });
              Alert.alert('Listo', 'Tu turno fue reagendado.', [
                { text: 'OK', onPress: () => router.back() },
              ]);
            } catch (err: any) {
              const msg =
                err?.response?.data?.message ||
                'No pudimos reagendar el turno. Probá con otro horario.';
              setError(msg);
            } finally {
              setSubmitting(false);
            }
          },
        },
      ]
    );
  }, [appointment, selectedSlot, router]);

  if (loading) {
    return <LoadingSpinner fullScreen message="Cargando horarios..." />;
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

  return (
    <SafeAreaView style={styles.safe}>
      <ScrollView contentContainerStyle={styles.scroll}>
        <Text style={styles.title}>Reagendar turno</Text>
        <Text style={styles.subtitle}>
          {appointment.serviceName ?? 'Turno'} · {appointment.companyName ?? ''}
        </Text>
        <Text style={styles.currentSlot}>
          Actual: {formatHumanDate(appointment.date ?? '')} {(appointment.startTime ?? '').slice(0, 5)}
        </Text>

        {error !== '' && (
          <View style={styles.errorBanner} testID="reschedule-error-banner">
            <Text style={styles.errorBannerText}>{error}</Text>
          </View>
        )}

        {dates.length === 0 ? (
          <View style={styles.emptyState}>
            <Text style={styles.emptyText}>
              No hay horarios disponibles en los próximos 14 días.
            </Text>
          </View>
        ) : (
          <>
            {/* Date selector */}
            <Text style={styles.sectionLabel}>Elegí día</Text>
            <ScrollView
              horizontal
              showsHorizontalScrollIndicator={false}
              contentContainerStyle={styles.dateRow}
            >
              {dates.map((d) => {
                const isSelected = d === currentDate;
                return (
                  <Pressable
                    key={d}
                    onPress={() => {
                      setSelectedDate(d);
                      setSelectedSlot(null);
                    }}
                    style={[styles.dateChip, isSelected && styles.dateChipActive]}
                    accessibilityRole="button"
                    accessibilityLabel={`Día ${formatHumanDate(d)}`}
                    accessibilityState={{ selected: isSelected }}
                    testID={`reschedule-date-${d}`}
                  >
                    <Text
                      style={[
                        styles.dateChipText,
                        isSelected && styles.dateChipTextActive,
                      ]}
                    >
                      {formatShortDate(d)}
                    </Text>
                  </Pressable>
                );
              })}
            </ScrollView>

            {/* Time slots */}
            <Text style={styles.sectionLabel}>Elegí horario</Text>
            <View style={styles.slotsGrid}>
              {slotsToday.map((s) => {
                const isSelected =
                  selectedSlot?.date === s.date && selectedSlot?.time === s.time;
                return (
                  <Pressable
                    key={`${s.date}-${s.time}`}
                    onPress={() => setSelectedSlot(s)}
                    style={[styles.slotChip, isSelected && styles.slotChipActive]}
                    accessibilityRole="button"
                    accessibilityLabel={`Horario ${s.time}`}
                    accessibilityState={{ selected: isSelected }}
                    testID={`reschedule-slot-${s.date}-${s.time}`}
                  >
                    <Text
                      style={[
                        styles.slotChipText,
                        isSelected && styles.slotChipTextActive,
                      ]}
                    >
                      {s.time}
                    </Text>
                  </Pressable>
                );
              })}
            </View>
          </>
        )}

        <Button
          title="Confirmar nuevo horario"
          onPress={handleConfirm}
          loading={submitting}
          disabled={!selectedSlot || submitting}
          variant="primary"
          fullWidth
          style={styles.confirmButton}
          testID="reschedule-confirm-btn"
          accessibilityLabel="Confirmar reagendamiento"
        />

        <Button
          title="Cancelar"
          onPress={() => router.back()}
          variant="ghost"
          fullWidth
          style={styles.cancelButton}
          accessibilityLabel="Cancelar reagendamiento"
        />
      </ScrollView>
    </SafeAreaView>
  );
}

function formatHumanDate(iso: string): string {
  if (!iso) return '';
  try {
    const d = new Date(`${iso}T00:00:00`);
    return format(d, "EEEE d 'de' MMMM", { locale: es });
  } catch {
    return iso;
  }
}

function formatShortDate(iso: string): string {
  try {
    const d = new Date(`${iso}T00:00:00`);
    return format(d, 'EEE d MMM', { locale: es });
  } catch {
    return iso;
  }
}

const styles = StyleSheet.create({
  safe: {
    flex: 1,
    backgroundColor: colors.background,
  },
  scroll: {
    padding: spacing.xl,
    paddingBottom: spacing.xxl,
  },
  centered: {
    flex: 1,
    justifyContent: 'center',
    alignItems: 'center',
    padding: spacing.xl,
  },
  title: {
    ...typography.h2,
    color: colors.text,
    marginBottom: spacing.xs,
  },
  subtitle: {
    ...typography.body,
    color: colors.text,
    marginBottom: spacing.xs,
  },
  currentSlot: {
    ...typography.bodySmall,
    color: colors.textSecondary,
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
    fontWeight: '500',
  },
  errorText: {
    ...typography.body,
    color: colors.textSecondary,
    marginBottom: spacing.lg,
  },
  emptyState: {
    paddingVertical: spacing.xl,
    alignItems: 'center',
  },
  emptyText: {
    ...typography.body,
    color: colors.textSecondary,
    textAlign: 'center',
  },
  sectionLabel: {
    ...typography.label,
    color: colors.text,
    marginBottom: spacing.md,
    marginTop: spacing.lg,
  },
  dateRow: {
    flexDirection: 'row',
    gap: spacing.sm,
    paddingVertical: spacing.xs,
  },
  dateChip: {
    paddingHorizontal: spacing.lg,
    paddingVertical: spacing.md,
    minHeight: 44,
    borderRadius: borderRadius.md,
    borderWidth: 1.5,
    borderColor: colors.border,
    backgroundColor: colors.surface,
    justifyContent: 'center',
  },
  dateChipActive: {
    borderColor: colors.primary,
    backgroundColor: colors.primary,
  },
  dateChipText: {
    ...typography.bodySmall,
    color: colors.text,
    fontWeight: '500',
  },
  dateChipTextActive: {
    color: colors.textInverse,
    fontWeight: '600',
  },
  slotsGrid: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.sm,
  },
  slotChip: {
    minWidth: 80,
    minHeight: 44,
    paddingHorizontal: spacing.lg,
    paddingVertical: spacing.md,
    borderRadius: borderRadius.md,
    borderWidth: 1.5,
    borderColor: colors.border,
    backgroundColor: colors.surface,
    justifyContent: 'center',
    alignItems: 'center',
  },
  slotChipActive: {
    borderColor: colors.primary,
    backgroundColor: colors.primary,
  },
  slotChipText: {
    ...typography.body,
    color: colors.text,
    fontWeight: '500',
  },
  slotChipTextActive: {
    color: colors.textInverse,
    fontWeight: '600',
  },
  confirmButton: {
    marginTop: spacing.xl,
  },
  cancelButton: {
    marginTop: spacing.md,
  },
});
