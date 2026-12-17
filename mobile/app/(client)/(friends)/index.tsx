import React, { useState, useCallback, useEffect, useRef, useLayoutEffect } from 'react';
import {
  View,
  Text,
  StyleSheet,
  TextInput,
  ScrollView,
  RefreshControl,
  Modal,
  Pressable,
  Alert,
  Share,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useNavigation, useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { clientAPI } from '../../../src/services/api/clientAPI';
import { Button, Card, LoadingSpinner, EmptyState } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';
import type {
  FriendResponseDTO,
  FriendRequestResponseDTO,
  FriendshipPrivacyLevel,
  FriendSearchResultDTO,
} from '../../../src/types/api';

function apiMessage(e: unknown): string {
  if (e && typeof e === 'object' && 'response' in e) {
    const d = (e as { response?: { data?: { message?: string } } }).response?.data;
    if (d?.message) return d.message;
  }
  return 'Algo salió mal';
}

const PRIVACY_LABELS: Record<FriendshipPrivacyLevel, string> = {
  FREE_BUSY: 'Solo libre / ocupado',
  PRIORITY_ONLY: '+ fijo / flexible',
  FULL: 'Detalles de eventos',
};

export default function FriendsScreen() {
  const navigation = useNavigation();
  const router = useRouter();
  const [friends, setFriends] = useState<FriendResponseDTO[]>([]);
  const [incoming, setIncoming] = useState<FriendRequestResponseDTO[]>([]);
  const [outgoing, setOutgoing] = useState<FriendRequestResponseDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [searchQ, setSearchQ] = useState('');
  const [searchHits, setSearchHits] = useState<FriendSearchResultDTO[]>([]);
  const [searching, setSearching] = useState(false);
  const searchTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const [detail, setDetail] = useState<FriendResponseDTO | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);

  const loadAll = useCallback(async () => {
    try {
      const [f, inc, out] = await Promise.all([
        clientAPI.getFriends(),
        clientAPI.getIncomingFriendRequests(),
        clientAPI.getOutgoingFriendRequests(),
      ]);
      setFriends(Array.isArray(f) ? f : []);
      setIncoming(Array.isArray(inc) ? inc : []);
      setOutgoing(Array.isArray(out) ? out : []);
    } catch {
      setFriends([]);
      setIncoming([]);
      setOutgoing([]);
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    loadAll();
  }, [loadAll]);

  const onRefresh = useCallback(() => {
    setRefreshing(true);
    loadAll();
  }, [loadAll]);

  const onInviteLink = useCallback(async () => {
    try {
      const { url } = await clientAPI.generateFriendInviteLink();
      Alert.alert('Invitación', url, [
        {
          text: 'Compartir',
          onPress: () =>
            Share.share({ message: `Sumate como amigo/a en VINDA: ${url}` }).catch(() => {}),
        },
        { text: 'OK', style: 'cancel' },
      ]);
    } catch (e) {
      Alert.alert('Error', apiMessage(e));
    }
  }, []);

  useLayoutEffect(() => {
    navigation.setOptions({
      headerRight: () => (
        <Pressable onPress={onInviteLink} style={styles.headerBtn} hitSlop={8}>
          <Ionicons name="person-add-outline" size={24} color={colors.primary} />
        </Pressable>
      ),
    });
  }, [navigation, onInviteLink]);

  useEffect(() => {
    if (searchTimer.current) clearTimeout(searchTimer.current);
    const q = searchQ.trim();
    if (q.length < 2) {
      setSearchHits([]);
      setSearching(false);
      return;
    }
    setSearching(true);
    searchTimer.current = setTimeout(async () => {
      try {
        const res = await clientAPI.searchFriendUsers(q);
        setSearchHits(Array.isArray(res) ? res : []);
      } catch {
        setSearchHits([]);
      } finally {
        setSearching(false);
      }
    }, 400);
    return () => {
      if (searchTimer.current) clearTimeout(searchTimer.current);
    };
  }, [searchQ]);

  const sendRequest = async (userId: number) => {
    setBusyId(`add-${userId}`);
    try {
      await clientAPI.sendFriendRequest({ targetUserId: userId });
      Alert.alert('Listo', 'Solicitud enviada');
      loadAll();
      setSearchQ('');
      setSearchHits([]);
    } catch (e) {
      Alert.alert('Error', apiMessage(e));
    } finally {
      setBusyId(null);
    }
  };

  const promptAccept = (row: FriendRequestResponseDTO) => {
    Alert.alert('Aceptar solicitud', '¿Qué compartís con ' + row.otherUserName + '?', [
      { text: 'Cancelar', style: 'cancel' },
      {
        text: PRIVACY_LABELS.FREE_BUSY,
        onPress: () => doAccept(row.friendshipId, 'FREE_BUSY'),
      },
      {
        text: PRIVACY_LABELS.PRIORITY_ONLY,
        onPress: () => doAccept(row.friendshipId, 'PRIORITY_ONLY'),
      },
      {
        text: PRIVACY_LABELS.FULL,
        onPress: () => doAccept(row.friendshipId, 'FULL'),
      },
    ]);
  };

  const doAccept = async (friendshipId: number, privacyLevel: FriendshipPrivacyLevel) => {
    setBusyId(`acc-${friendshipId}`);
    try {
      await clientAPI.acceptFriendRequest(friendshipId, { privacyLevel });
      await loadAll();
    } catch (e) {
      Alert.alert('Error', apiMessage(e));
    } finally {
      setBusyId(null);
    }
  };

  const doReject = (friendshipId: number) => {
    Alert.alert('Rechazar', '¿Rechazar esta solicitud?', [
      { text: 'No', style: 'cancel' },
      {
        text: 'Sí',
        style: 'destructive',
        onPress: async () => {
          setBusyId(`rej-${friendshipId}`);
          try {
            await clientAPI.rejectFriendRequest(friendshipId);
            await loadAll();
          } catch (e) {
            Alert.alert('Error', apiMessage(e));
          } finally {
            setBusyId(null);
          }
        },
      },
    ]);
  };

  const doRemove = (f: FriendResponseDTO) => {
    Alert.alert('Quitar amigo', `¿Eliminar a ${f.friendName}?`, [
      { text: 'Cancelar', style: 'cancel' },
      {
        text: 'Eliminar',
        style: 'destructive',
        onPress: async () => {
          setBusyId(`rm-${f.friendshipId}`);
          try {
            await clientAPI.removeFriend(f.friendshipId);
            setDetail(null);
            await loadAll();
          } catch (e) {
            Alert.alert('Error', apiMessage(e));
          } finally {
            setBusyId(null);
          }
        },
      },
    ]);
  };

  const doBlock = (f: FriendResponseDTO) => {
    Alert.alert('Bloquear', `¿Bloquear a ${f.friendName}?`, [
      { text: 'Cancelar', style: 'cancel' },
      {
        text: 'Bloquear',
        style: 'destructive',
        onPress: async () => {
          setBusyId(`blk-${f.friendshipId}`);
          try {
            await clientAPI.blockFriend(f.friendshipId);
            setDetail(null);
            await loadAll();
          } catch (e) {
            Alert.alert('Error', apiMessage(e));
          } finally {
            setBusyId(null);
          }
        },
      },
    ]);
  };

  const changePrivacy = (f: FriendResponseDTO, level: FriendshipPrivacyLevel) => {
    if (f.myPrivacyLevel === level) return;
    Alert.alert('Privacidad', `¿Guardar “${PRIVACY_LABELS[level]}”?`, [
      { text: 'Cancelar', style: 'cancel' },
      {
        text: 'Guardar',
        onPress: async () => {
          setBusyId(`pr-${f.friendshipId}`);
          try {
            await clientAPI.updateFriendPrivacy(f.friendshipId, { privacyLevel: level });
            setDetail((prev) =>
              prev && prev.friendshipId === f.friendshipId ? { ...prev, myPrivacyLevel: level } : prev
            );
            await loadAll();
          } catch (e) {
            Alert.alert('Error', apiMessage(e));
          } finally {
            setBusyId(null);
          }
        },
      },
    ]);
  };

  if (loading) {
    return <LoadingSpinner fullScreen message="Cargando amigos…" />;
  }

  return (
    <SafeAreaView style={styles.safe} edges={['bottom']}>
      <ScrollView
        refreshControl={<RefreshControl refreshing={refreshing} onRefresh={onRefresh} />}
        contentContainerStyle={styles.scroll}
      >
        <Pressable
          style={styles.coordCta}
          onPress={() => router.push('/(client)/(coordination)')}
        >
          <Ionicons name="calendar-outline" size={22} color={colors.primary} />
          <Text style={styles.coordCtaText}>Buscar hueco con amigos</Text>
          <Ionicons name="chevron-forward" size={20} color={colors.textSecondary} />
        </Pressable>
        <TextInput
          style={styles.search}
          placeholder="Buscar por nombre o email (mín. 2)…"
          placeholderTextColor={colors.textTertiary}
          value={searchQ}
          onChangeText={setSearchQ}
        />
        {searching ? <Text style={styles.hint}>Buscando…</Text> : null}
        {searchHits.length > 0 && (
          <View style={styles.block}>
            {searchHits.map((u) => (
              <Card key={u.userId} style={styles.rowCard}>
                <View style={styles.rowBetween}>
                  <View style={{ flex: 1 }}>
                    <Text style={styles.name}>{u.fullName}</Text>
                    <Text style={styles.meta}>
                      {u.isFriend ? 'Ya es amigo' : u.hasPendingRequest ? 'Pendiente' : ''}
                    </Text>
                  </View>
                  {!u.isFriend && !u.hasPendingRequest && (
                    <Button
                      title="Agregar"
                      variant="outline"
                      onPress={() => sendRequest(u.userId)}
                      loading={busyId === `add-${u.userId}`}
                    />
                  )}
                </View>
              </Card>
            ))}
          </View>
        )}

        <Text style={styles.section}>Solicitudes ({incoming.length})</Text>
        {incoming.length === 0 ? (
          <Text style={styles.empty}>No tenés solicitudes entrantes.</Text>
        ) : (
          incoming.map((r) => (
            <Card key={r.friendshipId} style={styles.rowCard}>
              <Text style={styles.name}>{r.otherUserName}</Text>
              <Text style={styles.meta}>{r.otherUserEmail}</Text>
              <View style={styles.actions}>
                <Button
                  title="Aceptar"
                  onPress={() => promptAccept(r)}
                  loading={busyId === `acc-${r.friendshipId}`}
                  style={styles.actionBtn}
                />
                <Button
                  title="Rechazar"
                  variant="outline"
                  onPress={() => doReject(r.friendshipId)}
                  loading={busyId === `rej-${r.friendshipId}`}
                  style={styles.actionBtn}
                />
              </View>
            </Card>
          ))
        )}

        <Text style={styles.section}>Mis amigos ({friends.length})</Text>
        {friends.length === 0 ? (
          <EmptyState
            title="Sin amigos todavía"
            message="Buscá personas o compartí tu enlace desde el ícono +"
          />
        ) : (
          friends.map((f) => (
            <Card key={f.friendshipId} onPress={() => setDetail(f)} style={styles.rowCard}>
              <View style={styles.rowBetween}>
                <View>
                  <Text style={styles.name}>{f.friendName}</Text>
                  <Text style={styles.meta}>{PRIVACY_LABELS[f.myPrivacyLevel]}</Text>
                </View>
                <Ionicons name="chevron-forward" size={20} color={colors.textTertiary} />
              </View>
            </Card>
          ))
        )}

        <Text style={styles.section}>Enviadas ({outgoing.length})</Text>
        {outgoing.length === 0 ? (
          <Text style={styles.empty}>No hay solicitudes enviadas pendientes.</Text>
        ) : (
          outgoing.map((r) => (
            <Card key={r.friendshipId} style={styles.rowCard}>
              <Text style={styles.name}>{r.otherUserName}</Text>
              <Text style={styles.meta}>Esperando respuesta</Text>
            </Card>
          ))
        )}
      </ScrollView>

      <Modal visible={!!detail} animationType="slide" transparent onRequestClose={() => setDetail(null)}>
        <Pressable style={styles.modalOverlay} onPress={() => setDetail(null)}>
          <Pressable style={styles.modalSheet} onPress={(e) => e.stopPropagation()}>
            {detail ? (
              <>
                <Text style={styles.modalTitle}>{detail.friendName}</Text>
                <Text style={styles.modalSub}>{detail.friendEmail}</Text>
                <Text style={styles.sectionSmall}>Tu privacidad con esta persona</Text>
                {(Object.keys(PRIVACY_LABELS) as FriendshipPrivacyLevel[]).map((lvl) => (
                  <Pressable
                    key={lvl}
                    style={[styles.privacyRow, detail.myPrivacyLevel === lvl && styles.privacyRowOn]}
                    onPress={() => changePrivacy(detail, lvl)}
                  >
                    <Text style={styles.privacyText}>{PRIVACY_LABELS[lvl]}</Text>
                    {detail.myPrivacyLevel === lvl ? (
                      <Ionicons name="checkmark-circle" size={20} color={colors.primary} />
                    ) : null}
                  </Pressable>
                ))}
                <Button
                  title="Quitar amistad"
                  variant="outline"
                  onPress={() => doRemove(detail)}
                  loading={busyId === `rm-${detail.friendshipId}`}
                  style={styles.modalBtn}
                />
                <Button
                  title="Bloquear"
                  variant="outline"
                  onPress={() => doBlock(detail)}
                  loading={busyId === `blk-${detail.friendshipId}`}
                  style={styles.modalBtn}
                />
                <Button title="Cerrar" variant="outline" onPress={() => setDetail(null)} />
              </>
            ) : null}
          </Pressable>
        </Pressable>
      </Modal>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1, backgroundColor: colors.background },
  scroll: { padding: spacing.lg, paddingBottom: spacing.xxxl },
  coordCta: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    padding: spacing.md,
    marginBottom: spacing.md,
    backgroundColor: colors.surface,
    borderRadius: 10,
    borderWidth: 1,
    borderColor: colors.borderLight,
  },
  coordCtaText: { ...typography.body, fontWeight: '600', color: colors.primary, flex: 1 },
  headerBtn: { marginRight: spacing.md, padding: spacing.xs },
  search: {
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: 10,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    ...typography.body,
    color: colors.text,
    marginBottom: spacing.sm,
  },
  hint: { ...typography.bodySmall, color: colors.textSecondary, marginBottom: spacing.sm },
  section: { ...typography.subtitle, color: colors.text, marginTop: spacing.lg, marginBottom: spacing.sm },
  sectionSmall: { ...typography.body, fontWeight: '600', marginTop: spacing.md, marginBottom: spacing.sm },
  empty: { ...typography.bodySmall, color: colors.textSecondary, marginBottom: spacing.md },
  rowCard: { marginBottom: spacing.sm, paddingVertical: spacing.md },
  rowBetween: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: spacing.sm },
  name: { ...typography.subtitle, color: colors.text },
  meta: { ...typography.bodySmall, color: colors.textSecondary, marginTop: 2 },
  actions: { flexDirection: 'row', gap: spacing.sm, marginTop: spacing.md },
  actionBtn: { flex: 1 },
  block: { marginBottom: spacing.md },
  modalOverlay: {
    flex: 1,
    backgroundColor: colors.overlay,
    justifyContent: 'flex-end',
  },
  modalSheet: {
    backgroundColor: colors.surface,
    borderTopLeftRadius: 16,
    borderTopRightRadius: 16,
    padding: spacing.xl,
    paddingBottom: spacing.xxxl,
  },
  modalTitle: { ...typography.h2, color: colors.text },
  modalSub: { ...typography.bodySmall, color: colors.textSecondary, marginBottom: spacing.md },
  privacyRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingVertical: spacing.md,
    borderBottomWidth: 1,
    borderBottomColor: colors.borderLight,
  },
  privacyRowOn: { backgroundColor: colors.backgroundSecondary },
  privacyText: { ...typography.body, color: colors.text, flex: 1 },
  modalBtn: { marginTop: spacing.sm },
});
