import React, { useCallback, useEffect } from 'react';
import { View, Text, StyleSheet, ScrollView, Pressable } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { useAuth } from '../../../src/state/AuthContext';
import { clientAPI } from '../../../src/services/api/clientAPI';
import { Button, Card, LoadingSpinner } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';
import { useApiCall } from '../../../src/hooks/useApiCall';
import { useAIScreenContext } from '../../../src/hooks/useAIScreenContext';

export default function ClientProfileScreen() {
  useAIScreenContext({ screen: 'profile' });
  const router = useRouter();
  const { user, logout, isProfessional, switchRole } = useAuth();

  const fetchProfile = useCallback(() => clientAPI.getProfile(), []);
  const { data: profile, loading, error, refresh } = useApiCall(fetchProfile);

  useEffect(() => {
    refresh();
  }, [refresh]);

  if (loading) {
    return <LoadingSpinner fullScreen message="Cargando perfil..." />;
  }

  if (error) {
    return <LoadingSpinner fullScreen message={error} />;
  }

  return (
    <SafeAreaView style={styles.safe}>
      <ScrollView contentContainerStyle={styles.scroll}>
        <View style={styles.header}>
          <View style={styles.avatar}>
            <Ionicons name="person" size={40} color={colors.textInverse} />
          </View>
          <Text style={styles.name}>{profile?.fullName ?? `${user?.firstName} ${user?.lastName}`}</Text>
          <Text style={styles.email}>{user?.email}</Text>
          {profile?.phone ? (
            <Text style={styles.phone}>{profile.phone}</Text>
          ) : null}
        </View>

        <Button
          title="Editar mis datos"
          onPress={() => router.push('/(client)/(profile)/edit')}
          variant="outline"
          fullWidth
          style={styles.editButton}
        />

        <Button
          title="Colores del calendario"
          onPress={() => router.push('/(client)/(profile)/calendar-colors')}
          variant="outline"
          fullWidth
          style={styles.editButton}
        />

        <Button
          title="Mis clases fijas"
          onPress={() => router.push('/(client)/(profile)/fixed-classes')}
          variant="outline"
          fullWidth
          style={styles.editButton}
        />

        {isProfessional && (
          <Card style={styles.switchCard} onPress={() => switchRole('PROFESSIONAL')}>
            <View style={styles.switchRow}>
              <Ionicons name="business-outline" size={20} color={colors.primary} />
              <View style={{ flex: 1 }}>
                <Text style={styles.switchText}>Ir a Mi negocio</Text>
                <Text style={styles.switchHint}>Modo profesional / agenda del equipo</Text>
              </View>
            </View>
          </Card>
        )}

        <Card style={styles.menuCard}>
          <MenuItem
            icon="people-outline"
            label="Mis familiares"
            onPress={() => router.push('/(client)/(profile)/family-members')}
          />
          <MenuItem
            icon="person-add-outline"
            label="Mis amigos"
            onPress={() => router.push('/(client)/(friends)')}
          />
          <MenuItem
            icon="card-outline"
            label="Mis créditos"
            onPress={() => router.push('/(client)/(profile)/credits')}
          />
          <MenuItem
            icon="hourglass-outline"
            label="Mis listas de espera"
            onPress={() => router.push('/(client)/(profile)/waitlists')}
          />
          <MenuItem icon="bookmark-outline" label="Favoritos" />
          <MenuItem
            icon="notifications-outline"
            label="Notificaciones"
            onPress={() => router.push('/(client)/(home)/notifications')}
          />
        </Card>

        <Card style={styles.menuCard}>
          <MenuItem
            icon="settings-outline"
            label="Configuración de cuenta"
            onPress={() => router.push('/(client)/(profile)/account-settings')}
          />
        </Card>

        <Button
          title="Cerrar sesión"
          onPress={logout}
          variant="outline"
          fullWidth
          style={styles.logoutButton}
        />
      </ScrollView>
    </SafeAreaView>
  );
}

function MenuItem({
  icon,
  label,
  onPress,
}: {
  icon: keyof typeof Ionicons.glyphMap;
  label: string;
  onPress?: () => void;
}) {
  return (
    <Pressable
      onPress={onPress}
      disabled={!onPress}
      style={({ pressed }) => [
        menuStyles.item,
        pressed && onPress && menuStyles.itemPressed,
        !onPress && menuStyles.itemDisabled,
      ]}
    >
      <Ionicons name={icon} size={20} color={colors.textSecondary} />
      <Text style={menuStyles.label}>{label}</Text>
      {onPress ? <Ionicons name="chevron-forward" size={16} color={colors.textTertiary} /> : null}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  safe: {
    flex: 1,
    backgroundColor: colors.background,
  },
  scroll: {
    padding: spacing.xl,
  },
  header: {
    alignItems: 'center',
    marginBottom: spacing.xl,
  },
  avatar: {
    width: 80,
    height: 80,
    borderRadius: 40,
    backgroundColor: colors.primary,
    alignItems: 'center',
    justifyContent: 'center',
    marginBottom: spacing.md,
  },
  name: {
    ...typography.h2,
    color: colors.text,
  },
  email: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
  },
  phone: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
  },
  editButton: {
    marginBottom: spacing.lg,
  },
  switchCard: {
    marginBottom: spacing.lg,
  },
  switchRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
  },
  switchText: {
    ...typography.subtitle,
    color: colors.primary,
  },
  switchHint: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: 2,
  },
  menuCard: {
    marginBottom: spacing.lg,
    padding: 0,
    overflow: 'hidden',
  },
  logoutButton: {
    marginTop: spacing.md,
  },
});

const menuStyles = StyleSheet.create({
  item: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingVertical: spacing.lg,
    paddingHorizontal: spacing.lg,
    borderBottomWidth: 1,
    borderBottomColor: colors.borderLight,
    gap: spacing.md,
  },
  itemPressed: {
    opacity: 0.7,
  },
  label: {
    ...typography.body,
    color: colors.text,
    flex: 1,
  },
  itemDisabled: {
    opacity: 0.55,
  },
});
