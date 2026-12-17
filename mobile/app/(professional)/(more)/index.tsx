import React, { useEffect, useState } from 'react';
import { View, Text, StyleSheet, ScrollView } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { useAuth } from '../../../src/state/AuthContext';
import { Button, Card } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';
import { publicAPI } from '../../../src/services/api/publicAPI';
import { professionalAPI } from '../../../src/services/api/professionalAPI';
import type { ProfessionalRatingSummaryDTO } from '../../../src/types/api';

export default function ProfessionalMoreScreen() {
  const { user, logout, isClient, switchRole } = useAuth();
  const router = useRouter();
  const [ratingSummary, setRatingSummary] = useState<ProfessionalRatingSummaryDTO | null>(null);

  useEffect(() => {
    // R-MOBILE-M2: user.profileId is ClientProfile.id (all users have one).
    // Ratings endpoint expects ProfessionalProfile.id — must fetch from /api/professional/me.
    professionalAPI.getMyProfile()
      .then((profile) => publicAPI.getProfessionalRatingSummary(profile.id))
      .then(setRatingSummary)
      .catch(() => setRatingSummary(null));
  }, [user?.userId]);

  return (
    <SafeAreaView style={styles.safe}>
      <ScrollView contentContainerStyle={styles.scroll}>
        <View style={styles.header}>
          <Text style={styles.title}>Más opciones</Text>
          <Text style={styles.subtitle}>{user?.firstName} {user?.lastName}</Text>
          {ratingSummary && ratingSummary.hasEnoughRatings && ratingSummary.professionalAverage != null ? (
            <View style={styles.ratingBadge}>
              <Ionicons name="star" size={14} color="#f59e0b" />
              <Text style={styles.ratingText}>
                {ratingSummary.professionalAverage.toFixed(1)}
              </Text>
              <Text style={styles.ratingCount}>
                ({ratingSummary.totalCount} {ratingSummary.totalCount === 1 ? 'opinión' : 'opiniones'})
              </Text>
            </View>
          ) : ratingSummary && !ratingSummary.hasEnoughRatings && (ratingSummary.totalCount ?? 0) > 0 ? (
            <View style={styles.ratingBadge}>
              <Ionicons name="star-outline" size={14} color={colors.textTertiary} />
              <Text style={styles.ratingCountNew}>Nuevo</Text>
            </View>
          ) : null}
        </View>

        {isClient && (
          <Card style={styles.switchCard} onPress={() => switchRole('CLIENT')}>
            <View style={styles.switchRow}>
              <Ionicons name="person-outline" size={20} color={colors.primary} />
              <View style={{ flex: 1 }}>
                <Text style={styles.switchText}>Volver a modo Personal</Text>
                <Text style={styles.switchHint}>Turnos, buscar y perfil como cliente</Text>
              </View>
            </View>
          </Card>
        )}

        <Card style={styles.menuCard}>
          <MenuItem icon="sunny-outline" label="Briefing del día" onPress={() => router.push('/(professional)/(more)/briefing' as never)} />
          <MenuItem icon="document-text-outline" label="Exportar reporte PDF" onPress={() => router.push('/(professional)/(more)/export-report' as never)} />
          <MenuItem icon="business-outline" label="Mi empresa" disabled />
          <MenuItem icon="chatbubbles-outline" label="Chat" disabled />
          <MenuItem icon="notifications-outline" label="Notificaciones" disabled />
          <MenuItem icon="ban-outline" label="Ausencias" disabled />
          <MenuItem icon="settings-outline" label="Configuración" disabled />
        </Card>

        <Button
          title="Cerrar sesión"
          onPress={logout}
          variant="outline"
          fullWidth
          style={styles.logoutButton}
        />
      </ScrollView>
    </SafeAreaView>
  );
}

function MenuItem({ icon, label, disabled, onPress }: { icon: keyof typeof Ionicons.glyphMap; label: string; disabled?: boolean; onPress?: () => void }) {
  const Wrapper = onPress && !disabled ? Card : View;
  const wrapperProps = onPress && !disabled ? { onPress, style: menuStyles.itemCard } : { style: [menuStyles.item, disabled && menuStyles.itemDisabled] };

  return (
    <Wrapper {...wrapperProps as any}>
      <View style={menuStyles.itemContent}>
        <Ionicons name={icon} size={20} color={disabled ? colors.textTertiary : colors.textSecondary} />
        <Text style={[menuStyles.label, disabled && menuStyles.labelDisabled]}>
          {label}{disabled ? ' (Próximamente)' : ''}
        </Text>
        <Ionicons name="chevron-forward" size={16} color={colors.textTertiary} />
      </View>
    </Wrapper>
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
  title: {
    ...typography.h2,
    color: colors.text,
  },
  subtitle: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
  },
  ratingBadge: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 4,
    marginTop: spacing.xs,
  },
  ratingText: {
    ...typography.bodySmall,
    color: colors.text,
    fontWeight: '600',
  },
  ratingCount: {
    ...typography.bodySmall,
    color: colors.textSecondary,
  },
  ratingCountNew: {
    ...typography.bodySmall,
    color: colors.textTertiary,
    fontStyle: 'italic',
  },
  switchCard: {
    marginBottom: spacing.lg,
  },
  switchRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
  },
  switchText: {
    ...typography.subtitle,
    color: colors.primary,
  },
  switchHint: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: 2,
  },
  menuCard: {
    marginBottom: spacing.lg,
    padding: 0,
    overflow: 'hidden',
  },
  logoutButton: {
    marginTop: spacing.md,
  },
});

const menuStyles = StyleSheet.create({
  item: {
    borderBottomWidth: 1,
    borderBottomColor: colors.borderLight,
  },
  itemCard: {
    borderRadius: 0,
    borderWidth: 0,
    borderBottomWidth: 1,
    borderBottomColor: colors.borderLight,
    paddingVertical: spacing.lg,
    paddingHorizontal: spacing.lg,
  },
  itemContent: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
  },
  itemDisabled: {
    opacity: 0.5,
  },
  label: {
    ...typography.body,
    color: colors.text,
    flex: 1,
  },
  labelDisabled: {
    color: colors.textTertiary,
  },
});
