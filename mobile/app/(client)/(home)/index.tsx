import React, { useState, useCallback, useEffect } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  RefreshControl,
  Pressable,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { useAuth } from '../../../src/state/AuthContext';
import { clientAPI } from '../../../src/services/api/clientAPI';
import { useNotificationBadgeContext } from '../../../src/state/NotificationBadgeContext';
import { Card, LoadingSpinner, EmptyState } from '../../../src/components/ui';
import { PhoneBanner } from '../../../src/components/auth/PhoneBanner';
import { usePhoneBanner } from '../../../src/hooks/usePhoneBanner';
import { colors, typography, spacing } from '../../../src/theme';
import * as Haptics from 'expo-haptics';
import { useAIScreenContext } from '../../../src/hooks/useAIScreenContext';
import { toISO, formatAppointmentDate, formatAppointmentTime, isUpcoming } from '../../../src/utils/dateUtils';
import type { AppointmentDTO } from '../../../src/types/api';

export default function ClientHomeScreen() {
  useAIScreenContext({ screen: 'home', greeting: true });
  const { user } = useAuth();
  const router = useRouter();
  const { showBanner: showPhoneBanner, dismiss: dismissPhoneBanner, savePhone } = usePhoneBanner();
  const [appointments, setAppointments] = useState<AppointmentDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);

  // Unread count is managed by NotificationBadgeContext (shared with tab badge)
  const { unreadCount, refreshBadge } = useNotificationBadgeContext();

  const loadAppointments = useCallback(async () => {
    try {
      const from = new Date();
      from.setDate(from.getDate() - 1);
      const to = new Date();
      to.setMonth(to.getMonth() + 6);
      const res = await clientAPI.getAppointments({
        from: toISO(from),
        to: toISO(to),
        page: 0,
        size: 7,
      });
      setAppointments(res.content ?? []);
    } catch {
      setAppointments([]);
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    loadAppointments();
  }, [loadAppointments]);

  const onRefresh = useCallback(() => {
    setRefreshing(true);
    Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Light);
    loadAppointments();
    refreshBadge();
  }, [loadAppointments, refreshBadge]);

  const upcoming = appointments.filter((a) => isUpcoming(a));
  const nextAppointment = upcoming[0] ?? null;
  const moreUpcoming = upcoming.slice(1, 6);

  const goToSearch = useCallback(() => {
    router.push('/(client)/(search)');
  }, [router]);

  const goToAppointmentDetail = useCallback(
    (id: number) => {
      router.push(`/(client)/(appointments)/${id}`);
    },
    [router]
  );

  if (loading) {
    return <LoadingSpinner fullScreen message="Cargando turnos..." />;
  }

  return (
    <SafeAreaView style={styles.safe} testID="home-screen">
      <ScrollView
        contentContainerStyle={styles.scroll}
        refreshControl={
          <RefreshControl refreshing={refreshing} onRefresh={onRefresh} colors={[colors.primary]} />
        }
        testID="home-appointments-list"
      >
        {showPhoneBanner && (
          <PhoneBanner onSave={savePhone} onDismiss={dismissPhoneBanner} />
        )}

        <View style={styles.headerRow}>
          <View style={styles.greeting} testID="home-greeting-text">
            <Text style={styles.hello}>Hola,</Text>
            <Text style={styles.name}>{user?.firstName}</Text>
          </View>
          <Pressable
            onPress={() => router.push('/(client)/(home)/notifications')}
            style={styles.bellBtn}
            testID="home-notifications-button"
          >
            <Ionicons name="notifications-outline" size={24} color={colors.text} />
            {unreadCount > 0 && (
              <View style={styles.badge}>
                <Text style={styles.badgeText}>
                  {unreadCount > 99 ? '99+' : unreadCount}
                </Text>
              </View>
            )}
          </Pressable>
        </View>

        {nextAppointment ? (
          <Card
            onPress={() => goToAppointmentDetail(nextAppointment.id)}
            style={styles.card}
            elevated
            testID="home-appointment-item"
          >
            <Text style={styles.cardLabel}>Próximo turno</Text>
            <Text style={styles.cardTitle}>{nextAppointment.serviceName || 'Turno'}</Text>
            <Text style={styles.cardSubtitle}>
              {nextAppointment.professionalName} · {nextAppointment.companyName}
            </Text>
            <Text style={styles.cardTime}>
              {formatAppointmentDate(nextAppointment.date, nextAppointment.startTime)} ·{' '}
              {formatAppointmentTime(nextAppointment.startTime, nextAppointment.endTime)}
            </Text>
            <Text style={styles.cardAction}>Ver detalle →</Text>
          </Card>
        ) : (
          <EmptyState
            icon="calendar-outline"
            title="No tenés turnos próximos"
            message="Reservá tu turno con profesionales y empresas"
            actionLabel="Sacar turno"
            onAction={goToSearch}
          />
        )}

        {moreUpcoming.length > 0 && (
          <View style={styles.section}>
            <Text style={styles.sectionTitle}>Más turnos</Text>
            {moreUpcoming.map((apt) => (
              <Card
                key={apt.id}
                onPress={() => goToAppointmentDetail(apt.id)}
                style={styles.smallCard}
              >
                <View style={styles.smallCardRow}>
                  <View style={styles.smallCardMain}>
                    <Text style={styles.smallCardService}>{apt.serviceName || 'Turno'}</Text>
                    <Text style={styles.smallCardMeta}>
                      {apt.professionalName} · {formatAppointmentDate(apt.date)} {formatAppointmentTime(apt.startTime)}
                    </Text>
                  </View>
                  <Text style={styles.smallCardArrow}>→</Text>
                </View>
              </Card>
            ))}
          </View>
        )}

        {appointments.length > 0 && (
          <Pressable onPress={goToSearch} style={styles.quickAction}>
            <Text style={styles.quickActionText}>Sacar otro turno</Text>
          </Pressable>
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
  },
  headerRow: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    justifyContent: 'space-between',
    marginBottom: spacing.xl,
  },
  greeting: {
    flex: 1,
  },
  bellBtn: {
    padding: spacing.sm,
    minWidth: 44,
    minHeight: 44,
    alignItems: 'center',
    justifyContent: 'center',
    position: 'relative',
  },
  badge: {
    position: 'absolute',
    top: 0,
    right: 0,
    minWidth: 18,
    height: 18,
    borderRadius: 9,
    backgroundColor: colors.error,
    alignItems: 'center',
    justifyContent: 'center',
    paddingHorizontal: 4,
  },
  badgeText: {
    ...typography.caption,
    color: colors.textInverse,
    fontSize: 10,
    fontWeight: '700',
  },
  hello: {
    ...typography.body,
    color: colors.textSecondary,
  },
  name: {
    ...typography.h1,
    color: colors.text,
  },
  card: {
    marginBottom: spacing.lg,
  },
  cardLabel: {
    ...typography.caption,
    color: colors.primary,
    marginBottom: spacing.xs,
    textTransform: 'uppercase',
  },
  cardTitle: {
    ...typography.h3,
    color: colors.text,
    marginBottom: spacing.xs,
  },
  cardSubtitle: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginBottom: spacing.xs,
  },
  cardTime: {
    ...typography.bodySmall,
    color: colors.text,
    marginBottom: spacing.sm,
  },
  cardAction: {
    ...typography.buttonSmall,
    color: colors.primary,
  },
  section: {
    marginTop: spacing.lg,
  },
  sectionTitle: {
    ...typography.subtitle,
    color: colors.text,
    marginBottom: spacing.md,
  },
  smallCard: {
    marginBottom: spacing.sm,
  },
  smallCardRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  smallCardMain: {
    flex: 1,
  },
  smallCardService: {
    ...typography.body,
    color: colors.text,
  },
  smallCardMeta: {
    ...typography.caption,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
  },
  smallCardArrow: {
    ...typography.body,
    color: colors.textTertiary,
    marginLeft: spacing.md,
  },
  quickAction: {
    marginTop: spacing.xl,
    paddingVertical: spacing.md,
    alignItems: 'center',
  },
  quickActionText: {
    ...typography.button,
    color: colors.primary,
  },
});
