import React, { useState, useCallback, useEffect } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  Pressable,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { publicAPI } from '../../../../src/services/api/publicAPI';
import { Card, LoadingSpinner } from '../../../../src/components/ui';
import { colors, typography, spacing } from '../../../../src/theme';
import type { BranchPublicDTO } from '../../../../src/types/api';

/** Elegir sucursal cuando la empresa tiene más de una (desde perfil público). */
export default function PickBranchScreen() {
  const { companyId } = useLocalSearchParams<{ companyId: string }>();
  const router = useRouter();
  const [branches, setBranches] = useState<BranchPublicDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    if (!companyId) return;
    setLoading(true);
    setError(null);
    try {
      const list = await publicAPI.getCompanyBranches(Number(companyId));
      setBranches(Array.isArray(list) ? list : []);
    } catch {
      setError('No se pudieron cargar las sucursales');
      setBranches([]);
    } finally {
      setLoading(false);
    }
  }, [companyId]);

  useEffect(() => {
    load();
  }, [load]);

  if (loading) {
    return (
      <SafeAreaView style={styles.safe}>
        <View style={styles.centered}>
          <LoadingSpinner />
          <Text style={styles.loadingText}>Cargando sucursales...</Text>
        </View>
      </SafeAreaView>
    );
  }

  if (error || branches.length === 0) {
    return (
      <SafeAreaView style={styles.safe}>
        <View style={styles.centered}>
          <Text style={styles.errorText}>{error ?? 'No hay sucursales disponibles'}</Text>
          <Pressable onPress={() => router.back()} style={styles.backLinkWrapper}>
            <Text style={styles.backLink}>Volver</Text>
          </Pressable>
        </View>
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={styles.safe}>
      <ScrollView contentContainerStyle={styles.scroll}>
        <Pressable onPress={() => router.back()} style={styles.backRow}>
          <Ionicons name="arrow-back" size={24} color={colors.text} />
          <Text style={styles.backText}>Volver</Text>
        </Pressable>
        <Text style={styles.title}>Elegí una sucursal</Text>
        {branches.map((b) => (
          <Card
            key={b.id}
            onPress={() =>
              router.push({
                pathname: '/(client)/(search)/branch/[branchId]',
                params: { branchId: String(b.id) },
              })
            }
            style={styles.branchCard}
          >
            <View style={styles.branchRow}>
              <View style={styles.branchMain}>
                <Text style={styles.branchName}>{b.name}</Text>
                {b.address ? (
                  <Text style={styles.branchAddress} numberOfLines={2}>
                    {b.address}
                  </Text>
                ) : null}
              </View>
              <Ionicons name="chevron-forward" size={20} color={colors.textTertiary} />
            </View>
          </Card>
        ))}
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1, backgroundColor: colors.background },
  scroll: { padding: spacing.xl },
  centered: { flex: 1, justifyContent: 'center', alignItems: 'center', padding: spacing.xl },
  loadingText: { ...typography.body, color: colors.textSecondary, marginTop: spacing.md },
  errorText: { ...typography.body, color: colors.error, marginBottom: spacing.lg },
  backLink: { ...typography.body, color: colors.primary },
  backLinkWrapper: {
    paddingVertical: spacing.sm,
    paddingHorizontal: spacing.md,
    minHeight: 44,
    justifyContent: 'center',
    alignSelf: 'flex-start',
  },
  backRow: { flexDirection: 'row', alignItems: 'center', marginBottom: spacing.lg, gap: spacing.sm, minHeight: 44 },
  backText: { ...typography.body, color: colors.text },
  title: { ...typography.h2, color: colors.text, marginBottom: spacing.xl },
  branchCard: { marginBottom: spacing.md },
  branchRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  branchMain: { flex: 1 },
  branchName: { ...typography.subtitle, color: colors.text },
  branchAddress: { ...typography.bodySmall, color: colors.textSecondary, marginTop: spacing.xxs },
});
