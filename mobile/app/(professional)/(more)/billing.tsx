/**
 * Mobile Billing Screen — Read-only V1.0
 *
 * CEO decision Q-D5-7=C (2026-04-28): Fase I mobile billing DEFERRED post-V1.0.
 * This screen shows ONLY the current plan name + a redirect message.
 * No usage bars, no upgrade button, no Linking.openURL (Apple review risk).
 *
 * [UX-LOCK] No native upgrade button — Apple App Store requires in-app purchase for digital goods.
 * If native upgrade is added in V1.5, it must go through StoreKit/IAP, not a web redirect.
 * See Q-D5-7 decision thread in D5_PO_IMPLEMENTACION_PRICING_2026-04-28.md §9 Decisión 7.
 *
 * Auth guard: this screen is only reachable for users with isOwner=true from UserRolesResponse.
 * Professional-only users see the menu item hidden (handled in (more)/index.tsx).
 */
import React, { useCallback, useEffect, useState } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  RefreshControl,
  Pressable,
  ActivityIndicator,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { ownerBillingAPI } from '../../../src/services/api/ownerBillingAPI';
import { colors, typography, spacing, borderRadius } from '../../../src/theme';
import type { BillingStatusResponse, SubscriptionPlan, SubscriptionStatus } from '../../../src/types/api';

// ==================== HELPERS ====================

/** Spanish display names for each plan tier. */
function planDisplayName(plan: SubscriptionPlan): string {
  const names: Record<SubscriptionPlan, string> = {
    ESENCIAL: 'Esencial',
    ASISTENTE: 'Asistente',
    SECRETARIA: 'Secretaria',
    OFICINA: 'Oficina',
  };
  return names[plan] ?? plan;
}

/** Spanish display label for each subscription status. */
function statusDisplayLabel(status: SubscriptionStatus): string {
  const labels: Record<SubscriptionStatus, string> = {
    TRIAL: 'Período de prueba',
    ACTIVE: 'Activa',
    PAST_DUE: 'Pago pendiente',
    SUSPENDED: 'Suspendida',
    CANCELLED: 'Cancelada',
    PENDING_PAYMENT: 'Procesando pago',
  };
  return labels[status] ?? status;
}

/** Color for the status badge. */
function statusColor(status: SubscriptionStatus): string {
  if (status === 'ACTIVE') return colors.success;
  if (status === 'TRIAL') return colors.warning;
  if (status === 'PAST_DUE' || status === 'SUSPENDED' || status === 'CANCELLED') return colors.error;
  if (status === 'PENDING_PAYMENT') return colors.warning;
  return colors.textSecondary;
}

// ==================== SCREEN ====================

export default function BillingScreen() {
  const router = useRouter();
  const [billing, setBilling] = useState<BillingStatusResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [refreshing, setRefreshing] = useState(false);

  const fetchBilling = useCallback(async () => {
    try {
      setError(null);
      const data = await ownerBillingAPI.getBillingStatus();
      setBilling(data);
    } catch {
      // Surface a friendly message inline (no Alert.alert — blocks context per mobile rules)
      setError('No pudimos cargar la información de tu plan. Verificá tu conexión e intentá de nuevo.');
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    fetchBilling();
  }, [fetchBilling]);

  const onRefresh = useCallback(() => {
    setRefreshing(true);
    fetchBilling();
  }, [fetchBilling]);

  return (
    <SafeAreaView style={styles.safe}>
      {/* Header with back button */}
      <View style={styles.headerRow}>
        <Pressable
          onPress={() => router.back()}
          style={styles.backButton}
          accessibilityRole="button"
          accessibilityLabel="Volver"
          hitSlop={{ top: 12, bottom: 12, left: 12, right: 12 }}
        >
          <Ionicons name="chevron-back" size={24} color={colors.primary} />
        </Pressable>
        <Text style={styles.headerTitle}>Mi plan</Text>
        {/* Spacer to center the title */}
        <View style={styles.backButton} />
      </View>

      <ScrollView
        contentContainerStyle={styles.scroll}
        refreshControl={
          <RefreshControl
            refreshing={refreshing}
            onRefresh={onRefresh}
            tintColor={colors.primary}
          />
        }
      >
        {loading && !refreshing ? (
          <View style={styles.loadingContainer}>
            <ActivityIndicator size="large" color={colors.primary} />
            <Text style={styles.loadingText}>Cargando información del plan...</Text>
          </View>
        ) : error ? (
          <View style={styles.errorContainer}>
            <Ionicons name="alert-circle-outline" size={40} color={colors.error} />
            <Text style={styles.errorText}>{error}</Text>
            <Pressable
              onPress={fetchBilling}
              style={styles.retryButton}
              accessibilityRole="button"
              accessibilityLabel="Reintentar"
            >
              <Text style={styles.retryButtonText}>Reintentar</Text>
            </Pressable>
          </View>
        ) : billing ? (
          <>
            {/* Plan card */}
            <View style={styles.planCard}>
              <View style={styles.planIconRow}>
                <Ionicons name="star-outline" size={28} color={colors.primary} />
              </View>
              <Text style={styles.planLabel}>Tu plan actual</Text>
              <Text style={styles.planName}>{planDisplayName(billing.plan)}</Text>

              {/* Status badge */}
              <View style={[styles.statusBadge, { borderColor: statusColor(billing.status) }]}>
                <View style={[styles.statusDot, { backgroundColor: statusColor(billing.status) }]} />
                <Text style={[styles.statusText, { color: statusColor(billing.status) }]}>
                  {statusDisplayLabel(billing.status)}
                </Text>
              </View>

              {/* Trial countdown — only shown when in trial */}
              {billing.status === 'TRIAL' && billing.daysRemainingInTrial != null && (
                <View style={styles.trialRow}>
                  <Ionicons name="time-outline" size={16} color={colors.warning} />
                  <Text style={styles.trialText}>
                    {billing.daysRemainingInTrial > 0
                      ? `Quedan ${billing.daysRemainingInTrial} días de prueba gratuita`
                      : 'Tu período de prueba venció'}
                  </Text>
                </View>
              )}
            </View>

            {/* Web redirect info card — [UX-LOCK] no Linking.openURL, no upgrade button (Apple review risk) */}
            <View style={styles.redirectCard}>
              <Ionicons name="desktop-outline" size={22} color={colors.primary} style={styles.redirectIcon} />
              <Text style={styles.redirectTitle}>¿Querés cambiar de plan?</Text>
              {/* sentinel: vinda.app desde */}
              <Text style={styles.redirectText}>
                Para cambiar tu plan, ingresá a{' '}
                <Text style={styles.redirectUrl}>vinda.app</Text>
                {' '}desde una computadora.
              </Text>
            </View>
          </>
        ) : null}
      </ScrollView>
    </SafeAreaView>
  );
}

// ==================== STYLES ====================

const styles = StyleSheet.create({
  safe: {
    flex: 1,
    backgroundColor: colors.background,
  },
  headerRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: spacing.lg,
    paddingVertical: spacing.md,
    borderBottomWidth: 1,
    borderBottomColor: colors.borderLight,
  },
  headerTitle: {
    ...typography.subtitle,
    color: colors.text,
  },
  // Touch target 44pt (Apple HIG) — backButton is 44x44 effectively via hitSlop
  backButton: {
    width: 44,
    height: 44,
    alignItems: 'center',
    justifyContent: 'center',
  },
  scroll: {
    padding: spacing.xl,
    paddingBottom: spacing.xxxl,
  },
  loadingContainer: {
    marginTop: spacing.xxxl,
    alignItems: 'center',
    gap: spacing.lg,
  },
  loadingText: {
    ...typography.body,
    color: colors.textSecondary,
  },
  errorContainer: {
    marginTop: spacing.xxxl,
    alignItems: 'center',
    gap: spacing.lg,
    paddingHorizontal: spacing.xl,
  },
  errorText: {
    ...typography.body,
    color: colors.textSecondary,
    textAlign: 'center',
  },
  retryButton: {
    paddingVertical: spacing.md,
    paddingHorizontal: spacing.xl,
    backgroundColor: colors.primary,
    borderRadius: borderRadius.md,
    minHeight: 44, // Touch target Apple HIG
    alignItems: 'center',
    justifyContent: 'center',
  },
  retryButtonText: {
    ...typography.subtitle,
    color: '#fff',
  },
  planCard: {
    backgroundColor: colors.backgroundSecondary,
    borderRadius: borderRadius.xl,
    padding: spacing.xl,
    alignItems: 'center',
    marginBottom: spacing.xl,
    gap: spacing.md,
  },
  planIconRow: {
    marginBottom: spacing.xs,
  },
  planLabel: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    textTransform: 'uppercase',
    letterSpacing: 1,
  },
  planName: {
    ...typography.h2,
    color: colors.primary,
  },
  statusBadge: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.xs,
    borderRadius: borderRadius.full,
    borderWidth: 1,
    marginTop: spacing.xs,
  },
  statusDot: {
    width: 8,
    height: 8,
    borderRadius: 4,
  },
  statusText: {
    ...typography.bodySmall,
    fontWeight: '600',
  },
  trialRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    marginTop: spacing.xs,
  },
  trialText: {
    ...typography.bodySmall,
    color: colors.warning,
    fontWeight: '500',
  },
  redirectCard: {
    borderWidth: 1,
    borderColor: colors.borderLight,
    borderRadius: borderRadius.xl,
    padding: spacing.xl,
    alignItems: 'center',
    gap: spacing.sm,
  },
  redirectIcon: {
    marginBottom: spacing.xs,
  },
  redirectTitle: {
    ...typography.subtitle,
    color: colors.text,
    textAlign: 'center',
  },
  redirectText: {
    ...typography.body,
    color: colors.textSecondary,
    textAlign: 'center',
    lineHeight: 22,
  },
  redirectUrl: {
    color: colors.primary,
    fontWeight: '600',
  },
});
