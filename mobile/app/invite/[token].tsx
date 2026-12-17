import React, { useEffect, useState, useCallback } from 'react';
import { View, Text, StyleSheet, Pressable, ScrollView } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { useAuth } from '../../src/state/AuthContext';
import { clientAPI } from '../../src/services/api/clientAPI';
import { secureStorage } from '../../src/services/storage/secureStorage';
import { Button, LoadingSpinner } from '../../src/components/ui';
import { colors, typography, spacing } from '../../src/theme';
import type { FriendInviteResolveDTO } from '../../src/types/api';

export default function InviteTokenScreen() {
  const { token } = useLocalSearchParams<{ token: string }>();
  const router = useRouter();
  const { isAuthenticated } = useAuth();
  const [data, setData] = useState<FriendInviteResolveDTO | null>(null);
  const [loading, setLoading] = useState(true);
  const [accepting, setAccepting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    if (!token || typeof token !== 'string') {
      setData({ valid: false, reason: 'not_found' });
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const res = await clientAPI.resolveInviteToken(token);
      setData(res);
    } catch {
      setData({ valid: false, reason: 'not_found' });
    } finally {
      setLoading(false);
    }
  }, [token]);

  useEffect(() => {
    load();
  }, [load]);

  const goLogin = async () => {
    if (token && typeof token === 'string') {
      await secureStorage.setPendingFriendInvite(token);
    }
    router.replace('/(auth)/login');
  };

  const accept = async () => {
    if (!token || typeof token !== 'string') return;
    setAccepting(true);
    setError(null);
    try {
      await clientAPI.acceptInviteToken(token);
      router.replace('/(client)/(friends)');
    } catch (e: unknown) {
      const msg =
        e && typeof e === 'object' && 'response' in e
          ? String((e as { response?: { data?: { message?: string } } }).response?.data?.message)
          : 'No se pudo aceptar';
      setError(msg || 'No se pudo aceptar');
    } finally {
      setAccepting(false);
    }
  };

  if (loading || !data) {
    return (
      <SafeAreaView style={styles.safe}>
        <View style={styles.center}>
          <LoadingSpinner />
          <Text style={styles.muted}>Cargando invitación…</Text>
        </View>
      </SafeAreaView>
    );
  }

  const invalid = !data.valid;
  const reasonText =
    data.reason === 'expired'
      ? 'Este enlace expiró.'
      : data.reason === 'used'
        ? 'Este enlace ya fue usado.'
        : 'Invitación no válida.';

  return (
    <SafeAreaView style={styles.safe}>
      <ScrollView contentContainerStyle={styles.scroll}>
        <Text style={styles.brand}>VINDA</Text>
        <Text style={styles.title}>Invitación de amistad</Text>

        {invalid ? (
          <>
            <Text style={styles.sub}>{reasonText}</Text>
            <Button title="Ir a iniciar sesión" onPress={goLogin} fullWidth style={styles.btn} />
          </>
        ) : (
          <>
            <Text style={styles.sub}>
              <Text style={styles.bold}>{data.creatorName || 'Alguien'}</Text> te invita a conectar en VINDA.
            </Text>
            {!isAuthenticated ? (
              <Button title="Iniciar sesión para aceptar" onPress={goLogin} fullWidth style={styles.btn} />
            ) : (
              <>
                {error ? <Text style={styles.err}>{error}</Text> : null}
                <Button
                  title="Agregar como amigo/a"
                  onPress={accept}
                  loading={accepting}
                  fullWidth
                  style={styles.btn}
                />
              </>
            )}
          </>
        )}

        <Pressable
          onPress={() => {
            if (router.canGoBack()) router.back();
            else router.replace('/(client)/(home)');
          }}
          style={styles.back}
        >
          <Text style={styles.backText}>Cerrar</Text>
        </Pressable>
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1, backgroundColor: colors.background },
  scroll: { padding: spacing.xl, paddingTop: spacing.xxxl },
  center: { flex: 1, justifyContent: 'center', alignItems: 'center', gap: spacing.md },
  brand: {
    ...typography.h1,
    color: colors.primary,
    textAlign: 'center',
    letterSpacing: 2,
    marginBottom: spacing.lg,
  },
  title: { ...typography.h2, color: colors.text, textAlign: 'center', marginBottom: spacing.md },
  sub: { ...typography.body, color: colors.textSecondary, textAlign: 'center', marginBottom: spacing.xl },
  bold: { fontWeight: '700', color: colors.text },
  btn: { marginTop: spacing.sm },
  muted: { ...typography.bodySmall, color: colors.textSecondary },
  err: { color: colors.error, textAlign: 'center', marginBottom: spacing.sm },
  back: { marginTop: spacing.xl, alignSelf: 'center', padding: spacing.md },
  backText: { ...typography.bodySmall, color: colors.primary },
});
