import React, { useCallback, useEffect, useState } from 'react';
import { View, Text, StyleSheet, ScrollView, Pressable, TextInput, Alert, KeyboardAvoidingView, Platform } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter, useNavigation } from 'expo-router';
import { clientAPI } from '../../../src/services/api/clientAPI';
import { Button, LoadingSpinner } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';
import type { FriendResponseDTO } from '../../../src/types/api';

const MAX = 7;

export default function CreateCoordinationScreen() {
  const router = useRouter();
  const navigation = useNavigation();
  const [friends, setFriends] = useState<FriendResponseDTO[]>([]);
  const [pick, setPick] = useState<Set<number>>(new Set());
  const [title, setTitle] = useState('');
  const [start, setStart] = useState('');
  const [end, setEnd] = useState('');
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    navigation.setOptions({ title: 'Nueva coordinación' });
  }, [navigation]);

  const loadFriends = useCallback(async () => {
    try {
      const f = await clientAPI.getFriends();
      setFriends(Array.isArray(f) ? f : []);
    } catch {
      setFriends([]);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const t = new Date().toISOString().slice(0, 10);
    setStart(t);
    setEnd(t);
    loadFriends();
  }, [loadFriends]);

  const toggle = (id: number) => {
    const n = new Set(pick);
    if (n.has(id)) n.delete(id);
    else if (n.size < MAX) n.add(id);
    setPick(n);
  };

  const submit = async () => {
    const ids = Array.from(pick);
    if (!ids.length) {
      Alert.alert('Elegí amigos', 'Necesitás al menos un amigo.');
      return;
    }
    if (!start || !end) {
      Alert.alert('Fechas', 'Completá el rango.');
      return;
    }
    setSaving(true);
    try {
      const created = await clientAPI.createCoordinationSession({
        friendUserIds: ids,
        dateRangeStart: start,
        dateRangeEnd: end,
        title: title.trim() || undefined,
      });
      router.replace(`/(client)/(coordination)/${created.id}`);
    } catch (e: unknown) {
      const msg =
        e && typeof e === 'object' && 'response' in e
          ? String((e as { response?: { data?: { message?: string } } }).response?.data?.message ?? 'Error')
          : 'Error';
      Alert.alert('Error', msg);
    } finally {
      setSaving(false);
    }
  };

  if (loading) {
    return (
      <SafeAreaView style={styles.center} edges={['bottom']}>
        <LoadingSpinner />
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={styles.safe} edges={['bottom']}>
      <KeyboardAvoidingView
        behavior={Platform.OS === 'ios' ? 'padding' : 'height'}
        style={styles.flex}
      >
      <ScrollView contentContainerStyle={styles.scroll}>
        <Text style={styles.label}>Título (opcional)</Text>
        <TextInput style={styles.input} value={title} onChangeText={setTitle} placeholder="Ej. Paddle sábado" />
        <Text style={styles.label}>Desde</Text>
        <TextInput style={styles.input} value={start} onChangeText={setStart} placeholder="YYYY-MM-DD" />
        <Text style={styles.label}>Hasta</Text>
        <TextInput style={styles.input} value={end} onChangeText={setEnd} placeholder="YYYY-MM-DD" />
        <Text style={styles.label}>Amigos (máx. {MAX})</Text>
        {friends.length === 0 ? (
          <Text style={styles.hint}>Agregá amigos primero.</Text>
        ) : (
          friends.map((f) => (
            <Pressable key={f.friendshipId} style={styles.row} onPress={() => toggle(f.friendUserId)}>
              <Text style={{ fontSize: 18 }}>{pick.has(f.friendUserId) ? '☑' : '☐'}</Text>
              <View style={{ flex: 1 }}>
                <Text style={styles.name}>{f.friendName}</Text>
                <Text style={styles.email}>{f.friendEmail}</Text>
              </View>
            </Pressable>
          ))
        )}
        <Button title={saving ? 'Creando…' : 'Crear sesión'} onPress={submit} disabled={saving} />
      </ScrollView>
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1, backgroundColor: colors.background },
  flex: { flex: 1 },
  center: { flex: 1, justifyContent: 'center', alignItems: 'center' },
  scroll: { padding: spacing.md, paddingBottom: spacing.xl, gap: spacing.sm },
  label: { ...typography.caption, fontWeight: '600', marginTop: spacing.sm },
  input: {
    borderWidth: 1,
    borderColor: colors.borderLight,
    borderRadius: 8,
    padding: 10,
    backgroundColor: colors.surface,
  },
  row: { flexDirection: 'row', alignItems: 'center', gap: 10, paddingVertical: 8 },
  name: { ...typography.body, fontWeight: '600' },
  email: { ...typography.caption, color: colors.textSecondary },
  hint: { ...typography.caption, color: colors.textSecondary, marginBottom: spacing.md },
});
