import React, { useState, useCallback, useEffect } from 'react';
import { View, Text, StyleSheet, ScrollView, KeyboardAvoidingView, Platform, Alert } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { clientAPI } from '../../../src/services/api/clientAPI';
import { Button, Input, LoadingSpinner } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';

export default function EditProfileScreen() {
  const router = useRouter();
  const [fullName, setFullName] = useState('');
  const [phone, setPhone] = useState('');
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [errors, setErrors] = useState<{ fullName?: string }>({});

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const profile = await clientAPI.getProfile();
        if (!cancelled) {
          setFullName(profile.fullName ?? '');
          setPhone(profile.phone ?? '');
        }
      } catch {
        if (!cancelled) setFullName('');
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  const handleSave = useCallback(async () => {
    const name = fullName.trim();
    if (name.length < 2) {
      setErrors({ fullName: 'El nombre debe tener al menos 2 caracteres' });
      return;
    }
    setErrors({});
    setSaving(true);
    try {
      await clientAPI.updateProfile({
        fullName: name,
        phone: phone.trim() || undefined,
      });
      Alert.alert('Listo', 'Datos actualizados');
      router.back();
    } catch {
      Alert.alert('Error', 'No se pudieron guardar los datos');
    } finally {
      setSaving(false);
    }
  }, [fullName, phone, router]);

  if (loading) {
    return <LoadingSpinner fullScreen message="Cargando..." />;
  }

  return (
    <SafeAreaView style={styles.safe}>
      <KeyboardAvoidingView
        behavior={Platform.OS === 'ios' ? 'padding' : 'height'}
        style={styles.flex}
      >
        <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
          <Text style={styles.title}>Editar datos</Text>
          <Input
            label="Nombre completo"
            value={fullName}
            onChangeText={setFullName}
            error={errors.fullName}
            placeholder="Tu nombre"
            autoCapitalize="words"
          />
          <Input
            label="Teléfono"
            value={phone}
            onChangeText={setPhone}
            placeholder="+54 9 11 1234-5678"
            keyboardType="phone-pad"
          />
          <Button
            title="Guardar"
            onPress={handleSave}
            loading={saving}
            disabled={saving}
            fullWidth
            style={styles.saveButton}
          />
          <Button title="Volver" onPress={() => router.back()} variant="ghost" fullWidth />
        </ScrollView>
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: {
    flex: 1,
    backgroundColor: colors.background,
  },
  flex: {
    flex: 1,
  },
  scroll: {
    padding: spacing.xl,
  },
  title: {
    ...typography.h2,
    color: colors.text,
    marginBottom: spacing.xl,
  },
  saveButton: {
    marginTop: spacing.md,
    marginBottom: spacing.sm,
  },
});
