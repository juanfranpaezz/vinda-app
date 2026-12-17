import React from 'react';
import { View, Text, StyleSheet, ViewStyle } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useRouter } from 'expo-router';
import { colors, typography, spacing, borderRadius } from '../../theme';
import { Button } from '../ui/Button';

interface EmptyStateCardProps {
  /** Icon to display (Ionicons glyph). Defaults to calendar. */
  icon?: keyof typeof Ionicons.glyphMap;
  /** Main message. If not provided, a default is used. */
  title?: string;
  /** Secondary descriptive text. */
  subtitle?: string;
  /** Label for the CTA button. */
  actionLabel?: string;
  /** Override the default navigation (goes to search tab). */
  onAction?: () => void;
  style?: ViewStyle;
  testID?: string;
}

const DEFAULT_ICON: keyof typeof Ionicons.glyphMap = 'calendar-outline';
const DEFAULT_TITLE = 'Todavía no tenés turnos';
const DEFAULT_SUBTITLE = '¡Buscá un servicio para empezar!';
const DEFAULT_ACTION_LABEL = 'Buscar servicios';

export function EmptyStateCard({
  icon = DEFAULT_ICON,
  title = DEFAULT_TITLE,
  subtitle = DEFAULT_SUBTITLE,
  actionLabel = DEFAULT_ACTION_LABEL,
  onAction,
  style,
  testID,
}: EmptyStateCardProps) {
  const router = useRouter();

  const handlePress = () => {
    if (onAction) {
      onAction();
    } else {
      // Navigate to the search tab
      router.push('/(client)/(search)');
    }
  };

  return (
    <View style={[styles.card, style]} testID={testID}>
      <View style={styles.iconWrapper}>
        <Ionicons name={icon} size={40} color={colors.primary} />
      </View>

      <Text style={styles.title}>{title}</Text>
      <Text style={styles.subtitle}>{subtitle}</Text>

      <Button
        title={actionLabel}
        onPress={handlePress}
        variant="primary"
        size="md"
        style={styles.button}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  card: {
    backgroundColor: colors.backgroundSecondary,
    borderRadius: borderRadius.xl,
    borderWidth: 1,
    borderColor: colors.borderLight,
    paddingVertical: spacing.xxl,
    paddingHorizontal: spacing.xl,
    alignItems: 'center',
    marginHorizontal: spacing.lg,
    marginVertical: spacing.lg,
  },
  iconWrapper: {
    width: 72,
    height: 72,
    borderRadius: 36,
    backgroundColor: colors.background,
    alignItems: 'center',
    justifyContent: 'center',
    marginBottom: spacing.lg,
    // Subtle shadow
    shadowColor: colors.shadow,
    shadowOffset: { width: 0, height: 2 },
    shadowOpacity: 1,
    shadowRadius: 4,
    elevation: 2,
  },
  title: {
    ...typography.subtitle,
    color: colors.text,
    textAlign: 'center',
    marginBottom: spacing.sm,
  },
  subtitle: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    textAlign: 'center',
    marginBottom: spacing.xl,
    lineHeight: 20,
  },
  button: {
    minWidth: 180,
  },
});
