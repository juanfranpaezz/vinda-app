import React, { useState, useCallback, useEffect, useMemo } from 'react';
import { View, Text, StyleSheet, FlatList, RefreshControl, ListRenderItem, TouchableOpacity, Linking } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { format } from 'date-fns';
import { es } from 'date-fns/locale/es';
import { useAuth } from '../../../src/state/AuthContext';
import { professionalAPI } from '../../../src/services/api/professionalAPI';
import { Card, EmptyState, LoadingSpinner } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';
import type { AppointmentDTO } from '../../../src/types/api';
import { APPOINTMENT_STATUS_LABELS } from '../../../src/utils/constants';

const statusLabel = APPOINTMENT_STATUS_LABELS;

export default function ProfessionalAgendaScreen() {
  const router = useRouter();
  const { user } = useAuth();
  const [appointments, setAppointments] = useState<AppointmentDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);

  const loadToday = useCallback(async () => {
    const today = format(new Date(), 'yyyy-MM-dd');
    try {
      const res = await professionalAPI.getAppointments({
        startDate: today,
        endDate: today,
        page: 0,
        size: 100,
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
    loadToday();
  }, [loadToday]);

  const onRefresh = useCallback(() => {
    setRefreshing(true);
    loadToday();
  }, [loadToday]);

  const sortedAppointments = useMemo(
    () =>
      [...appointments].sort((a, b) =>
        ((a.startTime ?? '') as string).localeCompare((b.startTime ?? '') as string)
      ),
    [appointments]
  );

  const confirmed = appointments.filter((a) => a.status === 'CONFIRMED').length;
  const pending = appointments.filter(
    (a) => a.status === 'PENDING' || a.status === 'PENDING_APPROVAL'
  ).length;
  const todayLabel = format(new Date(), "EEEE d 'de' MMMM", { locale: es });

  const openPhone = useCallback((phone: string) => {
    const cleaned = phone.replace(/[^+\d]/g, '');
    Linking.openURL(`tel:${cleaned}`).catch(() => {});
  }, []);

  const openWhatsApp = useCallback((phone: string) => {
    const cleaned = phone.replace(/[^+\d]/g, '');
    // Remove leading + for wa.me format
    const waNumber = cleaned.startsWith('+') ? cleaned.slice(1) : cleaned;
    Linking.openURL(`https://wa.me/${waNumber}`).catch(() => {});
  }, []);

  const renderItem: ListRenderItem<AppointmentDTO> = useCallback(
    ({ item: apt }) => (
      <Card
        style={styles.aptCard}
        onPress={() => router.push(`/(professional)/(agenda)/${apt.id}`)}
      >
        <View style={styles.aptRow}>
          <Text style={styles.aptTime}>
            {(apt.startTime as string)?.slice(0, 5) ?? ''}
            {(apt.endTime as string) && ` - ${(apt.endTime as string).slice(0, 5)}`}
          </Text>
          <Text style={[styles.aptStatus, apt.status === 'CANCELLED' && styles.aptStatusCancelled]}>
            {statusLabel[apt.status] ?? apt.status}
          </Text>
        </View>
        <Text style={styles.aptService}>{apt.serviceName ?? 'Turno'}</Text>
        <View style={styles.aptClientRow}>
          <Text style={[styles.aptClient, { flex: 1 }]}>
            {(apt.clientNames && apt.clientNames[0]) ?? apt.clientName ?? '—'}
          </Text>
          {apt.clientPhone ? (
            <View style={styles.contactButtons}>
              <TouchableOpacity
                style={styles.contactBtn}
                onPress={() => openPhone(apt.clientPhone!)}
                hitSlop={{ top: 8, bottom: 8, left: 8, right: 8 }}
                accessibilityLabel={`Llamar a ${(apt.clientNames && apt.clientNames[0]) ?? apt.clientName ?? 'cliente'}`}
                accessibilityRole="button"
              >
                <Ionicons name="call-outline" size={18} color={colors.primary} />
              </TouchableOpacity>
              <TouchableOpacity
                style={[styles.contactBtn, styles.waBtn]}
                onPress={() => openWhatsApp(apt.clientPhone!)}
                hitSlop={{ top: 8, bottom: 8, left: 8, right: 8 }}
                accessibilityLabel={`Enviar WhatsApp a ${(apt.clientNames && apt.clientNames[0]) ?? apt.clientName ?? 'cliente'}`}
                accessibilityRole="button"
              >
                <Ionicons name="logo-whatsapp" size={18} color="#25D366" />
              </TouchableOpacity>
            </View>
          ) : null}
        </View>
      </Card>
    ),
    [router, openPhone, openWhatsApp]
  );

  const listHeader = (
    <>
      <View style={styles.header}>
        <Text style={styles.greeting}>Hola, {user?.firstName}</Text>
        <Text style={styles.title}>Tu agenda de hoy</Text>
        <Text style={styles.dateLabel}>{todayLabel}</Text>
      </View>

      <Card style={styles.summaryCard}>
        <Text style={styles.summaryTitle}>Resumen del día</Text>
        <View style={styles.summaryRow}>
          <SummaryItem label="Turnos" value={String(appointments.length)} />
          <SummaryItem label="Confirmados" value={String(confirmed)} />
          <SummaryItem label="Pendientes" value={String(pending)} />
        </View>
      </Card>
    </>
  );

  if (loading) {
    return <LoadingSpinner fullScreen message="Cargando agenda..." />;
  }

  return (
    <SafeAreaView style={styles.safe}>
      <FlatList
        data={sortedAppointments}
        keyExtractor={(item) => String(item.id)}
        renderItem={renderItem}
        ListHeaderComponent={listHeader}
        ListEmptyComponent={
          <EmptyState
            icon="calendar-outline"
            title="Sin turnos hoy"
            message="No tenés turnos programados para hoy"
          />
        }
        contentContainerStyle={styles.scroll}
        refreshControl={
          <RefreshControl refreshing={refreshing} onRefresh={onRefresh} colors={[colors.primary]} />
        }
        ItemSeparatorComponent={() => <View style={styles.separator} />}
      />
    </SafeAreaView>
  );
}

function SummaryItem({ label, value }: { label: string; value: string }) {
  return (
    <View style={summaryStyles.item}>
      <Text style={summaryStyles.value}>{value}</Text>
      <Text style={summaryStyles.label}>{label}</Text>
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
  },
  header: {
    marginBottom: spacing.xl,
  },
  greeting: {
    ...typography.bodySmall,
    color: colors.textSecondary,
  },
  title: {
    ...typography.h2,
    color: colors.text,
  },
  dateLabel: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
  },
  summaryCard: {
    marginBottom: spacing.xl,
  },
  summaryTitle: {
    ...typography.subtitle,
    color: colors.text,
    marginBottom: spacing.md,
  },
  summaryRow: {
    flexDirection: 'row',
    justifyContent: 'space-around',
  },
  separator: {
    height: spacing.md,
  },
  aptCard: {
    marginBottom: spacing.sm,
  },
  aptRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginBottom: spacing.xs,
  },
  aptTime: {
    ...typography.subtitle,
    color: colors.primary,
  },
  aptStatus: {
    ...typography.caption,
    color: colors.textSecondary,
  },
  aptStatusCancelled: {
    color: colors.error,
  },
  aptService: {
    ...typography.body,
    color: colors.text,
  },
  aptClient: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
  },
  aptClientRow: {
    flexDirection: 'row',
    alignItems: 'center',
    marginTop: spacing.xxs,
  },
  contactButtons: {
    flexDirection: 'row',
    gap: spacing.sm,
  },
  contactBtn: {
    width: 34,
    height: 34,
    borderRadius: 17,
    backgroundColor: colors.background,
    borderWidth: 1,
    borderColor: colors.border ?? '#e5e5e5',
    justifyContent: 'center',
    alignItems: 'center',
  },
  waBtn: {
    borderColor: '#25D366',
    backgroundColor: '#f0fdf4',
  },
});

const summaryStyles = StyleSheet.create({
  item: {
    alignItems: 'center',
  },
  value: {
    ...typography.h2,
    color: colors.primary,
  },
  label: {
    ...typography.caption,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
  },
});
