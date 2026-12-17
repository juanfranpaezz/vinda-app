import React, { useCallback, useEffect, useState } from 'react';
import { View, Text, StyleSheet, Pressable, ScrollView, RefreshControl } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter, useNavigation } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { clientAPI } from '../../../src/services/api/clientAPI';
import { LoadingSpinner, EmptyState } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';
import { useApiCall } from '../../../src/hooks/useApiCall';
import type { CoordSessionDTO } from '../../../src/types/api';

export default function CoordinationListScreen() {
  const router = useRouter();
  const navigation = useNavigation();
  const [refreshing, setRefreshing] = useState(false);

  const fetchSessions = useCallback(() => clientAPI.listCoordinationSessions(), []);
  const { data, loading, error, refresh } = useApiCall(fetchSessions);
  const rows: CoordSessionDTO[] = Array.isArray(data) ? data : [];

  useEffect(() => {
    navigation.setOptions({ title: 'Coordinar horarios' });
  }, [navigation]);

  useEffect(() => {
    refresh();
  }, [refresh]);

  const onRefresh = useCallback(async () => {
    setRefreshing(true);
    await refresh();
    setRefreshing(false);
  }, [refresh]);

  if (loading) {
    return (
      <SafeAreaView style={styles.center} edges={['bottom']}>
        <LoadingSpinner />
      </SafeAreaView>
    );
  }

  if (error) {
    return (
      <SafeAreaView style={styles.center} edges={['bottom']}>
        <Text style={styles.errorText}>{error}</Text>
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={styles.safe} edges={['bottom']}>
      <ScrollView
        contentContainerStyle={styles.scroll}
        refreshControl={
          <RefreshControl
            refreshing={refreshing}
            onRefresh={onRefresh}
          />
        }
      >
        <Pressable style={styles.cta} onPress={() => router.push('/(client)/(coordination)/create')}>
          <Ionicons name="add-circle-outline" size={22} color={colors.primary} />
          <Text style={styles.ctaText}>Nueva sesion</Text>
        </Pressable>
        {rows.length === 0 ? (
          <EmptyState title="Sin sesiones" message="Crea una para invitar amigos." />
        ) : (
          rows.map((s) => (
            <Pressable
              key={s.id}
              style={styles.card}
              onPress={() => router.push(`/(client)/(coordination)/${s.id}`)}
            >
              <Text style={styles.cardTitle}>{s.title || 'Sin titulo'}</Text>
              <Text style={styles.cardMeta}>
                {s.dateRangeStart} a {s.dateRangeEnd} · {s.status}
              </Text>
            </Pressable>
          ))
        )}
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1, backgroundColor: colors.background },
  center: { flex: 1, justifyContent: 'center', alignItems: 'center', padding: spacing.xl },
  errorText: { ...typography.body, color: colors.error, textAlign: 'center' },
  scroll: { padding: spacing.md, paddingBottom: spacing.xl },
  cta: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
    padding: spacing.md,
    backgroundColor: colors.surface,
    borderRadius: 10,
    marginBottom: spacing.md,
    borderWidth: 1,
    borderColor: colors.borderLight,
  },
  ctaText: { ...typography.body, fontWeight: '600', color: colors.primary },
  card: {
    padding: spacing.md,
    backgroundColor: colors.surface,
    borderRadius: 10,
    marginBottom: spacing.sm,
    borderWidth: 1,
    borderColor: colors.borderLight,
  },
  cardTitle: { ...typography.body, fontWeight: '700' },
  cardMeta: { ...typography.caption, color: colors.textSecondary, marginTop: 4 },
});
