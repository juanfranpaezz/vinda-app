import React, { useState, useCallback, useEffect } from 'react';
import {
  View,
  Text,
  StyleSheet,
  FlatList,
  RefreshControl,
  Pressable,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { format } from 'date-fns';
import * as Haptics from 'expo-haptics';
import { clientAPI } from '../../../src/services/api/clientAPI';
import { Card, LoadingSpinner, EmptyState } from '../../../src/components/ui';
import { PersonalEventEditorModal } from '../../../src/components/client/PersonalEventEditorModal';
import { colors, typography, spacing } from '../../../src/theme';
import {
  formatAppointmentDate,
  formatAppointmentTime,
  isAgendaItemUpcoming,
} from '../../../src/utils/dateUtils';
import { useCalendarColors } from '../../../src/state/CalendarColorContext';
import { useAIScreenContext } from '../../../src/hooks/useAIScreenContext';
import {
  resolveAgendaRowAccent,
  resolveAppointmentCalendarColor,
  resolvePersonalCalendarColor,
  hexToRgba,
} from '../../../src/utils/calendarColorPrefs';
import type { ClientAgendaEventDTO } from '../../../src/types/api';

function agendaSortKey(e: ClientAgendaEventDTO): number {
  const st = e.startTime?.slice(0, 8) ?? '00:00:00';
  return new Date(`${e.date}T${st}`).getTime();
}

export default function ClientAppointmentsScreen() {
  useAIScreenContext({ screen: 'appointments', filter: 'upcoming' });
  const router = useRouter();
  const { settings: calendarColors, refresh: refreshCalendarColors } = useCalendarColors();
  const [events, setEvents] = useState<ClientAgendaEventDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [personalModalOpen, setPersonalModalOpen] = useState(false);
  const [personalModalMode, setPersonalModalMode] = useState<'create' | 'edit'>('create');
  const [personalEventId, setPersonalEventId] = useState<number | null>(null);

  const loadAgenda = useCallback(async () => {
    try {
      const from = new Date();
      from.setDate(from.getDate() - 30);
      const to = new Date();
      to.setMonth(to.getMonth() + 6);
      const res = await clientAPI.getClientAgenda(
        format(from, 'yyyy-MM-dd'),
        format(to, 'yyyy-MM-dd')
      );
      const list = [...(res.events ?? [])].sort((a, b) => agendaSortKey(a) - agendaSortKey(b));
      setEvents(list);
    } catch {
      setEvents([]);
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    loadAgenda();
  }, [loadAgenda]);

  const onRefresh = useCallback(() => {
    setRefreshing(true);
    Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Light);
    refreshCalendarColors()
      .catch(() => {})
      .finally(() => {
        loadAgenda();
      });
  }, [loadAgenda, refreshCalendarColors]);

  const upcoming = events.filter((e) => isAgendaItemUpcoming(e));
  const past = events.filter((e) => !isAgendaItemUpcoming(e));
  const list = [...upcoming, ...past];

  const openCreatePersonal = () => {
    setPersonalModalMode('create');
    setPersonalEventId(null);
    setPersonalModalOpen(true);
  };

  const openEditPersonal = (id: number) => {
    setPersonalModalMode('edit');
    setPersonalEventId(id);
    setPersonalModalOpen(true);
  };

  const renderItem = ({ item }: { item: ClientAgendaEventDTO }) => {
    const isPersonal = item.type === 'CUSTOM_EVENT';
    const flex = item.priority === 'FLEXIBLE';
    const accent = resolveAgendaRowAccent(item, calendarColors);
    const apptBase = resolveAppointmentCalendarColor(item, calendarColors);
    const classTint = calendarColors.unifyBusiness ? apptBase : calendarColors.fixedClass;
    const memberTint = calendarColors.unifyBusiness ? apptBase : calendarColors.membership;
    const personalTint = resolvePersonalCalendarColor(item.priority, calendarColors);
    return (
      <Card
        onPress={() => {
          if (isPersonal) {
            openEditPersonal(item.id);
          } else {
            router.push(`/(client)/(appointments)/${item.id}`);
          }
        }}
        style={[styles.card, { borderLeftWidth: 4, borderLeftColor: accent }]}
        testID="appointments-item"
      >
        <View style={styles.cardRow}>
          <View style={styles.cardMain}>
            <View style={styles.badgeRow}>
              {isPersonal ? (
                <Text
                  style={[
                    styles.typeBadge,
                    { backgroundColor: hexToRgba(personalTint, 0.22), color: colors.text },
                  ]}
                >
                  {flex ? 'Personal' : 'Personal'}
                </Text>
              ) : (
                <View style={styles.apptBadges}>
                  <Text
                    style={[
                      styles.typeBadge,
                      { backgroundColor: hexToRgba(apptBase, 0.22), color: colors.text },
                    ]}
                  >
                    Turno
                  </Text>
                  {item.fixedClassEnrollmentId != null && (
                    <Text
                      style={[
                        styles.typeBadge,
                        { backgroundColor: hexToRgba(classTint, 0.22), color: colors.text },
                      ]}
                    >
                      Clase
                    </Text>
                  )}
                  {item.creditTransactionId != null && (
                    <Text
                      style={[
                        styles.typeBadge,
                        { backgroundColor: hexToRgba(memberTint, 0.22), color: colors.text },
                      ]}
                    >
                      Membresía
                    </Text>
                  )}
                </View>
              )}
            </View>
            <Text style={styles.serviceName}>{item.title || 'Evento'}</Text>
            {!isPersonal && item.companyName && (
              <Text style={styles.meta} numberOfLines={1}>
                {item.companyName}
              </Text>
            )}
            {isPersonal && item.location ? (
              <Text style={styles.meta} numberOfLines={1}>
                📍 {item.location}
              </Text>
            ) : null}
            <Text style={styles.dateTime}>
              {formatAppointmentDate(item.date, item.startTime)}{' '}
              {formatAppointmentTime(item.startTime, item.endTime)}
            </Text>
          </View>
          <Text style={styles.arrow}>→</Text>
        </View>
      </Card>
    );
  };

  if (loading) {
    return <LoadingSpinner fullScreen message="Cargando agenda…" />;
  }

  return (
    <SafeAreaView style={styles.safe} testID="appointments-screen">
      <View style={styles.header}>
        <Text style={styles.title}>Mi agenda</Text>
        <Pressable
          onPress={openCreatePersonal}
          style={styles.addBtn}
          accessibilityRole="button"
          accessibilityLabel="Agregar evento personal"
          testID="appointments-add-personal-event"
        >
          <Text style={styles.addBtnText}>+ Evento</Text>
        </Pressable>
      </View>
      {list.length === 0 ? (
        <EmptyState
          icon="calendar-outline"
          title="Sin eventos"
          message="Agregá un evento personal o reservá un turno desde Buscar"
          actionLabel="Evento personal"
          onAction={openCreatePersonal}
          testID="appointments-empty-state"
        />
      ) : (
        <FlatList
          data={list}
          renderItem={renderItem}
          keyExtractor={(item) => `${item.type}-${item.id}-${item.date}`}
          contentContainerStyle={styles.list}
          testID="appointments-list"
          refreshControl={
            <RefreshControl
              refreshing={refreshing}
              onRefresh={onRefresh}
              colors={[colors.primary]}
            />
          }
        />
      )}

      <PersonalEventEditorModal
        visible={personalModalOpen}
        mode={personalModalMode}
        eventId={personalEventId}
        defaultDate={format(new Date(), 'yyyy-MM-dd')}
        onClose={() => setPersonalModalOpen(false)}
        onSaved={loadAgenda}
      />
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: {
    flex: 1,
    backgroundColor: colors.background,
  },
  header: {
    paddingHorizontal: spacing.xl,
    paddingTop: spacing.xl,
    paddingBottom: spacing.lg,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.md,
  },
  title: {
    ...typography.h2,
    color: colors.text,
    flex: 1,
  },
  addBtn: {
    backgroundColor: colors.primary,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    borderRadius: 8,
  },
  addBtnText: {
    color: colors.textInverse,
    fontWeight: '700',
    fontSize: 14,
  },
  list: {
    padding: spacing.xl,
    paddingTop: 0,
  },
  card: {
    marginBottom: spacing.md,
  },
  cardRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  cardMain: {
    flex: 1,
  },
  badgeRow: {
    marginBottom: spacing.xxs,
  },
  apptBadges: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.xs,
    alignItems: 'center',
  },
  typeBadge: {
    ...typography.caption,
    fontWeight: '700',
    alignSelf: 'flex-start',
    paddingHorizontal: spacing.sm,
    paddingVertical: 2,
    borderRadius: 6,
    overflow: 'hidden',
  },
  serviceName: {
    ...typography.subtitle,
    color: colors.text,
  },
  meta: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
  },
  dateTime: {
    ...typography.caption,
    color: colors.text,
    marginTop: spacing.xs,
  },
  arrow: {
    ...typography.body,
    color: colors.textTertiary,
    marginLeft: spacing.sm,
  },
});
