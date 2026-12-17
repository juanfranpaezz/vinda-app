import React, { useCallback, useEffect, useState } from 'react';
import { View, Text, StyleSheet, ScrollView, Pressable, Alert, RefreshControl } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useLocalSearchParams, useNavigation } from 'expo-router';
import { useAuth } from '../../../src/state/AuthContext';
import { clientAPI } from '../../../src/services/api/clientAPI';
import { Button, LoadingSpinner } from '../../../src/components/ui';
import { OverlayGridMobile } from '../../../src/components/coordination/OverlayGridMobile';
import { colors, typography, spacing, borderRadius } from '../../../src/theme';
import type { CoordSessionDTO, GroupProposalViewDTO, OvResponseDTO } from '../../../src/types/api';

function apiMsg(e: unknown): string {
  if (e && typeof e === 'object' && 'response' in e) {
    const d = (e as { response?: { data?: { message?: string } } }).response?.data;
    if (d?.message) return d.message;
  }
  return 'Error';
}

function normalizeTimeForApi(t: string) {
  const s = String(t).trim();
  if (s.length >= 8) return s.slice(0, 8);
  if (s.length === 5) return `${s}:00`;
  return s;
}

export default function CoordinationSessionScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const sessionId = Number(id);
  const navigation = useNavigation();
  const { user } = useAuth();
  const uid = user?.userId;

  const [session, setSession] = useState<CoordSessionDTO | null>(null);
  const [overlay, setOverlay] = useState<OvResponseDTO | null>(null);
  const [proposals, setProposals] = useState<GroupProposalViewDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);

  const load = useCallback(async () => {
    try {
      const s = await clientAPI.getCoordinationSession(sessionId, true);
      setSession(s);
      const [p] = await Promise.all([clientAPI.listCoordinationProposals(sessionId)]);
      setProposals(Array.isArray(p) ? p : []);
      const creator = s.creatorId === uid;
      const part = s.participants?.find((x) => x.userId === uid);
      const canOverlay = creator || part?.status === 'JOINED';
      if (canOverlay && s.status === 'OPEN') {
        try {
          const o = await clientAPI.getCoordinationOverlay(sessionId);
          setOverlay(o);
        } catch {
          setOverlay(null);
        }
      } else {
        setOverlay(null);
      }
    } catch {
      setSession(null);
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, [sessionId, uid]);

  useEffect(() => {
    load();
  }, [load]);

  useEffect(() => {
    navigation.setOptions({ title: session?.title || 'Sesion' });
  }, [navigation, session?.title]);

  const myPart = session?.participants?.find((p) => p.userId === uid);
  const isCreator = session && uid === session.creatorId;
  const open = session?.status === 'OPEN';
  const canPropose = Boolean(open && uid && (isCreator || myPart?.status === 'JOINED'));

  const handleSlotPress = useCallback(
    (p: { date: string; startTime: string; endTime: string; status: string }) => {
      if (!canPropose || p.status === 'BUSY') return;
      Alert.alert('Proponer horario', `${p.date} ${String(p.startTime).slice(0, 5)}–${String(p.endTime).slice(0, 5)}`, [
        { text: 'Cancelar', style: 'cancel' },
        {
          text: 'Enviar propuesta',
          onPress: async () => {
            try {
              await clientAPI.createCoordinationProposal(sessionId, {
                date: p.date,
                startTime: normalizeTimeForApi(p.startTime),
                endTime: normalizeTimeForApi(p.endTime),
              });
              Alert.alert('Listo', 'Propuesta enviada');
              load();
            } catch (e) {
              Alert.alert('Error', apiMsg(e));
            }
          },
        },
      ]);
    },
    [canPropose, sessionId, load]
  );

  const voteProposal = async (proposalId: number, response: 'ACCEPTED' | 'REJECTED') => {
    try {
      await clientAPI.respondCoordinationProposal(proposalId, { response });
      Alert.alert('Listo', response === 'ACCEPTED' ? 'Aceptaste la propuesta' : 'Rechazaste la propuesta');
      load();
    } catch (e) {
      Alert.alert('Error', apiMsg(e));
    }
  };

  const iMustVoteOn = (pr: GroupProposalViewDTO) => {
    if (pr.status !== 'PENDING' || uid == null) return false;
    const mine = pr.responses?.find((r) => r.userId === uid);
    return Boolean(mine && mine.response == null);
  };

  const join = async () => {
    try {
      await clientAPI.joinCoordinationSession(sessionId);
      Alert.alert('Listo', 'Te uniste');
      load();
    } catch (e) {
      Alert.alert('Error', apiMsg(e));
    }
  };

  const decline = async () => {
    try {
      await clientAPI.declineCoordinationSession(sessionId);
      Alert.alert('Listo', 'Invitacion rechazada');
      load();
    } catch (e) {
      Alert.alert('Error', apiMsg(e));
    }
  };

  const cancel = async () => {
    Alert.alert('Cancelar sesion', '¿Para todos?', [
      { text: 'No', style: 'cancel' },
      {
        text: 'Si',
        style: 'destructive',
        onPress: async () => {
          try {
            await clientAPI.cancelCoordinationSession(sessionId);
            load();
          } catch (e) {
            Alert.alert('Error', apiMsg(e));
          }
        },
      },
    ]);
  };

  const overlaySummary = () => {
    if (!overlay?.days?.length) return 'Sin datos';
    const d0 = overlay.days[0];
    const free = d0.slots.filter((x) => x.status === 'FREE').length;
    const flex = d0.slots.filter((x) => x.status === 'FLEXIBLE').length;
    const busy = d0.slots.filter((x) => x.status === 'BUSY').length;
    return `Primer dia ${d0.date}: libre ${free}, flexible ${flex}, ocupado ${busy} (slots 30 min)`;
  };

  if (loading || !session) {
    return (
      <SafeAreaView style={styles.center} edges={['bottom']}>
        {loading ? <LoadingSpinner /> : <Text style={styles.muted}>Sesion no encontrada</Text>}
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={styles.safe} edges={['bottom']}>
      <ScrollView
        contentContainerStyle={styles.scroll}
        refreshControl={<RefreshControl refreshing={refreshing} onRefresh={() => { setRefreshing(true); load(); }} />}
      >
        <Text style={styles.meta}>
          {session.dateRangeStart} a {session.dateRangeEnd} · {session.status}
        </Text>
        {myPart?.status === 'INVITED' && open && (
          <View style={styles.banner}>
            <Button title="Unirme" onPress={join} />
            <View style={{ height: 8 }} />
            <Button title="Rechazar invitacion" onPress={decline} variant="outline" />
          </View>
        )}
        {isCreator && open && (
          <Pressable onPress={cancel} style={styles.danger}>
            <Text style={styles.dangerText}>Cancelar sesion</Text>
          </Pressable>
        )}
        <Text style={styles.h2}>Participantes</Text>
        <Text style={styles.line}>{session.creatorName} (organizador)</Text>
        {session.participants?.map((p) => (
          <Text key={p.userId} style={styles.line}>
            {p.userName} — {p.status}
          </Text>
        ))}
        <Text style={styles.h2}>Superposicion</Text>
        <Text style={styles.muted}>{overlay ? overlaySummary() : 'Unite para ver el mapa de disponibilidad.'}</Text>
        {overlay && open ? (
          <OverlayGridMobile
            overlay={overlay}
            onSlotPress={handleSlotPress}
            readOnly={!canPropose}
          />
        ) : null}
        <Text style={styles.h2}>Propuestas</Text>
        {proposals.length === 0 ? (
          <Text style={styles.muted}>Ninguna aun.</Text>
        ) : (
          proposals.map((pr) => (
            <View key={pr.id} style={styles.card}>
              <Text style={styles.prTitle}>
                {pr.proposedByName} {pr.date} {String(pr.startTime).slice(0, 5)} — {pr.status}
              </Text>
              {pr.responses?.map((r) => (
                <Text key={r.userId} style={styles.small}>
                  {r.userName}: {r.response ?? 'pendiente'}
                </Text>
              ))}
              {iMustVoteOn(pr) ? (
                <View style={styles.voteRow}>
                  <Button title="Aceptar" size="sm" onPress={() => voteProposal(pr.id, 'ACCEPTED')} />
                  <View style={{ width: 8 }} />
                  <Button title="Rechazar" size="sm" variant="outline" onPress={() => voteProposal(pr.id, 'REJECTED')} />
                </View>
              ) : null}
            </View>
          ))
        )}
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1, backgroundColor: colors.background },
  center: { flex: 1, justifyContent: 'center', alignItems: 'center' },
  scroll: { padding: spacing.md, paddingBottom: spacing.xl },
  meta: { ...typography.caption, color: colors.textSecondary, marginBottom: spacing.md },
  banner: { marginBottom: spacing.md },
  danger: { padding: spacing.sm, marginBottom: spacing.md },
  dangerText: { color: colors.error, fontWeight: '600' },
  h2: { ...typography.body, fontWeight: '700', marginTop: spacing.md },
  line: { ...typography.body, marginTop: 4 },
  muted: { ...typography.caption, color: colors.textSecondary, marginTop: 4 },
  card: {
    borderWidth: 1,
    borderColor: colors.borderLight,
    borderRadius: 8,
    padding: spacing.sm,
    marginTop: spacing.sm,
  },
  prTitle: { fontWeight: '600' },
  small: { fontSize: 12, color: colors.textSecondary, marginTop: 2 },
  voteRow: { flexDirection: 'row', marginTop: spacing.sm, alignItems: 'center' },
});
