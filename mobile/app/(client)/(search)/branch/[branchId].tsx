import React, { useState, useCallback, useEffect } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  Pressable,
  ActivityIndicator,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { publicAPI } from '../../../../src/services/api/publicAPI';
import { Card, StepIndicator } from '../../../../src/components/ui';
import { colors, typography, spacing } from '../../../../src/theme';
import type { BranchPublicDTO, ServiceWallDTO } from '../../../../src/types/api';

export default function BranchDetailScreen() {
  const { branchId } = useLocalSearchParams<{ branchId: string }>();
  const router = useRouter();
  const [branch, setBranch] = useState<BranchPublicDTO | null>(null);
  const [services, setServices] = useState<ServiceWallDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  // Social proof: bookings this week (null = not loaded or below threshold)
  const [bookingsThisWeek, setBookingsThisWeek] = useState<number | null>(null);

  const load = useCallback(async () => {
    if (!branchId) return;
    setLoading(true);
    setError(null);
    try {
      const [branchRes, servicesRes] = await Promise.all([
        publicAPI.getBranch(Number(branchId)),
        publicAPI.getBranchServices(Number(branchId)),
      ]);
      setBranch(branchRes);
      setServices(Array.isArray(servicesRes) ? servicesRes : []);

      // Social proof: fire-and-forget
      publicAPI.getBranchBookingsThisWeek(Number(branchId))
        .then(count => { if (count !== null) setBookingsThisWeek(count); })
        .catch(() => {});
    } catch {
      setError('No se pudo cargar la sucursal');
      setBranch(null);
      setServices([]);
    } finally {
      setLoading(false);
    }
  }, [branchId]);

  useEffect(() => {
    load();
  }, [load]);

  const goToSlots = useCallback(
    (service: ServiceWallDTO) => {
      router.push({
        pathname: '/(client)/(search)/branch/[branchId]/service/[serviceId]',
        params: {
          branchId: branchId!,
          serviceId: String(service.id),
          serviceName: service.name,
          branchName: branch?.name ?? '',
          // D4: Pass deposit info so confirm screen can show "Pagar seña" button
          companyId: service.companyId != null ? String(service.companyId) : '',
          depositRequired: service.depositRequired ? 'true' : 'false',
          depositAmount: service.depositAmount != null ? String(service.depositAmount) : '',
        },
      });
    },
    [router, branchId, branch?.name]
  );

  if (loading) {
    return (
      <SafeAreaView style={styles.safe}>
        <View style={styles.centered}>
          <ActivityIndicator size="large" color={colors.primary} />
          <Text style={styles.loadingText}>Cargando...</Text>
        </View>
      </SafeAreaView>
    );
  }

  if (error || !branch) {
    return (
      <SafeAreaView style={styles.safe}>
        <View style={styles.centered}>
          <Text style={styles.errorText}>{error ?? 'Sucursal no encontrada'}</Text>
          <Pressable onPress={() => router.back()} style={styles.backLinkWrapper}>
            <Text style={styles.backLink}>Volver</Text>
          </Pressable>
        </View>
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={styles.safe}>
      <StepIndicator
        currentStep={1}
        totalSteps={3}
        labels={['Sucursal', 'Horario', 'Confirmar']}
      />
      <ScrollView contentContainerStyle={styles.scroll}>
        <View style={styles.header}>
          <Pressable onPress={() => router.back()} style={styles.backButton}>
            <Ionicons name="arrow-back" size={24} color={colors.text} />
          </Pressable>
          <Text style={styles.title} numberOfLines={1}>{branch.name}</Text>
        </View>
        {branch.company?.name && (
          <Text style={styles.companyName}>{branch.company.name}</Text>
        )}
        {branch.address && (
          <View style={styles.row}>
            <Ionicons name="location-outline" size={18} color={colors.textSecondary} />
            <Text style={styles.address}>{branch.address}</Text>
          </View>
        )}
        {branch.phone && (
          <View style={styles.row}>
            <Ionicons name="call-outline" size={18} color={colors.textSecondary} />
            <Text style={styles.phone}>{branch.phone}</Text>
          </View>
        )}

        {/* Social proof badge — only when ≥ 3 bookings */}
        {typeof bookingsThisWeek === 'number' && bookingsThisWeek >= 3 && (
          <View style={styles.socialProofBadge}>
            <Text style={styles.socialProofText}>
              👥 {bookingsThisWeek} {bookingsThisWeek === 1 ? 'persona reservó' : 'personas reservaron'} esta semana
            </Text>
          </View>
        )}

        <Text style={styles.sectionTitle}>Servicios</Text>
        {services.length === 0 ? (
          <Text style={styles.emptyText}>No hay servicios publicados</Text>
        ) : (
          services.map((svc) => (
            <Card key={svc.id} onPress={() => goToSlots(svc)} style={styles.serviceCard}>
              <View style={styles.serviceRow}>
                <View style={styles.serviceMain}>
                  <Text style={styles.serviceName}>{svc.name}</Text>
                  <Text style={styles.serviceMeta}>
                    {svc.durationMinutes} min
                    {svc.price != null ? ` · $${svc.price}` : ''}
                  </Text>
                </View>
                <Ionicons name="chevron-forward" size={20} color={colors.textTertiary} />
              </View>
            </Card>
          ))
        )}
      </ScrollView>
    </SafeAreaView>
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
    flexGrow: 1,
  },
  centered: {
    flex: 1,
    justifyContent: 'center',
    alignItems: 'center',
    padding: spacing.xl,
  },
  loadingText: {
    ...typography.body,
    color: colors.textSecondary,
    marginTop: spacing.md,
  },
  errorText: {
    ...typography.body,
    color: colors.error,
    marginBottom: spacing.lg,
  },
  backLink: {
    ...typography.body,
    color: colors.primary,
  },
  backLinkWrapper: {
    paddingVertical: spacing.sm,
    paddingHorizontal: spacing.md,
    minHeight: 44,
    justifyContent: 'center',
    alignSelf: 'flex-start',
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    marginBottom: spacing.md,
  },
  backButton: {
    marginRight: spacing.md,
    padding: spacing.sm,
    minWidth: 44,
    minHeight: 44,
    alignItems: 'center',
    justifyContent: 'center',
  },
  title: {
    ...typography.h2,
    color: colors.text,
    flex: 1,
  },
  companyName: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginBottom: spacing.sm,
  },
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    marginBottom: spacing.xs,
  },
  address: {
    ...typography.bodySmall,
    color: colors.text,
    flex: 1,
  },
  phone: {
    ...typography.bodySmall,
    color: colors.text,
  },
  socialProofBadge: {
    flexDirection: 'row',
    alignSelf: 'flex-start',
    alignItems: 'center',
    backgroundColor: '#f0fdf4',
    borderWidth: 1,
    borderColor: '#bbf7d0',
    borderRadius: 999,
    paddingVertical: spacing.xs,
    paddingHorizontal: spacing.md,
    marginTop: spacing.sm,
    marginBottom: spacing.sm,
  },
  socialProofText: {
    ...typography.caption,
    color: '#15803d',
    fontWeight: '600',
  },
  sectionTitle: {
    ...typography.subtitle,
    color: colors.text,
    marginTop: spacing.xl,
    marginBottom: spacing.md,
  },
  emptyText: {
    ...typography.bodySmall,
    color: colors.textSecondary,
  },
  serviceCard: {
    marginBottom: spacing.md,
  },
  serviceRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  serviceMain: {
    flex: 1,
  },
  serviceName: {
    ...typography.subtitle,
    color: colors.text,
  },
  serviceMeta: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
  },
});
