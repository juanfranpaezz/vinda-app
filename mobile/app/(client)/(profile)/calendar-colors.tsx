import React, { useEffect, useState, useCallback } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  Pressable,
  Switch,
  TextInput,
  Alert,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { Button } from '../../../src/components/ui';
import { useCalendarColors } from '../../../src/state/CalendarColorContext';
import {
  DEFAULT_CALENDAR_COLOR_SETTINGS,
  normalizeCalendarSettings,
} from '../../../src/utils/calendarColorPrefs';
import { colors, typography, spacing } from '../../../src/theme';
import type { CalendarColorSettingsDTO } from '../../../src/types/api';

const HEX = /^#([0-9A-Fa-f]{3}|[0-9A-Fa-f]{6})$/;

const PRESETS: { name: string; value: CalendarColorSettingsDTO }[] = [
  { name: 'Vinda', value: { ...DEFAULT_CALENDAR_COLOR_SETTINGS } },
  {
    name: 'Bosque',
    value: {
      unifyBusiness: false,
      appointment: '#166534',
      fixedClass: '#15803d',
      membership: '#7c3aed',
      personalFixed: '#1e3a8a',
      personalFlexible: '#93c5fd',
    },
  },
  {
    name: 'Atardecer',
    value: {
      unifyBusiness: false,
      appointment: '#c2410c',
      fixedClass: '#b45309',
      membership: '#be185d',
      personalFixed: '#7c2d12',
      personalFlexible: '#fdba74',
    },
  },
];

export default function CalendarColorsScreen() {
  const router = useRouter();
  const { settings, loading, updateSettings } = useCalendarColors();
  const [form, setForm] = useState(normalizeCalendarSettings(settings));
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    setForm(normalizeCalendarSettings(settings));
  }, [settings]);

  const applyPreset = useCallback((p: CalendarColorSettingsDTO) => {
    setForm(normalizeCalendarSettings(p));
  }, []);

  const save = async () => {
    const fields: (keyof typeof form)[] = [
      'appointment',
      'fixedClass',
      'membership',
      'personalFixed',
      'personalFlexible',
    ];
    for (const k of fields) {
      if (!HEX.test(form[k] as string)) {
        Alert.alert('Color inválido', `Revisá ${k}: usá #RGB o #RRGGBB`);
        return;
      }
    }
    setSaving(true);
    try {
      await updateSettings({
        unifyBusiness: form.unifyBusiness,
        appointment: form.appointment,
        fixedClass: form.fixedClass,
        membership: form.membership,
        personalFixed: form.personalFixed,
        personalFlexible: form.personalFlexible,
      });
      Alert.alert('Listo', 'Colores guardados');
    } catch {
      Alert.alert('Error', 'No se pudieron guardar los colores');
    } finally {
      setSaving(false);
    }
  };

  return (
    <SafeAreaView style={styles.safe} edges={['top']}>
      <View style={styles.topBar}>
        <Pressable onPress={() => router.back()} style={styles.back} hitSlop={12}>
          <Ionicons name="chevron-back" size={24} color={colors.primary} />
        </Pressable>
        <Text style={styles.topTitle}>Colores del calendario</Text>
        <View style={styles.backPlaceholder} />
      </View>

      <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
        <Text style={styles.hint}>
          Los colores se muestran en Mi agenda (barra lateral). Misma cuenta que en la web.
        </Text>

        {loading ? (
          <Text style={styles.muted}>Cargando…</Text>
        ) : (
          <>
            <View style={styles.switchRow}>
              <Text style={styles.switchLabel}>Un solo color para turnos de negocio</Text>
              <Switch
                value={form.unifyBusiness}
                onValueChange={(v) => setForm((f) => ({ ...f, unifyBusiness: v }))}
                trackColor={{ true: colors.primaryLight, false: colors.borderLight }}
                thumbColor={form.unifyBusiness ? colors.primary : colors.textTertiary}
              />
            </View>

            <ColorField
              label="Turnos"
              value={form.appointment}
              onChange={(v) => setForm((f) => ({ ...f, appointment: v }))}
              disabled={false}
            />
            <ColorField
              label="Clases fijas"
              value={form.fixedClass}
              onChange={(v) => setForm((f) => ({ ...f, fixedClass: v }))}
              disabled={form.unifyBusiness}
            />
            <ColorField
              label="Membresías"
              value={form.membership}
              onChange={(v) => setForm((f) => ({ ...f, membership: v }))}
              disabled={form.unifyBusiness}
            />
            <ColorField
              label="Personal fijo"
              value={form.personalFixed}
              onChange={(v) => setForm((f) => ({ ...f, personalFixed: v }))}
            />
            <ColorField
              label="Personal flexible"
              value={form.personalFlexible}
              onChange={(v) => setForm((f) => ({ ...f, personalFlexible: v }))}
            />

            <Text style={styles.presetTitle}>Paletas</Text>
            <View style={styles.presetRow}>
              {PRESETS.map((p) => (
                <Pressable key={p.name} style={styles.presetChip} onPress={() => applyPreset(p.value)}>
                  <Text style={styles.presetChipText}>{p.name}</Text>
                </Pressable>
              ))}
            </View>

            <Button title="Guardar" onPress={save} loading={saving} fullWidth style={styles.saveBtn} />
          </>
        )}
      </ScrollView>
    </SafeAreaView>
  );
}

function ColorField({
  label,
  value,
  onChange,
  disabled,
}: {
  label: string;
  value: string;
  onChange: (v: string) => void;
  disabled?: boolean;
}) {
  return (
    <View style={[styles.field, disabled && styles.fieldDisabled]}>
      <Text style={styles.fieldLabel}>{label}</Text>
      <View style={styles.fieldRow}>
        <View style={[styles.swatch, { backgroundColor: HEX.test(value) ? value : '#ccc' }]} />
        <TextInput
          style={styles.input}
          value={value}
          onChangeText={onChange}
          autoCapitalize="characters"
          editable={!disabled}
          placeholder="#1a73e8"
        />
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1, backgroundColor: colors.background },
  topBar: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.sm,
    borderBottomWidth: 1,
    borderBottomColor: colors.borderLight,
  },
  back: { padding: spacing.sm },
  backPlaceholder: { width: 40 },
  topTitle: { ...typography.subtitle, flex: 1, textAlign: 'center' },
  scroll: { padding: spacing.xl, paddingBottom: spacing.xxl },
  hint: { ...typography.bodySmall, color: colors.textSecondary, marginBottom: spacing.lg },
  muted: { color: colors.textTertiary },
  switchRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginBottom: spacing.lg,
    gap: spacing.md,
  },
  switchLabel: { ...typography.body, flex: 1, color: colors.text },
  field: { marginBottom: spacing.md },
  fieldDisabled: { opacity: 0.45 },
  fieldLabel: { ...typography.caption, fontWeight: '600', color: colors.textSecondary, marginBottom: spacing.xs },
  fieldRow: { flexDirection: 'row', alignItems: 'center', gap: spacing.md },
  swatch: { width: 36, height: 36, borderRadius: 8, borderWidth: 1, borderColor: colors.borderLight },
  input: {
    flex: 1,
    borderWidth: 1,
    borderColor: colors.borderLight,
    borderRadius: 8,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    ...typography.body,
    color: colors.text,
    backgroundColor: colors.surface,
  },
  presetTitle: { ...typography.caption, fontWeight: '700', color: colors.textSecondary, marginTop: spacing.md },
  presetRow: { flexDirection: 'row', flexWrap: 'wrap', gap: spacing.sm, marginTop: spacing.sm, marginBottom: spacing.xl },
  presetChip: {
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    borderRadius: 8,
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.borderLight,
  },
  presetChipText: { ...typography.bodySmall, color: colors.primary, fontWeight: '600' },
  saveBtn: { marginTop: spacing.md },
});
