import React, { useEffect } from 'react';
import { View, Text, StyleSheet, ScrollView, Linking } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import * as Haptics from 'expo-haptics';
import { Button } from '../../../src/components/ui';
import { colors, typography, spacing, borderRadius } from '../../../src/theme';

function formatDateHuman(dateStr: string): string {
  try {
    const date = new Date(dateStr + 'T12:00:00');
    return date.toLocaleDateString('es-AR', {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
    });
  } catch {
    return dateStr;
  }
}

export default function BookingSuccessScreen() {
  const params = useLocalSearchParams<{
    serviceName?: string;
    branchName?: string;
    date?: string;
    time?: string;
    professionalName?: string;
  }>();
  const router = useRouter();

  const serviceName = params.serviceName ?? 'Servicio';
  const branchName = params.branchName ?? '';
  const date = params.date ?? '';
  const time = params.time?.slice(0, 5) ?? '';
  const professionalName = params.professionalName;

  useEffect(() => {
    Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success);
  }, []);

  const handleWhatsApp = () => {
    const dateHuman = formatDateHuman(date);
    const text = encodeURIComponent(
      `¡Reservé un turno en VINDA!\n` +
      `Servicio: ${serviceName}\n` +
      (branchName ? `Lugar: ${branchName}\n` : '') +
      (professionalName ? `Profesional: ${professionalName}\n` : '') +
      `Fecha: ${dateHuman}\n` +
      `Hora: ${time}`
    );
    Linking.openURL(`whatsapp://send?text=${text}`).catch(() => {
      // WhatsApp not installed — silently ignore
    });
  };

  const handleViewAppointments = () => {
    router.replace('/(client)/(appointments)');
  };

  const handleBookAnother = () => {
    router.replace('/(client)/(search)');
  };

  return (
    <SafeAreaView style={styles.safe}>
      <ScrollView contentContainerStyle={styles.scroll} bounces={false}>
        <View style={styles.iconWrapper}>
          <Ionicons name="checkmark-circle" size={80} color={colors.success} />
        </View>

        <Text style={styles.heading}>¡Turno confirmado!</Text>
        <Text style={styles.subheading}>Tu reserva fue procesada exitosamente</Text>

        <View style={styles.summaryCard}>
          <SummaryRow label="Servicio" value={serviceName} icon="cut-outline" />
          {branchName ? (
            <SummaryRow label="Lugar" value={branchName} icon="location-outline" />
          ) : null}
          {professionalName ? (
            <SummaryRow label="Profesional" value={professionalName} icon="person-outline" />
          ) : null}
          {date ? (
            <SummaryRow label="Fecha" value={formatDateHuman(date)} icon="calendar-outline" />
          ) : null}
          {time ? (
            <SummaryRow label="Hora" value={time} icon="time-outline" isLast />
          ) : null}
        </View>

        <View style={styles.actions}>
          <Button
            title="Compartir por WhatsApp"
            onPress={handleWhatsApp}
            variant="outline"
            fullWidth
            style={styles.whatsappButton}
          />
          <Button
            title="Ver mis turnos"
            onPress={handleViewAppointments}
            variant="primary"
            fullWidth
            style={styles.primaryButton}
          />
          <Button
            title="Reservar otro turno"
            onPress={handleBookAnother}
            variant="ghost"
            fullWidth
          />
        </View>
      </ScrollView>
    </SafeAreaView>
  );
}

interface SummaryRowProps {
  label: string;
  value: string;
  icon: React.ComponentProps<typeof Ionicons>['name'];
  isLast?: boolean;
}

function SummaryRow({ label, value, icon, isLast = false }: SummaryRowProps) {
  return (
    <View style={[summaryStyles.row, isLast && summaryStyles.rowLast]}>
      <View style={summaryStyles.iconWrap}>
        <Ionicons name={icon} size={18} color={colors.primary} />
      </View>
      <View style={summaryStyles.content}>
        <Text style={summaryStyles.label}>{label}</Text>
        <Text style={summaryStyles.value}>{value}</Text>
      </View>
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
    alignItems: 'center',
    paddingTop: spacing.xxl,
    paddingBottom: spacing.xxxl,
  },
  iconWrapper: {
    marginBottom: spacing.xl,
  },
  heading: {
    ...typography.h1,
    color: colors.text,
    textAlign: 'center',
    marginBottom: spacing.sm,
  },
  subheading: {
    ...typography.body,
    color: colors.textSecondary,
    textAlign: 'center',
    marginBottom: spacing.xxl,
  },
  summaryCard: {
    width: '100%',
    backgroundColor: colors.backgroundSecondary,
    borderRadius: borderRadius.lg,
    padding: spacing.lg,
    marginBottom: spacing.xxl,
  },
  actions: {
    width: '100%',
    gap: spacing.md,
  },
  whatsappButton: {
    minHeight: 48,
  },
  primaryButton: {
    minHeight: 52,
  },
});

const summaryStyles = StyleSheet.create({
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingVertical: spacing.md,
    borderBottomWidth: 1,
    borderBottomColor: colors.borderLight,
  },
  rowLast: {
    borderBottomWidth: 0,
  },
  iconWrap: {
    width: 36,
    height: 36,
    borderRadius: 18,
    backgroundColor: colors.primary + '15',
    alignItems: 'center',
    justifyContent: 'center',
    marginRight: spacing.md,
  },
  content: {
    flex: 1,
  },
  label: {
    ...typography.caption,
    color: colors.textSecondary,
    marginBottom: spacing.xxs,
  },
  value: {
    ...typography.subtitle,
    color: colors.text,
  },
});
