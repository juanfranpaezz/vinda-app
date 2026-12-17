import React, { useState, useCallback, useEffect } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  Pressable,
  Alert,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { clientAPI } from '../../../src/services/api/clientAPI';
import { Button, Card, LoadingSpinner } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';
import { useAIScreenContext } from '../../../src/hooks/useAIScreenContext';
import type { ClientCreditPackageDTO, CreditTransactionDTO } from '../../../src/types/api';

const TX_LABEL: Record<string, string> = {
  USAGE: 'Uso',
  PURCHASE: 'Compra',
  REFUND: 'Reembolso',
  EXPIRATION: 'Vencimiento',
  ADJUSTMENT: 'Ajuste',
};

function formatDate(s?: string): string {
  if (!s) return '—';
  const d = s.slice(0, 10);
  return d;
}

export default function ClientCreditsScreen() {
  useAIScreenContext({ screen: 'credits' });
  const router = useRouter();
  const [packages, setPackages] = useState<ClientCreditPackageDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [expandedId, setExpandedId] = useState<number | null>(null);
  const [transactions, setTransactions] = useState<Record<number, CreditTransactionDTO[]>>({});
  const [txLoading, setTxLoading] = useState<number | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const data = await clientAPI.getAllMyCreditPackages();
      setPackages(Array.isArray(data) ? data : []);
    } catch {
      setPackages([]);
      Alert.alert('Error', 'No se pudieron cargar tus paquetes.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const toggleTransactions = async (packageId: number) => {
    if (expandedId === packageId) {
      setExpandedId(null);
      return;
    }
    if (!transactions[packageId]) {
      setTxLoading(packageId);
      try {
        const list = await clientAPI.getCreditTransactions(packageId);
        setTransactions((prev) => ({ ...prev, [packageId]: Array.isArray(list) ? list : [] }));
      } catch {
        Alert.alert('Error', 'No se pudieron cargar los movimientos.');
      } finally {
        setTxLoading(null);
      }
    }
    setExpandedId(packageId);
  };

  if (loading) {
    return (
      <SafeAreaView style={styles.safe}>
        <LoadingSpinner fullScreen message="Cargando créditos..." />
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={styles.safe} edges={['top']}>
      <ScrollView contentContainerStyle={styles.scroll}>
        <Pressable
          onPress={() => router.back()}
          style={styles.backRow}
          accessibilityRole="button"
          accessibilityLabel="Volver atrás"
        >
          <Ionicons name="arrow-back" size={24} color={colors.text} />
          <Text style={styles.backText}>Volver</Text>
        </Pressable>

        <Text style={styles.title}>Mis créditos</Text>
        <Text style={styles.subtitle}>Tus paquetes y movimientos.</Text>

        <Button
          title="Buscar empresas para comprar"
          variant="primary"
          fullWidth
          onPress={() => router.push('/(client)/(search)' as never)}
          style={styles.cta}
        />

        {packages.length === 0 ? (
          <Card style={styles.empty}>
            <Text style={styles.emptyText}>Aún no tenés paquetes de créditos.</Text>
            <Text style={styles.emptyHint}>Buscá una empresa y reservá; en el perfil podés ver planes.</Text>
          </Card>
        ) : (
          packages.map((pkg) => (
            <Card key={pkg.id} style={styles.pkgCard}>
              <View style={styles.pkgHeader}>
                <Text style={styles.pkgName}>{pkg.creditPackageName ?? 'Paquete'}</Text>
                <Text style={styles.pkgBalance}>
                  {pkg.remainingCredits ?? 0} / {pkg.totalCredits ?? 0} créditos
                </Text>
              </View>
              {pkg.companyId != null ? (
                <Pressable
                  onPress={() =>
                    router.push({
                      pathname: '/(client)/(search)/company/[companyId]' as never,
                      params: { companyId: String(pkg.companyId) },
                    })
                  }
                  accessibilityRole="button"
                  accessibilityLabel={`Ver empresa ${pkg.creditPackageName ?? 'paquete'}`}
                >
                  <Text style={styles.companyLink}>Ver empresa →</Text>
                </Pressable>
              ) : null}
              <Text style={styles.meta}>
                Vence:{' '}
                {formatDate(pkg.expirationDate)}
              </Text>
              <Button
                title={expandedId === pkg.id ? 'Ocultar movimientos' : 'Ver movimientos'}
                variant="outline"
                size="sm"
                loading={txLoading === pkg.id}
                onPress={() => toggleTransactions(pkg.id)}
                style={styles.txBtn}
              />
              {expandedId === pkg.id && (
                <View style={styles.txList}>
                  {(transactions[pkg.id] ?? []).length === 0 ? (
                    <Text style={styles.muted}>Sin movimientos aún.</Text>
                  ) : (
                    (transactions[pkg.id] ?? []).map((tx) => (
                      <View key={tx.id} style={styles.txRow}>
                        <Text style={styles.txType}>
                          {TX_LABEL[tx.type ?? ''] ?? tx.type ?? '—'}
                        </Text>
                        <Text style={styles.txAmt}>
                          {(tx.creditsAmount ?? 0) > 0 ? '+' : ''}
                          {tx.creditsAmount ?? 0}
                        </Text>
                        <Text style={styles.txDate}>{formatDate(tx.createdAt)}</Text>
                        {tx.description ? (
                          <Text style={styles.txDesc} numberOfLines={2}>
                            {tx.description}
                          </Text>
                        ) : null}
                      </View>
                    ))
                  )}
                </View>
              )}
            </Card>
          ))
        )}
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1, backgroundColor: colors.background },
  scroll: { padding: spacing.xl, paddingBottom: spacing.xxl },
  backRow: { flexDirection: 'row', alignItems: 'center', gap: spacing.sm, marginBottom: spacing.md },
  backText: { ...typography.body, color: colors.text },
  title: { ...typography.h1, color: colors.text },
  subtitle: { ...typography.body, color: colors.textSecondary, marginBottom: spacing.lg },
  cta: { marginBottom: spacing.xl },
  empty: { padding: spacing.lg },
  emptyText: { ...typography.body, color: colors.text },
  emptyHint: { ...typography.bodySmall, color: colors.textSecondary, marginTop: spacing.sm },
  pkgCard: { marginBottom: spacing.md },
  pkgHeader: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'flex-start', gap: spacing.md },
  pkgName: { ...typography.subtitle, color: colors.text, flex: 1 },
  pkgBalance: { ...typography.bodySmall, color: colors.primary, fontWeight: '600' },
  companyLink: { ...typography.bodySmall, color: colors.primary, marginTop: spacing.xs },
  meta: { ...typography.caption, color: colors.textTertiary, marginTop: spacing.sm },
  txBtn: { marginTop: spacing.md },
  txList: { marginTop: spacing.md, borderTopWidth: 1, borderTopColor: colors.border, paddingTop: spacing.md },
  txRow: { marginBottom: spacing.sm },
  txType: { ...typography.bodySmall, fontWeight: '600', color: colors.text },
  txAmt: { ...typography.bodySmall, color: colors.textSecondary },
  txDate: { ...typography.caption, color: colors.textTertiary },
  txDesc: { ...typography.caption, color: colors.textSecondary, marginTop: spacing.xxs },
  muted: { ...typography.bodySmall, color: colors.textTertiary },
});
