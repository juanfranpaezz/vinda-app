import React, { useCallback, useEffect, useState } from 'react';
import {
  Modal,
  View,
  Text,
  TextInput,
  Pressable,
  ScrollView,
  Switch,
  StyleSheet,
  Alert,
  ActivityIndicator,
  Platform,
  KeyboardAvoidingView,
} from 'react-native';
import DateTimePicker, { DateTimePickerEvent } from '@react-native-community/datetimepicker';
import { format, parse } from 'date-fns';
import { clientAPI } from '../../services/api/clientAPI';
import type {
  PersonalEventPriority,
  PersonalEventRecurrence,
} from '../../types/api';
import { colors, spacing, typography } from '../../theme';

function toHms(t: string): string {
  if (!t) return '09:00:00';
  return t.length === 5 ? `${t}:00` : t;
}

const PRIORITIES: { value: PersonalEventPriority; label: string }[] = [
  { value: 'FIXED', label: 'Fijo' },
  { value: 'FLEXIBLE', label: 'Flexible' },
];

const RECURRENCES: { value: PersonalEventRecurrence; label: string }[] = [
  { value: 'NONE', label: 'No repite' },
  { value: 'DAILY', label: 'Diario' },
  { value: 'WEEKLY', label: 'Semanal' },
  { value: 'MONTHLY', label: 'Mensual' },
];

const REMINDER_MINUTES = [15, 30, 60, 120, 1440] as const;

type Props = {
  visible: boolean;
  mode: 'create' | 'edit';
  eventId: number | null;
  defaultDate?: string;
  onClose: () => void;
  onSaved: () => void;
};

export function PersonalEventEditorModal({
  visible,
  mode,
  eventId,
  defaultDate,
  onClose,
  onSaved,
}: Props) {
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [title, setTitle] = useState('');
  const [dateStr, setDateStr] = useState(format(new Date(), 'yyyy-MM-dd'));
  const [startTime, setStartTime] = useState('09:00');
  const [endTime, setEndTime] = useState('10:00');
  const [showDatePicker, setShowDatePicker] = useState(false);
  const [showStartTimePicker, setShowStartTimePicker] = useState(false);
  const [showEndTimePicker, setShowEndTimePicker] = useState(false);
  const [priority, setPriority] = useState<PersonalEventPriority>('FIXED');
  const [recurrence, setRecurrence] = useState<PersonalEventRecurrence>('NONE');
  const [recurrenceEndDate, setRecurrenceEndDate] = useState('');
  const [location, setLocation] = useState('');
  const [notes, setNotes] = useState('');
  const [reminderEnabled, setReminderEnabled] = useState(false);
  const [reminderMinutes, setReminderMinutes] = useState<number>(60);

  const resetCreate = useCallback(() => {
    setTitle('');
    setDateStr(defaultDate || format(new Date(), 'yyyy-MM-dd'));
    setStartTime('09:00');
    setEndTime('10:00');
    setShowDatePicker(false);
    setShowStartTimePicker(false);
    setShowEndTimePicker(false);
    setPriority('FIXED');
    setRecurrence('NONE');
    setRecurrenceEndDate('');
    setLocation('');
    setNotes('');
    setReminderEnabled(false);
    setReminderMinutes(60);
  }, [defaultDate]);

  useEffect(() => {
    if (!visible || mode !== 'create') return;
    resetCreate();
  }, [visible, mode, resetCreate]);

  useEffect(() => {
    if (!visible || mode !== 'edit' || eventId == null) return;
    let cancelled = false;
    (async () => {
      setLoading(true);
      try {
        const ev = await clientAPI.getPersonalEvent(eventId);
        if (cancelled) return;
        setTitle(ev.title && ev.title !== 'Evento' ? ev.title : '');
        setDateStr(ev.date);
        setStartTime(ev.startTime?.slice(0, 5) ?? '09:00');
        setEndTime(ev.endTime?.slice(0, 5) ?? '10:00');
        setPriority(ev.priority ?? 'FIXED');
        setRecurrence(ev.recurrence ?? 'NONE');
        setRecurrenceEndDate(ev.recurrenceEndDate ?? '');
        setLocation(ev.location ?? '');
        setNotes(ev.notes ?? '');
        setReminderEnabled(Boolean(ev.reminderEnabled));
        setReminderMinutes(ev.reminderMinutesBefore ?? 60);
      } catch {
        Alert.alert('Error', 'No se pudo cargar el evento');
        onClose();
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [visible, mode, eventId, onClose]);

  const buildPayload = useCallback(() => {
    return {
      title: title.trim() || null,
      date: dateStr,
      startTime: toHms(startTime),
      endTime: toHms(endTime),
      priority,
      recurrence,
      recurrenceEndDate:
        recurrence !== 'NONE' && recurrenceEndDate ? recurrenceEndDate : null,
      location: location.trim() || null,
      notes: notes.trim() || null,
      reminderEnabled,
      reminderMinutesBefore: reminderEnabled ? reminderMinutes : null,
    };
  }, [
    title,
    dateStr,
    startTime,
    endTime,
    priority,
    recurrence,
    recurrenceEndDate,
    location,
    notes,
    reminderEnabled,
    reminderMinutes,
  ]);

  const handleSave = async () => {
    try {
      setSaving(true);
      const payload = buildPayload();
      if (mode === 'create') {
        await clientAPI.createPersonalEvent(payload);
      } else if (eventId != null) {
        await clientAPI.updatePersonalEvent(eventId, payload);
      }
      onSaved();
      onClose();
    } catch {
      Alert.alert('Error', 'No se pudo guardar el evento');
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = () => {
    if (eventId == null) return;
    Alert.alert('Eliminar', '¿Eliminar este evento personal?', [
      { text: 'Cancelar', style: 'cancel' },
      {
        text: 'Eliminar',
        style: 'destructive',
        onPress: async () => {
          try {
            setSaving(true);
            await clientAPI.deletePersonalEvent(eventId);
            onSaved();
            onClose();
          } catch {
            Alert.alert('Error', 'No se pudo eliminar');
          } finally {
            setSaving(false);
          }
        },
      },
    ]);
  };

  return (
    <Modal visible={visible} animationType="slide" transparent>
      <View style={styles.backdrop}>
        <KeyboardAvoidingView
          behavior={Platform.OS === 'ios' ? 'padding' : 'height'}
          style={styles.kavContainer}
        >
        <View style={styles.sheet}>
          <Text style={styles.sheetTitle}>
            {mode === 'create' ? 'Nuevo evento personal' : 'Editar evento personal'}
          </Text>
          {loading ? (
            <ActivityIndicator color={colors.primary} style={{ marginVertical: spacing.xl }} />
          ) : (
            <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={styles.scroll}>
              <Text style={styles.label}>Título (opcional)</Text>
              <TextInput
                style={styles.input}
                value={title}
                onChangeText={setTitle}
                placeholder="Evento"
              />

              <Text style={styles.label}>Fecha</Text>
              <Pressable style={styles.input} onPress={() => setShowDatePicker(true)}>
                <Text style={styles.inputText}>{dateStr}</Text>
              </Pressable>
              {showDatePicker && (
                <DateTimePicker
                  value={parse(dateStr, 'yyyy-MM-dd', new Date())}
                  mode="date"
                  display={Platform.OS === 'ios' ? 'spinner' : 'default'}
                  onChange={(_event: DateTimePickerEvent, selected?: Date) => {
                    setShowDatePicker(Platform.OS === 'ios');
                    if (selected) setDateStr(format(selected, 'yyyy-MM-dd'));
                  }}
                />
              )}

              <View style={styles.row}>
                <View style={styles.rowItem}>
                  <Text style={styles.label}>Desde</Text>
                  <Pressable style={styles.input} onPress={() => setShowStartTimePicker(true)}>
                    <Text style={styles.inputText}>{startTime}</Text>
                  </Pressable>
                  {showStartTimePicker && (
                    <DateTimePicker
                      value={parse(startTime, 'HH:mm', new Date())}
                      mode="time"
                      is24Hour
                      display={Platform.OS === 'ios' ? 'spinner' : 'default'}
                      onChange={(_event: DateTimePickerEvent, selected?: Date) => {
                        setShowStartTimePicker(Platform.OS === 'ios');
                        if (selected) setStartTime(format(selected, 'HH:mm'));
                      }}
                    />
                  )}
                </View>
                <View style={styles.rowItem}>
                  <Text style={styles.label}>Hasta</Text>
                  <Pressable style={styles.input} onPress={() => setShowEndTimePicker(true)}>
                    <Text style={styles.inputText}>{endTime}</Text>
                  </Pressable>
                  {showEndTimePicker && (
                    <DateTimePicker
                      value={parse(endTime, 'HH:mm', new Date())}
                      mode="time"
                      is24Hour
                      display={Platform.OS === 'ios' ? 'spinner' : 'default'}
                      onChange={(_event: DateTimePickerEvent, selected?: Date) => {
                        setShowEndTimePicker(Platform.OS === 'ios');
                        if (selected) setEndTime(format(selected, 'HH:mm'));
                      }}
                    />
                  )}
                </View>
              </View>

              <Text style={styles.label}>Prioridad</Text>
              <View style={styles.chips}>
                {PRIORITIES.map((p) => (
                  <Pressable
                    key={p.value}
                    onPress={() => setPriority(p.value)}
                    style={[styles.chip, priority === p.value && styles.chipOn]}
                  >
                    <Text style={[styles.chipText, priority === p.value && styles.chipTextOn]}>{p.label}</Text>
                  </Pressable>
                ))}
              </View>

              <Text style={styles.label}>Repetición</Text>
              <View style={styles.chips}>
                {RECURRENCES.map((r) => (
                  <Pressable
                    key={r.value}
                    onPress={() => setRecurrence(r.value)}
                    style={[styles.chip, recurrence === r.value && styles.chipOn]}
                  >
                    <Text style={[styles.chipText, recurrence === r.value && styles.chipTextOn]}>{r.label}</Text>
                  </Pressable>
                ))}
              </View>

              {recurrence !== 'NONE' && (
                <>
                  <Text style={styles.label}>Fin repetición (opcional)</Text>
                  <TextInput
                    style={styles.input}
                    value={recurrenceEndDate}
                    onChangeText={setRecurrenceEndDate}
                    placeholder="YYYY-MM-DD"
                  />
                </>
              )}

              <Text style={styles.label}>Ubicación</Text>
              <TextInput style={styles.input} value={location} onChangeText={setLocation} />

              <Text style={styles.label}>Notas</Text>
              <TextInput
                style={[styles.input, styles.textarea]}
                value={notes}
                onChangeText={setNotes}
                multiline
              />

              <View style={styles.reminderRow}>
                <Text style={styles.label}>Recordatorio in-app</Text>
                <Switch value={reminderEnabled} onValueChange={setReminderEnabled} />
              </View>
              {reminderEnabled && (
                <View style={styles.chips}>
                  {REMINDER_MINUTES.map((m) => (
                    <Pressable
                      key={m}
                      onPress={() => setReminderMinutes(m)}
                      style={[styles.chip, reminderMinutes === m && styles.chipOn]}
                    >
                      <Text style={[styles.chipText, reminderMinutes === m && styles.chipTextOn]}>
                        {m >= 1440 ? '1 día' : m >= 60 ? `${m / 60} h` : `${m} min`}
                      </Text>
                    </Pressable>
                  ))}
                </View>
              )}
            </ScrollView>
          )}

          <View style={styles.actions}>
            {mode === 'edit' && !loading && (
              <Pressable onPress={handleDelete} style={styles.btnDanger} disabled={saving}>
                <Text style={styles.btnDangerText}>Eliminar</Text>
              </Pressable>
            )}
            <Pressable onPress={onClose} style={styles.btnGhost} disabled={saving}>
              <Text style={styles.btnGhostText}>Cerrar</Text>
            </Pressable>
            <Pressable
              onPress={handleSave}
              style={[styles.btnPrimary, saving && styles.btnDisabled]}
              disabled={saving || loading}
            >
              <Text style={styles.btnPrimaryText}>{saving ? 'Guardando…' : 'Guardar'}</Text>
            </Pressable>
          </View>
        </View>
        </KeyboardAvoidingView>
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  backdrop: {
    flex: 1,
    backgroundColor: 'rgba(15,23,42,0.45)',
    justifyContent: 'flex-end',
  },
  kavContainer: {
    width: '100%',
  },
  sheet: {
    backgroundColor: colors.background,
    borderTopLeftRadius: 16,
    borderTopRightRadius: 16,
    maxHeight: '92%',
    paddingBottom: spacing.lg,
  },
  sheetTitle: {
    ...typography.h3,
    color: colors.text,
    padding: spacing.lg,
    borderBottomWidth: 1,
    borderBottomColor: colors.borderLight,
  },
  scroll: {
    padding: spacing.lg,
  },
  label: {
    ...typography.caption,
    color: colors.textSecondary,
    marginBottom: spacing.xxs,
    marginTop: spacing.sm,
  },
  input: {
    borderWidth: 1,
    borderColor: colors.borderLight,
    borderRadius: 8,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    minHeight: 44,
    justifyContent: 'center',
    ...typography.body,
    color: colors.text,
  },
  inputText: {
    ...typography.body,
    color: colors.text,
  },
  textarea: {
    minHeight: 72,
    textAlignVertical: 'top',
  },
  row: {
    flexDirection: 'row',
    gap: spacing.md,
  },
  rowItem: {
    flex: 1,
  },
  chips: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.xs,
    marginTop: spacing.xs,
  },
  chip: {
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xxs,
    borderRadius: 8,
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.borderLight,
  },
  chipOn: {
    backgroundColor: colors.infoLight,
    borderColor: colors.primary,
  },
  chipText: {
    ...typography.caption,
    color: colors.textSecondary,
  },
  chipTextOn: {
    color: colors.primary,
    fontWeight: '700',
  },
  reminderRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginTop: spacing.md,
  },
  actions: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.sm,
    paddingHorizontal: spacing.lg,
    paddingTop: spacing.md,
    justifyContent: 'flex-end',
    alignItems: 'center',
  },
  btnPrimary: {
    backgroundColor: colors.primary,
    paddingHorizontal: spacing.lg,
    paddingVertical: spacing.sm,
    borderRadius: 8,
  },
  btnPrimaryText: {
    color: '#fff',
    fontWeight: '700',
  },
  btnGhost: {
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
  },
  btnGhostText: {
    color: colors.textSecondary,
    fontWeight: '600',
  },
  btnDanger: {
    marginRight: 'auto',
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
  },
  btnDangerText: {
    color: colors.error,
    fontWeight: '700',
  },
  btnDisabled: {
    opacity: 0.6,
  },
});
