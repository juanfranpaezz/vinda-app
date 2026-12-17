import React, { useState, useCallback, useEffect } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  RefreshControl,
  Pressable,
} from 'react-native';
import { useRouter } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Ionicons } from '@expo/vector-icons';
import { Card, EmptyState, LoadingSpinner } from '../../src/components/ui';
import { getConsumerLinks } from '../../src/services/api/consumerAPI';
import { colors, typography, spacing } from '../../src/theme';
import type { CompanyConsumerLinkDTO } from '../../src/types/api';

/**
 * Consumer home — shown after OTP verification or returning sessions.
 * Displays next appointments (placeholder until Backend Batch 2 adds
 * consumer-scoped appointment endpoint) and quick actions.
 *
 * [UX-LOCK] Quick actions row is primary CTA — D_UX_FLOW_2026-04-19 A.1/B.1
 */
export default function ConsumerHomeScreen() {
  const router = useRouter();
  const [links, setLinks] = useState<CompanyConsumerLinkDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);

  const loadLinks = useCallback(async () => {
    try {
      const data = await getConsumerLinks();
      setLinks(data);
    } catch {
      setLinks([]);
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    loadLinks();
  }, [loadLinks]);

  const onRefresh = useCallback(() => {
    setRefreshing(true);
    loadLinks();
  }, [loadLinks]);

  if (loading) {
    return <LoadingSpinner fullScreen message="Cargando..." />;
  }

  return (
    <SafeAreaView style={styles.safe}>
      <ScrollView
        contentContainerStyle={styles.scroll}
        refreshControl={
          <RefreshControl
            refreshing={refreshing}
            onRefresh={onRefresh}
            colors={[colors.primary]}
          />
        }
      >
        {/* Header */}
        <View style={styles.headerRow}>
          <View style={styles.greetingCol}>
            <Text style={styles.hello}>Hola,</Text>
            <Text style={styles.name}>Carla</Text>
          </View>
          <Pressable
            style={styles.iconBtn}
            onPress={() => router.push('/consumer/my-businesses')}
            accessibilityRole="button"
            accessibilityLabel="Mis negocios"
          >
            <Ionicons name="business-outline" size={24} color={colors.text} />
          </Pressable>
        </View>

        {/* Placeholder: next appointment card */}
        {/* Real data awaits Consumer appointment endpoint (Backend Batch 2) */}
        <View style={styles.placeholderCard}>
          <Text style={styles.placeholderLabel}>Próximo turno</Text>
          <Text style={styles.placeholderTitle}>Sin turnos próximos</Text>
          <Text style={styles.placeholderMeta}>
            Escribile a VINDA por WhatsApp o reservá desde aquí
          </Text>
        </View>

        {/* Quick actions */}
        <View style={styles.section}>
          <Text style={styles.sectionTitle}>¿Qué querés hacer?</Text>
          <View style={styles.quickActionsGrid}>
            <QuickAction
              icon="chatbubble-ellipses-outline"
              label="Hablar con VINDA"
              onPress={() => {
                // Deep-link to WA chat with VINDA central number
                // URL configured once WA routing is live (Carril 4, 30 abril)
              }}
            />
            <QuickAction
              icon="business-outline"
              label="Mis negocios"
              onPress={() => router.push('/consumer/my-businesses')}
            />
            <QuickAction
              icon="search-outline"
              label="Buscar negocio"
              onPress={() => router.push('/(client)/(search)')}
            />
          </View>
        </View>

        {/* Linked businesses preview */}
        {links.length > 0 && (
          <View style={styles.section}>
            <View style={styles.sectionHeader}>
              <Text style={styles.sectionTitle}>Tus negocios</Text>
              <Pressable
                onPress={() => router.push('/consumer/my-businesses')}
                style={styles.seeAllBtn}
                accessibilityRole="button"
              >
                <Text style={styles.seeAllText}>Ver todos</Text>
              </Pressable>
            </View>
            {links.slice(0, 3).map((link) => (
              <Card
                key={link.id}
                onPress={() =>
                  router.push(`/consumer/business/${link.companyUsername ?? link.companyId}`)
                }
                style={styles.linkCard}
              >
                <View style={styles.linkCardRow}>
                  <View style={styles.linkCardAvatar}>
                    <Text style={styles.linkCardAvatarText}>
                      {link.companyName.charAt(0).toUpperCase()}
                    </Text>
                  </View>
                  <View style={styles.linkCardInfo}>
                    <Text style={styles.linkCardName}>{link.companyName}</Text>
                    <Text style={styles.linkCardMeta}>
                      {link.companyCategory} · {link.visitCount} visitas
                    </Text>
                  </View>
                  <Ionicons name="chevron-forward" size={20} color={colors.textTertiary} />
                </View>
              </Card>
            ))}
          </View>
        )}

        {links.length === 0 && (
          <EmptyState
            icon="business-outline"
            title="Aún no tenés negocios vinculados"
            message="Escribile a VINDA por WhatsApp y te ayudamos a conectarte"
          />
        )}
      </ScrollView>
    </SafeAreaView>
  );
}

interface QuickActionProps {
  icon: React.ComponentProps<typeof Ionicons>['name'];
  label: string;
  onPress: () => void;
}

function QuickAction({ icon, label, onPress }: QuickActionProps) {
  return (
    <Pressable
      onPress={onPress}
      style={({ pressed }) => [styles.quickAction, pressed && styles.quickActionPressed]}
      accessibilityRole="button"
      accessibilityLabel={label}
    >
      <View style={styles.quickActionIcon}>
        <Ionicons name={icon} size={24} color={colors.primary} />
      </View>
      <Text style={styles.quickActionLabel}>{label}</Text>
    </Pressable>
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
  greetingCol: {
    flex: 1,
  },
  hello: {
    ...typography.body,
    color: colors.textSecondary,
  },
  name: {
    ...typography.h1,
    color: colors.text,
  },
  iconBtn: {
    // minHeight/minWidth 44 per Apple HIG
    minWidth: 44,
    minHeight: 44,
    alignItems: 'center',
    justifyContent: 'center',
  },
  placeholderCard: {
    backgroundColor: colors.backgroundSecondary,
    borderRadius: 12,
    padding: spacing.xl,
    marginBottom: spacing.xl,
  },
  placeholderLabel: {
    ...typography.caption,
    color: colors.primary,
    textTransform: 'uppercase',
    marginBottom: spacing.xs,
  },
  placeholderTitle: {
    ...typography.h3,
    color: colors.text,
    marginBottom: spacing.xs,
  },
  placeholderMeta: {
    ...typography.bodySmall,
    color: colors.textSecondary,
  },
  section: {
    marginBottom: spacing.xl,
  },
  sectionHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginBottom: spacing.md,
  },
  sectionTitle: {
    ...typography.subtitle,
    color: colors.text,
    marginBottom: spacing.md,
  },
  seeAllBtn: {
    minHeight: 44,
    justifyContent: 'center',
  },
  seeAllText: {
    ...typography.bodySmall,
    color: colors.primary,
    fontWeight: '600',
  },
  quickActionsGrid: {
    flexDirection: 'row',
    gap: spacing.md,
  },
  quickAction: {
    flex: 1,
    backgroundColor: colors.backgroundSecondary,
    borderRadius: 12,
    padding: spacing.md,
    alignItems: 'center',
    minHeight: 80,
    justifyContent: 'center',
  },
  quickActionPressed: {
    opacity: 0.8,
    transform: [{ scale: 0.97 }],
  },
  quickActionIcon: {
    marginBottom: spacing.xs,
  },
  quickActionLabel: {
    ...typography.caption,
    color: colors.text,
    textAlign: 'center',
    fontWeight: '500',
  },
  linkCard: {
    marginBottom: spacing.sm,
  },
  linkCardRow: {
    flexDirection: 'row',
    alignItems: 'center',
  },
  linkCardAvatar: {
    width: 44,
    height: 44,
    borderRadius: 22,
    backgroundColor: colors.primary + '20',
    alignItems: 'center',
    justifyContent: 'center',
    marginRight: spacing.md,
  },
  linkCardAvatarText: {
    ...typography.subtitle,
    color: colors.primary,
  },
  linkCardInfo: {
    flex: 1,
  },
  linkCardName: {
    ...typography.body,
    color: colors.text,
    fontWeight: '600',
  },
  linkCardMeta: {
    ...typography.caption,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
  },
});
