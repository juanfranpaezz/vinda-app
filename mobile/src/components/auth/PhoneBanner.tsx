/**
 * PhoneBanner — post-Google OAuth banner asking for WhatsApp phone number.
 *
 * Shown to users who logged in via Google and have no phone set.
 * Dismissible — cooldown stored in SecureStore for 7 days.
 * Per PO decisions: shown AFTER the user enters the app (not as a gate).
 */
import React, { useState } from 'react';
import {
  View,
  Text,
  StyleSheet,
  Pressable,
  TextInput,
  ActivityIndicator,
  Keyboard,
} from 'react-native';
import { colors, typography, spacing, borderRadius } from '../../theme';

interface Props {
  onSave: (phone: string) => Promise<void>;
  onDismiss: () => void;
}

export function PhoneBanner({ onSave, onDismiss }: Props) {
  const [phone, setPhone] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [saved, setSaved] = useState(false);

  async function handleSave() {
    const digits = phone.replace(/\D/g, '');
    if (digits.length < 10) {
      setError('Ingresá un número válido (mínimo 10 dígitos).');
      return;
    }
    setSaving(true);
    setError('');
    Keyboard.dismiss();
    try {
      await onSave(phone.trim());
      setSaved(true);
      setTimeout(onDismiss, 1200);
    } catch {
      setError('No se pudo guardar. Intentá de nuevo.');
    } finally {
      setSaving(false);
    }
  }

  return (
    <View style={styles.container} accessibilityRole="alert">
      <Pressable onPress={onDismiss} style={styles.closeButton} accessibilityLabel="Cerrar">
        <Text style={styles.closeText}></Text>
      </Pressable>

      {saved ? (
        <View style={styles.savedRow}>
          <Text style={styles.savedText}>Número guardado</Text>
        </View>
      ) : (
        <>
          <Text style={styles.title}>Agregá tu WhatsApp</Text>
          <Text style={styles.subtitle}>
            Para recibir recordatorios de tus turnos.
          </Text>

          <View style={styles.inputRow}>
            <TextInput
              style={[styles.input, error ? styles.inputError : null]}
              value={phone}
              onChangeText={(v) => { setPhone(v); setError(''); }}
              placeholder="+54 9 11 0000-0000"
              placeholderTextColor={colors.textTertiary}
              keyboardType="phone-pad"
              returnKeyType="done"
              onSubmitEditing={handleSave}
              editable={!saving}
              accessibilityLabel="Número de WhatsApp"
            />
            <Pressable
              onPress={handleSave}
              disabled={saving || phone.length < 3}
              style={({ pressed }) => [
                styles.saveButton,
                pressed && styles.saveButtonPressed,
                (saving || phone.length < 3) && styles.saveButtonDisabled,
              ]}
              accessibilityRole="button"
              accessibilityLabel="Guardar número"
            >
              {saving ? (
                <ActivityIndicator size="small" color="#fff" />
              ) : (
                <Text style={styles.saveButtonText}>Guardar</Text>
              )}
            </Pressable>
          </View>

          {error ? <Text style={styles.errorText}>{error}</Text> : null}
        </>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    backgroundColor: '#EEF4F8',
    borderLeftWidth: 4,
    borderLeftColor: colors.primary,
    borderRadius: borderRadius.md,
    padding: spacing.lg,
    marginHorizontal: spacing.lg,
    marginBottom: spacing.lg,
    position: 'relative',
  },
  closeButton: {
    position: 'absolute',
    top: spacing.sm,
    right: spacing.sm,
    padding: spacing.sm,
    minWidth: 44,
    minHeight: 44,
    alignItems: 'center',
    justifyContent: 'center',
  },
  closeText: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    fontSize: 16,
  },
  title: {
    ...typography.subtitle,
    color: colors.primary,
    marginBottom: spacing.xs,
    paddingRight: spacing.xl,
  },
  subtitle: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginBottom: spacing.md,
  },
  inputRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
  },
  input: {
    flex: 1,
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: borderRadius.sm,
    paddingHorizontal: spacing.md,
    paddingVertical: 10,
    ...typography.body,
    color: colors.text,
    backgroundColor: '#fff',
    minHeight: 44,
  },
  inputError: {
    borderColor: colors.error,
  },
  saveButton: {
    backgroundColor: colors.primary,
    borderRadius: borderRadius.sm,
    paddingHorizontal: spacing.md,
    paddingVertical: 10,
    minHeight: 44,
    justifyContent: 'center',
    alignItems: 'center',
  },
  saveButtonPressed: {
    backgroundColor: colors.primaryDark,
  },
  saveButtonDisabled: {
    opacity: 0.5,
  },
  saveButtonText: {
    ...typography.bodySmall,
    color: '#fff',
    fontWeight: '600',
  },
  errorText: {
    ...typography.caption,
    color: colors.error,
    marginTop: spacing.xs,
  },
  savedRow: {
    alignItems: 'center',
    paddingVertical: spacing.sm,
  },
  savedText: {
    ...typography.body,
    color: colors.success,
    fontWeight: '600',
  },
});
