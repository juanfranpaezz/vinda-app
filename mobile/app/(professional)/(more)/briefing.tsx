// R-MOBILE-M1: This screen was missing — navigating to /(professional)/(more)/briefing
// landed on Expo 404. Created to consume professionalAPI.getTodayBriefing()
// which already existed in the API layer (was just unreachable without this file).
import React, { useCallback, useEffect, useState } from 'react';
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
import { format, parse } from 'date-fns';
import { es } from 'date-fns/locale/es';
import { useAuth } from '../../../src/state/AuthContext';
import { professionalAPI } from '../../../src/services/api/professionalAPI';
import { Card, LoadingSpinner, EmptyState } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';
import type { TodayBriefingDTO, BriefingAppointmentDTO } from '../../../src/types/api';

function formatTime(timeStr: string): string {
  if (!timeStr) return '';
  return timeStr.slice(0, 5);
}

function formatStatusLabel(status: string): string {
  const map: Record<string, string> = {
    CONFIRMED: 'Confirmado',
    PENDING: 'Pendiente',
    COMPLETED: 'Completado',
    CANCELLED: 'Cancelado',
    NO_SHOW: 'No se presentó',
    PENDING_APPROVAL: 'Por aprobar',
  };
  return map[status] ?? status;
}

function statusColor(status: string): string {
  if (status === 'CONFIRMED') return colors.success;
  if (status === 'COMPLETED') return colors.primary;
  if (status === 'CANCELLED' || status === 'NO_SHOW') return colors.error;
  return colors.textSecondary;
}

interface AppointmentCardProps {
  appt: BriefingAppointmentDTO;
}

function AppointmentCard({ appt }: AppointmentCardProps) {
  return (
    <Card style={styles.apptCard}>
      <View style={styles.apptHeader}>
        <View style={styles.apptTime}>
          <Ionicons name="time-outline" size={14} color={colors.textSecondary} />
          <Text style={styles.apptTimeText}>
            {formatTime(appt.startTime)} – {formatTime(appt.endTime)}
          </Text>
        </View>
        <View style={[styles.statusBadge, { borderColor: statusColor(appt.status) }]}>
          <Text style={[styles.statusText, { color: statusColor(appt.status) }]}>
            {formatStatusLabel(appt.status)}
          </Text>
        </View>
      </View>

      <Text style={styles.clientName}>{appt.clientName}</Text>
      <Text style={styles.serviceName}>{appt.serviceName}</Text>

      {appt.roomName ? (
        <View style={styles.metaRow}>
          <Ionicons name="location-outline" size={13} color={colors.textTertiary} />
          <Text style={styles.metaText}>{appt.roomName}</Text>
        </View>
      ) : null}

      {appt.visitCount > 0 ? (
        <View style={styles.metaRow}>
          <Ionicons name="repeat-outline" size={13} color={colors.textTertiary} />
          <Text style={styles.metaText}>
            {appt.visitCount === 1 ? 'Primera visita' : `${appt.visitCount} visitas`}
            {appt.daysSinceLastVisit != null
              ? ` · hace ${appt.daysSinceLastVisit} días`
              : ''}
          </Text>
        </View>
      ) : null}

      {appt.lastNote ? (
        <View style={styles.noteRow}>
          <Ionicons name="document-text-outline" size={13} color={colors.textTertiary} />
          <Text style={styles.noteText} numberOfLines={2}>
            {appt.lastNote}
          </Text>
        </View>
      ) : null}
    </Card>
  );
}

export default function BriefingScreen() {
  const { currentCompany } = useAuth();
  const router = useRouter();
  const [briefing, setBriefing] = useState<TodayBriefingDTO | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [refreshing, setRefreshing] = useState(false);

  const companyId = currentCompany?.companyId;

  const loadBriefing = useCallback(async (isRefresh = false) => {
    if (!companyId) {
      setError('No se encontró empresa asociada.');
      setLoading(false);
      return;
    }
    if (isRefresh) setRefreshing(true);
    else setLoading(true);
    setError(null);
    try {
      const data = await professionalAPI.getTodayBriefing(companyId);
      setBriefing(data);
    } catch {
      setError('No se pudo cargar el briefing. Verificá tu conexión.');
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, [companyId]);

  useEffect(() => {
    loadBriefing();
  }, [loadBriefing]);

  const formattedDate = briefing?.date
    ? format(parse(briefing.date, 'yyyy-MM-dd', new Date()), "EEEE d 'de' MMMM", { locale: es })
    : format(new Date(), "EEEE d 'de' MMMM", { locale: es });

  return (
    <SafeAreaView style={styles.safe}>
      {/* Header */}
      <View style={styles.topBar}>
        <Pressable
          onPress={() => router.back()}
          style={styles.backBtn}
          accessibilityRole="button"
          accessibilityLabel="Volver"
          hitSlop={8}
        >
          <Ionicons name="chevron-back" size={24} color={colors.text} />
        </Pressable>
        <Text style={styles.screenTitle}>Briefing del día</Text>
        <View style={styles.backBtn} />
      </View>

      {loading ? (
        <View style={styles.centered}>
          <LoadingSpinner />
        </View>
      ) : error ? (
        <View style={styles.centered}>
          <EmptyState
            icon="cloud-offline-outline"
            title="Error al cargar"
            message={error}
            actionLabel="Reintentar"
            onAction={() => loadBriefing()}
          />
        </View>
      ) : briefing ? (
        <ScrollView
          contentContainerStyle={styles.scroll}
          refreshControl={
            <RefreshControl
              refreshing={refreshing}
              onRefresh={() => loadBriefing(true)}
              tintColor={colors.primary}
            />
          }
        >
          {/* Date */}
          <Text style={styles.dateLabel}>{formattedDate}</Text>

          {/* Summary row */}
          <View style={styles.summaryRow}>
            <View style={styles.summaryItem}>
              <Text style={styles.summaryNumber}>{briefing.totalAppointments}</Text>
              <Text style={styles.summaryLabel}>Total</Text>
            </View>
            <View style={styles.summaryDivider} />
            <View style={styles.summaryItem}>
              <Text style={styles.summaryNumber}>{briefing.completedCount}</Text>
              <Text style={styles.summaryLabel}>Completados</Text>
            </View>
            <View style={styles.summaryDivider} />
            <View style={styles.summaryItem}>
              <Text style={styles.summaryNumber}>
                {briefing.totalAppointments - briefing.completedCount}
              </Text>
              <Text style={styles.summaryLabel}>Pendientes</Text>
            </View>
          </View>

          {/* Next appointment highlight */}
          {briefing.nextAppointment ? (
            <View style={styles.section}>
              <Text style={styles.sectionTitle}>Próximo turno</Text>
              <AppointmentCard appt={briefing.nextAppointment} />
            </View>
          ) : null}

          {/* Upcoming appointments */}
          {briefing.upcomingAppointments.length > 0 ? (
            <View style={styles.section}>
              <Text style={styles.sectionTitle}>Próximos</Text>
              {briefing.upcomingAppointments.map((appt) => (
                <AppointmentCard key={appt.appointmentId} appt={appt} />
              ))}
            </View>
          ) : null}

          {/* Completed appointments */}
          {briefing.completedAppointments.length > 0 ? (
            <View style={styles.section}>
              <Text style={styles.sectionTitle}>Completados hoy</Text>
              {briefing.completedAppointments.map((appt) => (
                <AppointmentCard key={appt.appointmentId} appt={appt} />
              ))}
            </View>
          ) : null}

          {/* Empty state */}
          {briefing.totalAppointments === 0 ? (
            <EmptyState
              icon="calendar-outline"
              title="Sin turnos hoy"
              message="No tenés turnos programados para hoy."
            />
          ) : null}
        </ScrollView>
      ) : null}
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: {
    flex: 1,
    backgroundColor: colors.background,
  },
  topBar: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    borderBottomWidth: 1,
    borderBottomColor: colors.borderLight,
  },
  backBtn: {
    width: 40,
    height: 44,
    justifyContent: 'center',
    alignItems: 'flex-start',
  },
  screenTitle: {
    ...typography.subtitle,
    color: colors.text,
  },
  centered: {
    flex: 1,
    justifyContent: 'center',
    alignItems: 'center',
    padding: spacing.xl,
  },
  scroll: {
    padding: spacing.lg,
    paddingBottom: 40,
  },
  dateLabel: {
    ...typography.h3,
    color: colors.text,
    textTransform: 'capitalize',
    marginBottom: spacing.md,
  },
  summaryRow: {
    flexDirection: 'row',
    backgroundColor: colors.surface,
    borderRadius: 12,
    borderWidth: 1,
    borderColor: colors.borderLight,
    marginBottom: spacing.lg,
    overflow: 'hidden',
  },
  summaryItem: {
    flex: 1,
    alignItems: 'center',
    paddingVertical: spacing.md,
  },
  summaryDivider: {
    width: 1,
    backgroundColor: colors.borderLight,
    marginVertical: spacing.sm,
  },
  summaryNumber: {
    ...typography.h2,
    color: colors.primary,
  },
  summaryLabel: {
    ...typography.caption,
    color: colors.textSecondary,
    marginTop: 2,
  },
  section: {
    marginBottom: spacing.lg,
  },
  sectionTitle: {
    ...typography.subtitle,
    color: colors.textSecondary,
    marginBottom: spacing.sm,
  },
  apptCard: {
    marginBottom: spacing.sm,
    padding: spacing.md,
  },
  apptHeader: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginBottom: spacing.xs,
  },
  apptTime: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 4,
  },
  apptTimeText: {
    ...typography.bodySmall,
    color: colors.textSecondary,
  },
  statusBadge: {
    borderWidth: 1,
    borderRadius: 4,
    paddingHorizontal: 6,
    paddingVertical: 2,
  },
  statusText: {
    ...typography.caption,
    fontWeight: '600',
  },
  clientName: {
    ...typography.subtitle,
    color: colors.text,
    marginBottom: 2,
  },
  serviceName: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginBottom: spacing.xs,
  },
  metaRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 4,
    marginTop: 2,
  },
  metaText: {
    ...typography.caption,
    color: colors.textTertiary,
  },
  noteRow: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    gap: 4,
    marginTop: spacing.xs,
    backgroundColor: colors.backgroundSecondary,
    borderRadius: 6,
    padding: spacing.xs,
  },
  noteText: {
    ...typography.caption,
    color: colors.textSecondary,
    flex: 1,
  },
});
