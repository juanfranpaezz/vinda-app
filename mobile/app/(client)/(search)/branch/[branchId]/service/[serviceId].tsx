import React, { useState, useCallback, useEffect, useRef } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  Pressable,
  ActivityIndicator,
} from 'react-native';
import * as Haptics from 'expo-haptics';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { addDays, format } from 'date-fns';
import { es } from 'date-fns/locale/es';
import { publicAPI } from '../../../../../../src/services/api/publicAPI';
import { Card, StepIndicator } from '../../../../../../src/components/ui';
import { colors, typography, spacing } from '../../../../../../src/theme';
import type { AvailabilitySlotDTO } from '../../../../../../src/types/api';

export default function ServiceSlotsScreen() {
  const localParams = useLocalSearchParams<{
    branchId: string;
    serviceId: string;
    serviceName?: string;
    branchName?: string;
    companyId?: string;
    depositRequired?: string;
    depositAmount?: string;
  }>();
  const {
    branchId,
    serviceId,
    serviceName = '',
    branchName = '',
    companyId = '',
    depositRequired = 'false',
    depositAmount = '',
  } = localParams;
  const router = useRouter();
  const [slots, setSlots] = useState<AvailabilitySlotDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [selectedDate, setSelectedDate] = useState<string | null>(null);

  const loadSlots = useCallback(async () => {
    if (!branchId || !serviceId) return;
    setLoading(true);
    try {
      const start = new Date();
      const end = addDays(start, 14);
      const res = await publicAPI.getBranchServiceAvailability(
        Number(branchId),
        Number(serviceId),
        {
          startDate: format(start, 'yyyy-MM-dd'),
          endDate: format(end, 'yyyy-MM-dd'),
        }
      );
      setSlots(res.slots ?? []);
      if (res.slots?.length && !selectedDate) {
        setSelectedDate(res.slots[0].date);
      }
    } catch {
      setSlots([]);
    } finally {
      setLoading(false);
    }
  }, [branchId, serviceId]);

  useEffect(() => {
    loadSlots();
  }, [loadSlots]);

  const slotsByDate = (slots ?? []).reduce<Record<string, AvailabilitySlotDTO[]>>((acc, s) => {
    const d = s.date;
    if (!acc[d]) acc[d] = [];
    acc[d].push(s);
    return acc;
  }, {});
  const dates = Object.keys(slotsByDate).sort();
  const currentDate = selectedDate ?? dates[0];
  const slotsForDay: AvailabilitySlotDTO[] = Array.isArray(slotsByDate[currentDate])
    ? slotsByDate[currentDate]
    : [];

  // Scarcity haptic: trigger light impact once when ≤5 slots for the day are shown
  const scarcityHapticFiredRef = useRef<string | null>(null);
  useEffect(() => {
    if (
      slotsForDay.length > 0 &&
      slotsForDay.length <= 5 &&
      scarcityHapticFiredRef.current !== currentDate
    ) {
      scarcityHapticFiredRef.current = currentDate ?? null;
      Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Light).catch(() => {});
    }
  }, [slotsForDay.length, currentDate]);

  const goToConfirm = useCallback(
    (slot: AvailabilitySlotDTO) => {
      const timeStr = typeof slot.time === 'string' ? slot.time.slice(0, 5) : `${String(slot.time).slice(0, 2)}:${String(slot.time).slice(2, 4)}`;
      const professionalId = slot.availableProfessionals?.[0]?.id;
      router.push({
        pathname: '/(client)/(search)/confirm',
        params: {
          branchId: branchId!,
          serviceId: serviceId!,
          date: slot.date,
          time: timeStr,
          serviceName,
          branchName,
          companyId,
          depositRequired,
          depositAmount,
          ...(professionalId != null && { professionalId: String(professionalId) }),
        },
      });
    },
    [router, branchId, serviceId, serviceName, branchName]
  );

  if (loading) {
    return (
      <SafeAreaView style={styles.safe}>
        <View style={styles.centered}>
          <ActivityIndicator size="large" color={colors.primary} />
          <Text style={styles.loadingText}>Buscando turnos...</Text>
        </View>
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={styles.safe}>
      <StepIndicator
        currentStep={2}
        totalSteps={3}
        labels={['Sucursal', 'Horario', 'Confirmar']}
      />
      <ScrollView contentContainerStyle={styles.scroll}>
        <Pressable onPress={() => router.back()} style={styles.backRow}>
          <Text style={styles.backText}>← Elegir otro servicio</Text>
        </Pressable>

        <Text style={styles.title}>Elegí fecha y horario</Text>

        {dates.length === 0 ? (
          <Text style={styles.emptyText}>No hay turnos disponibles en los próximos 14 días</Text>
        ) : (
          <>
            <Text style={styles.sectionLabel}>Fecha</Text>
            <ScrollView horizontal showsHorizontalScrollIndicator={false} style={styles.datesRow}>
              {dates.map((d) => {
                const isSelected = d === currentDate;
                const daySlots = slotsByDate[d]?.length ?? 0;
                try {
                  const dateObj = new Date(d + 'T12:00:00');
                  const dayName = format(dateObj, 'EEE', { locale: es });
                  const dayNum = format(dateObj, 'd');
                  return (
                    <Pressable
                      key={d}
                      onPress={() => setSelectedDate(d)}
                      style={[styles.dateChip, isSelected && styles.dateChipSelected]}
                    >
                      <Text style={[styles.dateDayName, isSelected && styles.dateChipTextSelected]}>
                        {dayName}
                      </Text>
                      <Text style={[styles.dateDayNum, isSelected && styles.dateChipTextSelected]}>
                        {dayNum}
                      </Text>
                      <Text style={[styles.dateSlots, isSelected && styles.dateChipTextSelected]}>
                        {daySlots} turnos
                      </Text>
                    </Pressable>
                  );
                } catch {
                  return null;
                }
              })}
            </ScrollView>

            <Text style={[styles.sectionLabel, { marginTop: spacing.xl }]}>Horarios</Text>

            {/* Scarcity cue — only when ≤5 slots available for the selected day */}
            {slotsForDay.length > 0 && slotsForDay.length <= 5 && (
              <View style={styles.scarcityBadge}>
                <Text style={styles.scarcityText}>
                  ⏰ Solo {slotsForDay.length} {slotsForDay.length === 1 ? 'horario disponible' : 'horarios disponibles'} hoy
                </Text>
              </View>
            )}

            <View style={styles.timesGrid}>
              {slotsForDay.map((slot: AvailabilitySlotDTO, idx: number) => {
                const timeStr = typeof slot.time === 'string' ? slot.time.slice(0, 5) : '';
                const profName = slot.availableProfessionals?.[0]?.fullName;
                return (
                  <Card
                    key={`${slot.date}-${slot.time}-${idx}`}
                    onPress={() => goToConfirm(slot)}
                    style={styles.timeCard}
                  >
                    <Text style={styles.timeText}>{timeStr || String(slot.time)}</Text>
                    {profName && (
                      <Text style={styles.timeProf} numberOfLines={1}>{profName}</Text>
                    )}
                  </Card>
                );
              })}
            </View>
          </>
        )}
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
    paddingBottom: spacing.xxxl,
    flexGrow: 1,
  },
  centered: {
    flex: 1,
    justifyContent: 'center',
    alignItems: 'center',
  },
  loadingText: {
    ...typography.body,
    color: colors.textSecondary,
    marginTop: spacing.md,
  },
  backRow: {
    marginBottom: spacing.lg,
    minHeight: 44,
    justifyContent: 'center',
    alignSelf: 'flex-start',
    paddingVertical: spacing.sm,
    paddingRight: spacing.md,
  },
  backText: {
    ...typography.body,
    color: colors.primary,
  },
  title: {
    ...typography.h2,
    color: colors.text,
    marginBottom: spacing.xl,
  },
  emptyText: {
    ...typography.body,
    color: colors.textSecondary,
  },
  sectionLabel: {
    ...typography.label,
    color: colors.textSecondary,
    marginBottom: spacing.sm,
  },
  datesRow: {
    marginBottom: spacing.md,
  },
  dateChip: {
    paddingVertical: spacing.lg,
    paddingHorizontal: spacing.lg,
    marginRight: spacing.sm,
    borderRadius: 10,
    borderWidth: 1.5,
    borderColor: colors.border,
    minWidth: 80,
    minHeight: 48,
    alignItems: 'center',
  },
  dateChipSelected: {
    borderColor: colors.primary,
    backgroundColor: colors.primary + '15',
  },
  dateDayName: {
    ...typography.caption,
    color: colors.textSecondary,
  },
  dateChipTextSelected: {
    color: colors.primary,
  },
  dateDayNum: {
    ...typography.h3,
    color: colors.text,
    marginTop: spacing.xxs,
  },
  dateSlots: {
    ...typography.caption,
    color: colors.textTertiary,
    marginTop: spacing.xxs,
  },
  scarcityBadge: {
    flexDirection: 'row',
    alignSelf: 'flex-start',
    alignItems: 'center',
    backgroundColor: '#fffbeb',
    borderWidth: 1,
    borderColor: '#fcd34d',
    borderRadius: 999,
    paddingVertical: spacing.xs,
    paddingHorizontal: spacing.md,
    marginBottom: spacing.md,
  },
  scarcityText: {
    fontSize: 13,
    color: '#92400e',
    fontWeight: '600',
  },
  timesGrid: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.sm,
  },
  timeCard: {
    minWidth: '30%',
    minHeight: 48,
    padding: spacing.md,
    justifyContent: 'center',
    alignItems: 'center',
  },
  timeText: {
    ...typography.subtitle,
    color: colors.text,
    textAlign: 'center',
  },
  timeProf: {
    ...typography.caption,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
  },
});
