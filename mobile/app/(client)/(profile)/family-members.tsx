import React, { useState, useCallback, useEffect } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  Pressable,
  TextInput,
  Alert,
  Switch,
  Modal,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { clientAPI } from '../../../src/services/api/clientAPI';
import { Button, Card, LoadingSpinner } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';
import type {
  FamilyMemberResponseDTO,
  IncomingFamilyRequestDTO,
  FamilyRelationshipStatus,
} from '../../../src/types/api';

const REL_SPANISH: Record<string, string> = {
  CHILD: 'Hijo/a',
  PARENT: 'Padre/madre',
  SIBLING: 'Hermano/a',
  SPOUSE: 'Cónyuge/pareja',
  GRANDPARENT: 'Abuelo/a',
  DEPENDENT: 'Dependiente',
  OTHER: 'Otra',
};

function statusIncomingLabel(s: FamilyRelationshipStatus): string {
  switch (s) {
    case 'PENDING':
      return 'Pendiente de tu respuesta';
    case 'ACCEPTED':
      return 'Aceptada';
    case 'REJECTED':
      return 'Rechazada';
    case 'REVOKED':
      return 'Revocada';
    default:
      return String(s);
  }
}

function statusMemberLabel(s?: FamilyRelationshipStatus | null): string {
  if (!s) return '';
  if (s === 'DIRECT') return 'Activo';
  return statusIncomingLabel(s);
}

export default function FamilyMembersScreen() {
  const router = useRouter();
  const [members, setMembers] = useState<FamilyMemberResponseDTO[]>([]);
  const [incoming, setIncoming] = useState<IncomingFamilyRequestDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [acting, setActing] = useState<string | null>(null);

  const [name, setName] = useState('');
  const [surname, setSurname] = useState('');
  const [email, setEmail] = useState('');
  const [phone, setPhone] = useState('');
  const [isMinor, setIsMinor] = useState(false);
  const [isDependent, setIsDependent] = useState(true);

  const [editModal, setEditModal] = useState<FamilyMemberResponseDTO | null>(null);
  const [editName, setEditName] = useState('');
  const [editSurname, setEditSurname] = useState('');
  const [editPhone, setEditPhone] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [m, inc] = await Promise.all([
        clientAPI.getFamilyMembers(),
        clientAPI.getIncomingFamilyRequests(),
      ]);
      setMembers(Array.isArray(m) ? m : []);
      setIncoming(Array.isArray(inc) ? inc : []);
    } catch {
      setMembers([]);
      setIncoming([]);
      Alert.alert('Error', 'No se pudieron cargar familiares o solicitudes.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const openEdit = (fm: FamilyMemberResponseDTO) => {
    setEditName(fm.name ?? '');
    setEditSurname(fm.surname ?? '');
    setEditPhone(fm.phone ?? '');
    setEditModal(fm);
  };

  const saveEdit = async () => {
    if (!editModal) return;
    setActing(`edit-${editModal.id}`);
    try {
      await clientAPI.updateFamilyMember(editModal.id, {
        name: editName.trim() || undefined,
        surname: editSurname.trim() || undefined,
        phone: editPhone.trim() || undefined,
      });
      setEditModal(null);
      Alert.alert('Listo', 'Datos actualizados.');
      load();
    } catch {
      Alert.alert('Error', 'No se pudo guardar.');
    } finally {
      setActing(null);
    }
  };

  const confirmDelete = (fm: FamilyMemberResponseDTO) => {
    Alert.alert(
      'Eliminar familiar',
      `¿Quitar a ${fm.fullName ?? fm.name ?? 'este familiar'} de tu lista?`,
      [
        { text: 'Cancelar', style: 'cancel' },
        {
          text: 'Eliminar',
          style: 'destructive',
          onPress: async () => {
            setActing(`del-${fm.id}`);
            try {
              await clientAPI.deleteFamilyMember(fm.id);
              Alert.alert('Listo', 'Familiar eliminado.');
              load();
            } catch {
              Alert.alert('Error', 'No se pudo eliminar.');
            } finally {
              setActing(null);
            }
          },
        },
      ]
    );
  };

  const handleCreate = async () => {
    if (!name.trim() && !email.trim()) {
      Alert.alert('Datos', 'Completá al menos el nombre o el email del familiar.');
      return;
    }
    setActing('create');
    try {
      await clientAPI.createFamilyMember({
        name: name.trim() || undefined,
        surname: surname.trim() || undefined,
        email: email.trim() || undefined,
        phone: phone.trim() || undefined,
        isMinor,
        isDependent,
        relationship: 'OTHER',
      });
      setName('');
      setSurname('');
      setEmail('');
      setPhone('');
      setIsMinor(false);
      setIsDependent(true);
      Alert.alert('Listo', 'Familiar agregado.');
      load();
    } catch (e: unknown) {
      const msg =
        e && typeof e === 'object' && 'response' in e
          ? String((e as { response?: { data?: { message?: string } } }).response?.data?.message)
          : '';
      Alert.alert('Error', msg || 'No se pudo crear el familiar.');
    } finally {
      setActing(null);
    }
  };

  const handleAccept = async (id: number, fullManagement: boolean) => {
    setActing(`acc-${id}`);
    try {
      await clientAPI.acceptFamilyTutorRequest(id, {
        allowManagement: fullManagement,
        privateMode: false,
      });
      Alert.alert('Listo', 'Solicitud aceptada.');
      load();
    } catch {
      Alert.alert('Error', 'No se pudo aceptar.');
    } finally {
      setActing(null);
    }
  };

  const handleRejectIncoming = (id: number) => {
    Alert.alert('Rechazar', '¿Rechazar esta solicitud de tutela?', [
      { text: 'Cancelar', style: 'cancel' },
      {
        text: 'Rechazar',
        style: 'destructive',
        onPress: async () => {
          setActing(`rej-${id}`);
          try {
            await clientAPI.rejectFamilyTutorRequest(id);
            load();
          } catch {
            Alert.alert('Error', 'No se pudo rechazar.');
          } finally {
            setActing(null);
          }
        },
      },
    ]);
  };

  const handleRevoke = (id: number) => {
    Alert.alert('Revocar acceso', '¿Revocar el acceso de este tutor?', [
      { text: 'Cancelar', style: 'cancel' },
      {
        text: 'Revocar',
        style: 'destructive',
        onPress: async () => {
          setActing(`rev-${id}`);
          try {
            await clientAPI.revokeFamilyTutorAccess(id);
            load();
          } catch {
            Alert.alert('Error', 'No se pudo revocar.');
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
        <LoadingSpinner fullScreen message="Cargando familiares…" />
      </SafeAreaView>
    );
  }

  const pendingIncoming = incoming.filter((r) => r.status === 'PENDING');
  const otherIncoming = incoming.filter((r) => r.status !== 'PENDING');

  return (
    <SafeAreaView style={styles.safe} edges={['top']}>
      <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
        <Pressable onPress={() => router.back()} style={styles.backRow}>
          <Ionicons name="arrow-back" size={24} color={colors.text} />
          <Text style={styles.backText}>Volver</Text>
        </Pressable>

        <Text style={styles.title}>Mis familiares</Text>
        <Text style={styles.subtitle}>
          Gestioná dependientes y respondé solicitudes de tutela (misma lógica que la web).
        </Text>

        {pendingIncoming.length > 0 ? (
          <View style={styles.section}>
            <Text style={styles.sectionTitle}>Solicitudes pendientes</Text>
            {pendingIncoming.map((r) => {
              const busy = !!acting;
              return (
                <Card key={r.tutorRelationId} style={styles.card}>
                  <Text style={styles.cardTitle}>{r.tutorName ?? 'Tutor'}</Text>
                  <Text style={styles.meta}>{r.tutorEmail}</Text>
                  <Text style={styles.bodySmall}>
                    Te registró como: {r.registeredName ?? '—'}
                    {r.relationship ? ` · ${REL_SPANISH[r.relationship] ?? r.relationship}` : ''}
                  </Text>
                  <View style={styles.actionsCol}>
                    <Button
                      title={busy ? '…' : 'Aceptar (gestión completa)'}
                      onPress={() => handleAccept(r.tutorRelationId, true)}
                      disabled={busy}
                    />
                    <Button
                      title="Aceptar (solo ver calendario)"
                      variant="outline"
                      onPress={() => handleAccept(r.tutorRelationId, false)}
                      disabled={busy}
                    />
                    <Pressable onPress={() => handleRejectIncoming(r.tutorRelationId)}>
                      <Text style={styles.linkDanger}>Rechazar</Text>
                    </Pressable>
                  </View>
                </Card>
              );
            })}
          </View>
        ) : null}

        {otherIncoming.length > 0 ? (
          <View style={styles.section}>
            <Text style={styles.sectionTitle}>Historial de solicitudes</Text>
            {otherIncoming.map((r) => (
              <Card key={`h-${r.tutorRelationId}`} style={styles.cardMuted}>
                <Text style={styles.cardTitle}>{r.tutorName ?? 'Tutor'}</Text>
                <Text style={styles.meta}>{statusIncomingLabel(r.status)}</Text>
                {r.status === 'ACCEPTED' ? (
                  <Pressable onPress={() => handleRevoke(r.tutorRelationId)} style={styles.mtSm}>
                    <Text style={styles.linkDanger}>Revocar acceso</Text>
                  </Pressable>
                ) : null}
              </Card>
            ))}
          </View>
        ) : null}

        <View style={styles.section}>
          <Text style={styles.sectionTitle}>Familiares que gestionás</Text>
          {members.length === 0 ? (
            <Card style={styles.emptyCard}>
              <Text style={styles.emptyEmoji}></Text>
              <Text style={styles.emptyTitle}>Todavía no agregaste familiares</Text>
              <Text style={styles.emptyHint}>
                Podés agregar uno abajo o gestionarlos también desde la web.
              </Text>
            </Card>
          ) : (
            members.map((fm) => {
              const typeLabel = fm.hasLinkedAccount
                ? 'Familiar con cuenta VINDA'
                : 'Familiar sin cuenta VINDA';
              const st = fm.status ? statusMemberLabel(fm.status) : '';
              const busy = acting === `del-${fm.id}` || acting === `edit-${fm.id}`;
              return (
                <Card key={fm.id} style={styles.card}>
                  <View style={styles.rowTop}>
                    <View style={{ flex: 1 }}>
                      <Text style={styles.cardTitle}>
                        {fm.fullName?.trim() ||
                          `${fm.name ?? ''} ${fm.surname ?? ''}`.trim() ||
                          'Sin nombre'}
                      </Text>
                      <Text style={styles.badgeText}>{typeLabel}</Text>
                      {st ? <Text style={styles.meta}>{st}</Text> : null}
                      {fm.email ? <Text style={styles.meta}>{fm.email}</Text> : null}
                    </View>
                  </View>
                  <View style={styles.inlineActions}>
                    <Pressable onPress={() => openEdit(fm)} disabled={busy}>
                      <Text style={styles.link}>Editar</Text>
                    </Pressable>
                    <Pressable onPress={() => confirmDelete(fm)} disabled={busy}>
                      <Text style={styles.linkDanger}>Eliminar</Text>
                    </Pressable>
                  </View>
                </Card>
              );
            })
          )}
        </View>

        <View style={styles.section}>
          <Text style={styles.sectionTitle}>Agregar familiar</Text>
          <Card style={styles.formCard}>
            <Text style={styles.label}>Nombre</Text>
            <TextInput
              style={styles.input}
              value={name}
              onChangeText={setName}
              placeholder="Nombre"
              placeholderTextColor={colors.textTertiary}
            />
            <Text style={styles.label}>Apellido</Text>
            <TextInput
              style={styles.input}
              value={surname}
              onChangeText={setSurname}
              placeholder="Apellido"
              placeholderTextColor={colors.textTertiary}
            />
            <Text style={styles.label}>Email (si tiene cuenta VINDA)</Text>
            <TextInput
              style={styles.input}
              value={email}
              onChangeText={setEmail}
              placeholder="email@ejemplo.com"
              placeholderTextColor={colors.textTertiary}
              autoCapitalize="none"
              keyboardType="email-address"
            />
            <Text style={styles.label}>Teléfono</Text>
            <TextInput
              style={styles.input}
              value={phone}
              onChangeText={setPhone}
              placeholder="Opcional"
              placeholderTextColor={colors.textTertiary}
              keyboardType="phone-pad"
            />
            <View style={styles.switchRow}>
              <Text style={styles.switchLabel}>Menor de edad</Text>
              <Switch value={isMinor} onValueChange={setIsMinor} trackColor={{ true: colors.primaryLight }} />
            </View>
            <View style={styles.switchRow}>
              <Text style={styles.switchLabel}>Gestión completa (reservar/cancelar por él/ella)</Text>
              <Switch
                value={isDependent}
                onValueChange={setIsDependent}
                trackColor={{ true: colors.primaryLight }}
              />
            </View>
            <Button
              title={acting === 'create' ? 'Guardando…' : 'Agregar familiar'}
              onPress={handleCreate}
              disabled={acting === 'create'}
              fullWidth
            />
          </Card>
        </View>
      </ScrollView>

      <Modal visible={!!editModal} animationType="slide" transparent>
        <View style={styles.modalOverlay}>
          <View style={styles.modalBox}>
            <Text style={styles.modalTitle}>Editar familiar</Text>
            <TextInput
              style={styles.input}
              value={editName}
              onChangeText={setEditName}
              placeholder="Nombre"
              placeholderTextColor={colors.textTertiary}
            />
            <TextInput
              style={styles.input}
              value={editSurname}
              onChangeText={setEditSurname}
              placeholder="Apellido"
              placeholderTextColor={colors.textTertiary}
            />
            <TextInput
              style={styles.input}
              value={editPhone}
              onChangeText={setEditPhone}
              placeholder="Teléfono"
              placeholderTextColor={colors.textTertiary}
              keyboardType="phone-pad"
            />
            <View style={styles.modalBtns}>
              <Button title="Cancelar" variant="outline" onPress={() => setEditModal(null)} />
              <Button
                title={acting?.startsWith('edit-') ? '…' : 'Guardar'}
                onPress={saveEdit}
                disabled={!!acting}
              />
            </View>
          </View>
        </View>
      </Modal>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1, backgroundColor: colors.background },
  scroll: { padding: spacing.xl, paddingBottom: spacing.xxl },
  backRow: { flexDirection: 'row', alignItems: 'center', gap: spacing.sm, marginBottom: spacing.md },
  backText: { ...typography.body, color: colors.text },
  title: { ...typography.h2, color: colors.text, marginBottom: spacing.xs },
  subtitle: { ...typography.bodySmall, color: colors.textSecondary, marginBottom: spacing.lg },
  section: { marginBottom: spacing.xl },
  sectionTitle: { ...typography.subtitle, color: colors.text, marginBottom: spacing.md },
  card: { marginBottom: spacing.md, padding: spacing.lg },
  cardMuted: { marginBottom: spacing.md, padding: spacing.lg, opacity: 0.92 },
  cardTitle: { ...typography.subtitle, color: colors.text },
  meta: { ...typography.bodySmall, color: colors.textSecondary, marginTop: 4 },
  bodySmall: { ...typography.bodySmall, color: colors.text, marginTop: spacing.sm },
  rowTop: { flexDirection: 'row', alignItems: 'flex-start' },
  actionsCol: { marginTop: spacing.md, gap: spacing.sm },
  inlineActions: {
    flexDirection: 'row',
    gap: spacing.lg,
    marginTop: spacing.md,
    paddingTop: spacing.md,
    borderTopWidth: 1,
    borderTopColor: colors.borderLight,
  },
  link: { ...typography.body, color: colors.primary },
  linkDanger: { ...typography.body, color: colors.error },
  emptyCard: { alignItems: 'center', paddingVertical: spacing.xl },
  emptyEmoji: { fontSize: 40, marginBottom: spacing.sm },
  emptyTitle: { ...typography.subtitle, color: colors.text, textAlign: 'center' },
  emptyHint: { ...typography.bodySmall, color: colors.textSecondary, textAlign: 'center', marginTop: spacing.sm },
  badgeText: { ...typography.bodySmall, color: colors.primary, marginTop: 4 },
  formCard: { padding: spacing.lg },
  label: { ...typography.bodySmall, color: colors.textSecondary, marginBottom: spacing.xs, marginTop: spacing.sm },
  input: {
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: 8,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    ...typography.body,
    color: colors.text,
  },
  switchRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginVertical: spacing.md,
  },
  switchLabel: { ...typography.body, color: colors.text, flex: 1, paddingRight: spacing.md },
  mtSm: { marginTop: spacing.sm },
  modalOverlay: {
    flex: 1,
    backgroundColor: colors.overlay,
    justifyContent: 'center',
    padding: spacing.xl,
  },
  modalBox: {
    backgroundColor: colors.surface,
    borderRadius: 12,
    padding: spacing.xl,
    gap: spacing.sm,
  },
  modalTitle: { ...typography.h3, color: colors.text, marginBottom: spacing.md },
  modalBtns: { flexDirection: 'row', gap: spacing.md, marginTop: spacing.lg, justifyContent: 'flex-end' },
});
