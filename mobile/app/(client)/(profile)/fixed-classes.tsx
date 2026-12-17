import React, { useState, useCallback, useEffect } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  Pressable,
  TextInput,
  Alert,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { clientAPI } from '../../../src/services/api/clientAPI';
import { Button, Card, LoadingSpinner } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';
import type {
  FixedClassEnrollmentDTO,
  FixedClassWaitlistDTO,
  FixedClassAvailableDTO,
} from '../../../src/types/api';

const STATUS_LABEL: Record<string, string> = {
  ACTIVE: 'Activa',
  PENDING_PAYMENT: 'Pendiente de pago',
  CANCELLED: 'Cancelada',
  EXPIRED: 'Vencida',
};

function formatDate(s?: string): string {
  if (!s) return '—';
  return s.slice(0, 10);
}

export default function ClientFixedClassesScreen() {
  const router = useRouter();
  const [enrollments, setEnrollments] = useState<FixedClassEnrollmentDTO[]>([]);
  const [waitlists, setWaitlists] = useState<FixedClassWaitlistDTO[]>([]);
  const [available, setAvailable] = useState<FixedClassAvailableDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [companyIdInput, setCompanyIdInput] = useState('');
  const [loadingAvailable, setLoadingAvailable] = useState(false);
  const [acting, setActing] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [enc, wl] = await Promise.all([
        clientAPI.getMyFixedClassEnrollments(),
        clientAPI.getMyFixedClassWaitlists(),
      ]);
      setEnrollments(Array.isArray(enc) ? enc : []);
      setWaitlists(Array.isArray(wl) ? wl : []);
    } catch {
      setEnrollments([]);
      setWaitlists([]);
      Alert.alert('Error', 'No se pudieron cargar tus clases fijas.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const loadAvailable = async () => {
    const cid = companyIdInput.trim();
    if (!cid || Number.isNaN(Number(cid))) {
      Alert.alert('Datos', 'Ingresá un ID de empresa numérico o buscá una empresa.');
      return;
    }
    setLoadingAvailable(true);
    try {
      const data = await clientAPI.getAvailableFixedClasses(Number(cid));
      setAvailable(Array.isArray(data) ? data : []);
      if (!data?.length) {
        Alert.alert('Sin clases', 'No hay clases fijas disponibles en esa empresa.');
      }
    } catch {
      setAvailable([]);
      Alert.alert('Error', 'No se pudieron cargar las clases disponibles.');
    } finally {
      setLoadingAvailable(false);
    }
  };

  const handleEnroll = async (scheduleSetId: number, isTrial?: boolean) => {
    setActing(`en-${scheduleSetId}`);
    try {
      await clientAPI.enrollFixedClass({ scheduleSetId, autoRenew: false, isTrial });
      Alert.alert('Listo', 'Inscripción realizada.');
      setAvailable((prev) => prev.filter((a) => a.scheduleSetId !== scheduleSetId));
      load();
    } catch (e: unknown) {
      const msg =
        e && typeof e === 'object' && 'response' in e
          ? String((e as { response?: { data?: { message?: string } } }).response?.data?.message)
          : '';
      Alert.alert('Error', msg || 'No se pudo completar la inscripción.');
    } finally {
      setActing(null);
    }
  };

  const handleCancelEnrollment = (enrollmentId: number) => {
    Alert.alert(
      'Cancelar inscripción',
      '¿Cancelar esta inscripción a la clase fija? Perdés lo que hayas abonado por este período.',
      [
        { text: 'No', style: 'cancel' },
        {
          text: 'Sí, cancelar',
          style: 'destructive',
          onPress: async () => {
            setActing(`ce-${enrollmentId}`);
            try {
              await clientAPI.cancelFixedClassEnrollment(enrollmentId);
              Alert.alert('Listo', 'Inscripción cancelada.');
              load();
            } catch {
              Alert.alert('Error', 'No se pudo cancelar.');
            } finally {
              setActing(null);
            }
          },
        },
      ]
    );
  };

  const handleLeaveWaitlist = (waitlistId: number) => {
    Alert.alert('Lista de espera', '¿Salir de la lista de espera?', [
      { text: 'No', style: 'cancel' },
      {
        text: 'Salir',
        style: 'destructive',
        onPress: async () => {
          setActing(`wl-${waitlistId}`);
          try {
            await clientAPI.leaveFixedClassWaitlist(waitlistId);
            Alert.alert('Listo', 'Saliste de la lista.');
            load();
          } catch {
            Alert.alert('Error', 'No se pudo salir de la lista.');
          } finally {
            setActing(null);
          }
        },
      },
    ]);
  };

  if (loading) {
    return (
      <SafeAreaView style={styles.safe}>
        <LoadingSpinner fullScreen message="Cargando…" />
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={styles.safe} edges={['top']}>
      <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
        <Pressable onPress={() => router.back()} style={styles.backRow}>
          <Ionicons name="arrow-back" size={24} color={colors.text} />
          <Text style={styles.backText}>Volver</Text>
        </Pressable>

        <Text style={styles.title}>Mis clases fijas</Text>
        <Text style={styles.subtitle}>Inscripciones y lista de espera.</Text>

        <Text style={styles.sectionTitle}>Mis inscripciones</Text>
        {enrollments.length === 0 ? (
          <Text style={styles.muted}>No tenés inscripciones activas.</Text>
        ) : (
          enrollments.map((e) => (
            <Card key={e.id} style={styles.card}>
              <View style={styles.rowBetween}>
                <Text style={styles.strong}>{e.scheduleSetName ?? 'Clase'}</Text>
                <Text style={styles.status}>
                  {STATUS_LABEL[e.status ?? ''] ?? e.status ?? '—'}
                </Text>
              </View>
              <Text style={styles.meta}>
                Período: {formatDate(e.periodStart)} – {formatDate(e.periodEnd)}
                {e.sessionsRemaining != null ? ` · ${e.sessionsRemaining} clases restantes` : ''}
                {e.sessionsInPeriod != null && e.sessionsRemaining == null
                  ? ` · ${e.sessionsInPeriod} sesiones en el período`
                  : ''}
              </Text>
              <Button
                title="Cancelar inscripción"
                variant="outline"
                size="sm"
                disabled={acting !== null}
                onPress={() => handleCancelEnrollment(e.id)}
                style={styles.btn}
              />
            </Card>
          ))
        )}

        <Text style={[styles.sectionTitle, styles.sectionSp]}>Lista de espera (clases fijas)</Text>
        {waitlists.length === 0 ? (
          <Text style={styles.muted}>No estás en ninguna lista de espera.</Text>
        ) : (
          waitlists.map((w) => (
            <Card key={w.id} style={styles.card}>
              <Text style={styles.strong}>{w.scheduleSetName ?? 'Clase'}</Text>
              {w.desiredPeriodStart ? (
                <Text style={styles.meta}>Período deseado: {formatDate(w.desiredPeriodStart)}</Text>
              ) : null}
              <Button
                title="Salir de la lista"
                variant="outline"
                size="sm"
                disabled={acting !== null}
                onPress={() => handleLeaveWaitlist(w.id)}
                style={styles.btn}
              />
            </Card>
          ))
        )}

        <Text style={[styles.sectionTitle, styles.sectionSp]}>Inscribirse a una clase</Text>
        <Text style={styles.hint}>
          Podés buscar una empresa y anotarte si ofrece clases fijas. También podés ingresar el ID de
          empresa si lo conocés.
        </Text>
        <Button
          title="Buscar empresas"
          variant="secondary"
          fullWidth
          onPress={() => router.push('/(client)/(search)' as never)}
          style={styles.cta}
        />
        <View style={styles.inline}>
          <TextInput
            style={styles.input}
            placeholder="ID empresa"
            placeholderTextColor={colors.textTertiary}
            keyboardType="number-pad"
            value={companyIdInput}
            onChangeText={setCompanyIdInput}
          />
          <Button
            title={loadingAvailable ? '…' : 'Buscar clases'}
            onPress={loadAvailable}
            disabled={loadingAvailable}
            size="sm"
          />
        </View>
        {available.length > 0 && (
          <>
            {available.map((a) => (
              <Card key={a.scheduleSetId} style={styles.card}>
                <Text style={styles.strong}>{a.scheduleSetName}</Text>
                {a.professionalName ? (
                  <Text style={styles.meta}>Profesional: {a.professionalName}</Text>
                ) : null}
                {a.fixedClassMonthlyPrice != null ? (
                  <Text style={styles.meta}>
                    {a.fixedClassCurrency ?? ''} {Number(a.fixedClassMonthlyPrice).toLocaleString('es-AR')}
                    /mes
                  </Text>
                ) : null}
                {a.description ? (
                  <Text style={styles.desc} numberOfLines={4}>
                    {a.description}
                  </Text>
                ) : null}
                <Button
                  title={acting === `en-${a.scheduleSetId}` ? 'Inscribiendo…' : 'Inscribirme'}
                  disabled={acting !== null}
                  onPress={() => handleEnroll(a.scheduleSetId, Boolean(a.fixedClassTrialEnabled))}
                  style={styles.btn}
                />
              </Card>
            ))}
          </>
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
  sectionTitle: { ...typography.subtitle, color: colors.text, marginBottom: spacing.sm },
  sectionSp: { marginTop: spacing.xl },
  muted: { ...typography.bodySmall, color: colors.textTertiary, marginBottom: spacing.md },
  card: { marginBottom: spacing.md },
  rowBetween: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'flex-start', gap: spacing.sm },
  strong: { ...typography.subtitle, color: colors.text, flex: 1 },
  status: { ...typography.caption, color: colors.primary, fontWeight: '600' },
  meta: { ...typography.bodySmall, color: colors.textSecondary, marginTop: spacing.xs },
  desc: { ...typography.bodySmall, color: colors.text, marginTop: spacing.sm },
  btn: { marginTop: spacing.md },
  hint: { ...typography.bodySmall, color: colors.textSecondary, marginBottom: spacing.md },
  cta: { marginBottom: spacing.md },
  inline: { flexDirection: 'row', gap: spacing.sm, alignItems: 'center', marginBottom: spacing.lg },
  input: {
    flex: 1,
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: 8,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    ...typography.body,
    color: colors.text,
  },
});
