import React, { useState, useCallback, useEffect } from 'react';
import {
  View,
  Text,
  TextInput,
  FlatList,
  StyleSheet,
  Alert,
  Pressable,
  Platform,
  ListRenderItem,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import DateTimePicker, { DateTimePickerEvent } from '@react-native-community/datetimepicker';
import { format, parse } from 'date-fns';
import { es } from 'date-fns/locale/es';
import * as Haptics from 'expo-haptics';
import { Ionicons } from '@expo/vector-icons';
import { useAuth } from '../../../src/state/AuthContext';
import { professionalAPI } from '../../../src/services/api/professionalAPI';
import { Button, Card, EmptyState, LoadingSpinner } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';
import type { QuickBlockResponseDTO, QuickBlockRequestDTO } from '../../../src/types/api';

function formatBlockDate(dateStr: string): string {
  try {
    const d = parse(dateStr, 'yyyy-MM-dd', new Date());
    return format(d, "EEE d 'de' MMM", { locale: es });
  } catch {
    return dateStr;
  }
}

function formatTime(timeStr: string): string {
  if (!timeStr) return '';
  return timeStr.slice(0, 5);
}

function toHms(t: string): string {
  return t.length === 5 ? `${t}:00` : t;
}

export default function ProfessionalScheduleScreen() {
  const { currentCompany } = useAuth();
  const companyId = currentCompany?.companyId;

  const [blocks, setBlocks] = useState<QuickBlockResponseDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [showForm, setShowForm] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [deletingId, setDeletingId] = useState<number | null>(null);

  // Form state
  const today = format(new Date(), 'yyyy-MM-dd');
  const [formDate, setFormDate] = useState(today);
  const [formStartTime, setFormStartTime] = useState('12:00');
  const [formEndTime, setFormEndTime] = useState('13:00');
  const [formReason, setFormReason] = useState('');
  const [formError, setFormError] = useState('');

  // DateTimePicker visibility
  const [showDatePicker, setShowDatePicker] = useState(false);
  const [showStartTimePicker, setShowStartTimePicker] = useState(false);
  const [showEndTimePicker, setShowEndTimePicker] = useState(false);

  const loadBlocks = useCallback(async () => {
    if (!companyId) return;
    setLoading(true);
    try {
      const data = await professionalAPI.listQuickBlocks(companyId);
      // Filter to only upcoming/today blocks
      const now = new Date();
      const filtered = (data || []).filter((b) => {
        const blockDate = new Date(b.date + 'T23:59:59');
        return blockDate >= now || b.date === today;
      });
      setBlocks(filtered);
    } catch {
      // Silently ignore
    } finally {
      setLoading(false);
    }
  }, [companyId, today]);

  useEffect(() => {
    loadBlocks();
  }, [loadBlocks]);

  const handleDateChange = (event: DateTimePickerEvent, selectedDate?: Date) => {
    setShowDatePicker(Platform.OS === 'ios');
    if (event.type === 'set' && selectedDate) {
      setFormDate(format(selectedDate, 'yyyy-MM-dd'));
      setFormError('');
    }
  };

  const handleStartTimeChange = (event: DateTimePickerEvent, selectedTime?: Date) => {
    setShowStartTimePicker(Platform.OS === 'ios');
    if (event.type === 'set' && selectedTime) {
      setFormStartTime(format(selectedTime, 'HH:mm'));
      setFormError('');
    }
  };

  const handleEndTimeChange = (event: DateTimePickerEvent, selectedTime?: Date) => {
    setShowEndTimePicker(Platform.OS === 'ios');
    if (event.type === 'set' && selectedTime) {
      setFormEndTime(format(selectedTime, 'HH:mm'));
      setFormError('');
    }
  };

  const handleSubmit = async () => {
    setFormError('');
    if (!formDate || !formStartTime || !formEndTime) {
      setFormError('Completá fecha y horarios');
      return;
    }
    if (formEndTime <= formStartTime) {
      setFormError('La hora de fin debe ser posterior a la hora de inicio');
      return;
    }

    if (!companyId) {
      setFormError('No se pudo identificar la empresa');
      return;
    }

    setSubmitting(true);
    try {
      const dto: QuickBlockRequestDTO = {
        date: formDate,
        startTime: toHms(formStartTime),
        endTime: toHms(formEndTime),
        reason: formReason.trim() || null,
        companyId,
      };
      await professionalAPI.createQuickBlock(dto);
      Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Medium);
      setShowForm(false);
      setFormDate(today);
      setFormStartTime('12:00');
      setFormEndTime('13:00');
      setFormReason('');
      loadBlocks();
    } catch (err: any) {
      setFormError(err.message || 'No se pudo crear el bloqueo');
    } finally {
      setSubmitting(false);
    }
  };

  const handleDelete = async (blockId: number) => {
    if (!companyId) return;
    Alert.alert('Eliminar bloqueo', '¿Estás seguro?', [
      { text: 'Cancelar', style: 'cancel' },
      {
        text: 'Eliminar',
        style: 'destructive',
        onPress: async () => {
          setDeletingId(blockId);
          try {
            await professionalAPI.cancelQuickBlock(blockId, companyId);
            Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Light);
            setBlocks((prev) => prev.filter((b) => b.id !== blockId));
          } catch (err: any) {
            Alert.alert('Error', err.message || 'No se pudo eliminar el bloqueo');
          } finally {
            setDeletingId(null);
          }
        },
      },
    ]);
  };

  const renderBlock: ListRenderItem<QuickBlockResponseDTO> = useCallback(
    ({ item }) => (
      <Card style={styles.blockCard}>
        <View style={styles.blockRow}>
          <View style={styles.blockInfo}>
            <Text style={styles.blockDate}>{formatBlockDate(item.date)}</Text>
            <Text style={styles.blockTime}>
              {formatTime(item.startTime)} – {formatTime(item.endTime)}
            </Text>
            {item.reason && <Text style={styles.blockReason}>{item.reason}</Text>}
          </View>
          <Pressable
            onPress={() => handleDelete(item.id)}
            disabled={deletingId === item.id}
            style={styles.deleteBtn}
            accessibilityLabel="Eliminar bloqueo"
            accessibilityRole="button"
          >
            {deletingId === item.id ? (
              <Text style={styles.deleteBtnText}>...</Text>
            ) : (
              <Ionicons name="trash-outline" size={18} color={colors.error} />
            )}
          </Pressable>
        </View>
      </Card>
    ),
    [deletingId]
  );

  if (!companyId) {
    return (
      <SafeAreaView style={styles.safe}>
        <EmptyState icon="alert-circle-outline" title="Sin empresa asignada" />
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={styles.safe}>
      <View style={styles.header}>
        <View>
          <Text style={styles.title}>Bloqueos de agenda</Text>
          <Text style={styles.subtitle}>Bloqueá horarios para que los clientes no puedan reservar</Text>
        </View>
        <Button
          title={showForm ? 'Cancelar' : '+ Bloquear'}
          onPress={() => {
            setShowForm((v) => !v);
            setFormError('');
          }}
          variant={showForm ? 'outline' : 'primary'}
          size="sm"
          accessibilityLabel={showForm ? 'Cancelar formulario' : 'Agregar bloqueo'}
        />
      </View>

      {showForm && (
        <Card style={styles.formCard}>
          <Text style={styles.formLabel}>Fecha</Text>
          <Pressable
            onPress={() => setShowDatePicker(true)}
            style={styles.inputTouchable}
            accessibilityLabel="Seleccionar fecha"
            accessibilityRole="button"
          >
            <Text style={styles.inputText}>{formatBlockDate(formDate)}</Text>
            <Ionicons name="calendar-outline" size={20} color={colors.textSecondary} />
          </Pressable>
          {showDatePicker && (
            <DateTimePicker
              value={parse(formDate, 'yyyy-MM-dd', new Date())}
              mode="date"
              display={Platform.OS === 'ios' ? 'spinner' : 'default'}
              onChange={handleDateChange}
              minimumDate={new Date()}
              locale="es-ES"
            />
          )}

          <View style={styles.timeRow}>
            <View style={{ flex: 1 }}>
              <Text style={styles.formLabel}>Desde</Text>
              <Pressable
                onPress={() => setShowStartTimePicker(true)}
                style={styles.inputTouchable}
                accessibilityLabel="Seleccionar hora de inicio"
                accessibilityRole="button"
              >
                <Text style={styles.inputText}>{formStartTime}</Text>
                <Ionicons name="time-outline" size={20} color={colors.textSecondary} />
              </Pressable>
              {showStartTimePicker && (
                <DateTimePicker
                  value={parse(formStartTime, 'HH:mm', new Date())}
                  mode="time"
                  display={Platform.OS === 'ios' ? 'spinner' : 'default'}
                  onChange={handleStartTimeChange}
                  locale="es-ES"
                />
              )}
            </View>

            <View style={{ flex: 1 }}>
              <Text style={styles.formLabel}>Hasta</Text>
              <Pressable
                onPress={() => setShowEndTimePicker(true)}
                style={styles.inputTouchable}
                accessibilityLabel="Seleccionar hora de fin"
                accessibilityRole="button"
              >
                <Text style={styles.inputText}>{formEndTime}</Text>
                <Ionicons name="time-outline" size={20} color={colors.textSecondary} />
              </Pressable>
              {showEndTimePicker && (
                <DateTimePicker
                  value={parse(formEndTime, 'HH:mm', new Date())}
                  mode="time"
                  display={Platform.OS === 'ios' ? 'spinner' : 'default'}
                  onChange={handleEndTimeChange}
                  locale="es-ES"
                />
              )}
            </View>
          </View>

          <Text style={styles.formLabel}>Motivo (opcional)</Text>
          <TextInput
            value={formReason}
            onChangeText={(t) => {
              setFormReason(t);
              setFormError('');
            }}
            placeholder="Ej: Almuerzo, Trámite personal..."
            style={styles.textInput}
            maxLength={200}
            accessibilityLabel="Motivo del bloqueo"
          />

          {formError && (
            <View style={styles.errorBox}>
              <Text style={styles.errorText}>{formError}</Text>
            </View>
          )}

          <Button
            title={submitting ? 'Creando...' : 'Confirmar bloqueo'}
            onPress={handleSubmit}
            disabled={submitting}
            loading={submitting}
            fullWidth
            accessibilityLabel="Confirmar bloqueo de agenda"
          />
        </Card>
      )}

      {loading && <LoadingSpinner />}

      {!loading && blocks.length > 0 && (
        <FlatList
          data={blocks}
          renderItem={renderBlock}
          keyExtractor={(item) => String(item.id)}
          contentContainerStyle={styles.listContent}
        />
      )}

      {!loading && blocks.length === 0 && !showForm && (
        <EmptyState icon="calendar-outline" title="Sin bloqueos activos" />
      )}
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: {
    flex: 1,
    backgroundColor: colors.background,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    justifyContent: 'space-between',
    paddingHorizontal: spacing.xl,
    paddingTop: spacing.xl,
    paddingBottom: spacing.lg,
    gap: spacing.md,
  },
  title: {
    ...typography.h2,
    color: colors.text,
  },
  subtitle: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
  },
  formCard: {
    marginHorizontal: spacing.xl,
    marginBottom: spacing.lg,
  },
  formLabel: {
    ...typography.bodySmall,
    fontWeight: '600',
    color: colors.text,
    marginBottom: spacing.xs,
    marginTop: spacing.sm,
  },
  inputTouchable: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: 8,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.md,
    backgroundColor: colors.surface,
    minHeight: 44,
  },
  inputText: {
    ...typography.body,
    color: colors.text,
  },
  timeRow: {
    flexDirection: 'row',
    gap: spacing.md,
  },
  textInput: {
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: 8,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.md,
    backgroundColor: colors.surface,
    ...typography.body,
    color: colors.text,
    minHeight: 44,
  },
  errorBox: {
    backgroundColor: colors.errorLight,
    borderWidth: 1,
    borderColor: colors.error,
    borderRadius: 6,
    padding: spacing.sm,
    marginTop: spacing.sm,
  },
  errorText: {
    ...typography.bodySmall,
    color: colors.error,
  },
  listContent: {
    paddingHorizontal: spacing.xl,
    paddingBottom: spacing.xl,
  },
  blockCard: {
    marginBottom: spacing.md,
  },
  blockRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.md,
  },
  blockInfo: {
    flex: 1,
    gap: spacing.xs,
  },
  blockDate: {
    ...typography.subtitle,
    color: colors.text,
    fontWeight: '600',
  },
  blockTime: {
    ...typography.body,
    color: colors.textSecondary,
  },
  blockReason: {
    ...typography.bodySmall,
    color: colors.textTertiary,
    fontStyle: 'italic',
  },
  deleteBtn: {
    padding: spacing.sm,
    borderRadius: 6,
    backgroundColor: colors.errorLight,
    minWidth: 44,
    minHeight: 44,
    alignItems: 'center',
    justifyContent: 'center',
  },
  deleteBtnText: {
    ...typography.bodySmall,
    color: colors.error,
  },
});
