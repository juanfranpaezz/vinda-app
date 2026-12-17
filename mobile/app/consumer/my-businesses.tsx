import React, { useState, useCallback, useEffect } from 'react';
import {
  View,
  Text,
  StyleSheet,
  FlatList,
  RefreshControl,
  Pressable,
} from 'react-native';
import { useRouter } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Ionicons } from '@expo/vector-icons';
import { Card, EmptyState, LoadingSpinner } from '../../src/components/ui';
import { getConsumerLinks } from '../../src/services/api/consumerAPI';
import { colors, typography, spacing, borderRadius } from '../../src/theme';
import type { CompanyConsumerLinkDTO } from '../../src/types/api';

/**
 * List of all businesses linked to this consumer (CompanyConsumerLink records).
 * Entry point for managing per-business permissions.
 *
 * Data: GET /api/consumer/links (Backend Worker-D, Batch 2)
 */
export default function MyBusinessesScreen() {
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
    return <LoadingSpinner fullScreen message="Cargando negocios..." />;
  }

  return (
    <SafeAreaView style={styles.safe}>
      {/* Header */}
      <View style={styles.header}>
        <Pressable
          onPress={() => router.back()}
          style={styles.backBtn}
          accessibilityRole="button"
          accessibilityLabel="Volver"
        >
          <Ionicons name="chevron-back" size={24} color={colors.text} />
        </Pressable>
        <Text style={styles.headerTitle}>Mis negocios</Text>
        <View style={styles.headerSpacer} />
      </View>

      <FlatList
        data={links}
        keyExtractor={(item) => String(item.id)}
        contentContainerStyle={styles.listContent}
        refreshControl={
          <RefreshControl
            refreshing={refreshing}
            onRefresh={onRefresh}
            colors={[colors.primary]}
          />
        }
        ListEmptyComponent={
          <EmptyState
            icon="business-outline"
            title="No tenés negocios vinculados"
            message="Escribile a VINDA por WhatsApp para conectarte con un negocio"
          />
        }
        renderItem={({ item }) => <BusinessLinkItem link={item} router={router} />}
        ItemSeparatorComponent={() => <View style={styles.separator} />}
      />
    </SafeAreaView>
  );
}

interface BusinessLinkItemProps {
  link: CompanyConsumerLinkDTO;
  router: ReturnType<typeof useRouter>;
}

function BusinessLinkItem({ link, router }: BusinessLinkItemProps) {
  // Count how many permissions are currently enabled
  const p = link.permissions;
  const enabledCount = [
    p.allowDirectBooking,
    p.allowAIPropose,
    p.allowCancel,
    p.allowReschedule,
    p.allowReminderSend,
  ].filter(Boolean).length;
  const totalCount = 5;

  return (
    <Card
      onPress={() =>
        router.push(`/consumer/business/${link.companyUsername ?? link.companyId}`)
      }
      style={styles.card}
    >
      <View style={styles.cardRow}>
        {/* Avatar letter */}
        <View style={[styles.avatar, link.isBlocked && styles.avatarBlocked]}>
          <Text style={styles.avatarText}>
            {link.companyName.charAt(0).toUpperCase()}
          </Text>
        </View>

        {/* Info */}
        <View style={styles.info}>
          <View style={styles.nameRow}>
            <Text style={styles.name}>{link.companyName}</Text>
            {link.isBlocked && (
              <View style={styles.blockedBadge}>
                <Text style={styles.blockedText}>Revocado</Text>
              </View>
            )}
          </View>
          <Text style={styles.category}>{link.companyCategory}</Text>
          <View style={styles.permRow}>
            <Ionicons
              name={enabledCount > 0 ? 'shield-checkmark-outline' : 'shield-outline'}
              size={14}
              color={enabledCount > 0 ? colors.success : colors.textTertiary}
            />
            <Text style={styles.permText}>
              {enabledCount}/{totalCount} permisos activos
            </Text>
          </View>
        </View>

        <Ionicons name="chevron-forward" size={20} color={colors.textTertiary} />
      </View>
    </Card>
  );
}

const styles = StyleSheet.create({
  safe: {
    flex: 1,
    backgroundColor: colors.background,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: spacing.lg,
    paddingVertical: spacing.md,
    borderBottomWidth: 1,
    borderBottomColor: colors.borderLight,
  },
  backBtn: {
    // minHeight 44 per Apple HIG
    minWidth: 44,
    minHeight: 44,
    alignItems: 'center',
    justifyContent: 'center',
  },
  headerTitle: {
    ...typography.h3,
    color: colors.text,
    flex: 1,
    textAlign: 'center',
  },
  headerSpacer: {
    width: 44,
  },
  listContent: {
    padding: spacing.xl,
    paddingBottom: spacing.xxxl,
    flexGrow: 1,
  },
  separator: {
    height: spacing.sm,
  },
  card: {
    padding: spacing.lg,
  },
  cardRow: {
    flexDirection: 'row',
    alignItems: 'center',
  },
  avatar: {
    width: 48,
    height: 48,
    borderRadius: 24,
    backgroundColor: colors.primary + '20',
    alignItems: 'center',
    justifyContent: 'center',
    marginRight: spacing.md,
  },
  avatarBlocked: {
    backgroundColor: colors.borderLight,
  },
  avatarText: {
    ...typography.subtitle,
    color: colors.primary,
    fontWeight: '700',
  },
  info: {
    flex: 1,
  },
  nameRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    flexWrap: 'wrap',
    marginBottom: spacing.xxs,
  },
  name: {
    ...typography.body,
    color: colors.text,
    fontWeight: '600',
  },
  blockedBadge: {
    backgroundColor: colors.errorLight,
    paddingHorizontal: spacing.sm,
    paddingVertical: 2,
    borderRadius: borderRadius.full,
  },
  blockedText: {
    ...typography.caption,
    color: colors.error,
    fontWeight: '600',
  },
  category: {
    ...typography.caption,
    color: colors.textSecondary,
    marginBottom: spacing.xs,
  },
  permRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
  },
  permText: {
    ...typography.caption,
    color: colors.textSecondary,
  },
});
