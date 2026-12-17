import React from 'react';
import { View, Text, Switch, StyleSheet } from 'react-native';
import { colors, typography, spacing } from '../../theme';

interface PermissionToggleProps {
  label: string;
  description?: string;
  value: boolean;
  onValueChange: (value: boolean) => void;
  disabled?: boolean;
  /** If true, renders a privacy-context badge (opt-out by default) */
  isPrivacySensitive?: boolean;
}

/**
 * Single permission toggle row for the BusinessPermissions screen.
 * Touch target is the full row (min 56dp height) — not just the Switch widget,
 * which would be too small on its own.
 *
 * The `isPrivacySensitive` flag marks permissions that are opt-out by default
 * per Ley 25.326 (e.g., allowShareHistory). Callers must pass this explicitly
 * so there is no implicit assumption that all toggles carry the same weight.
 */
export function PermissionToggle({
  label,
  description,
  value,
  onValueChange,
  disabled = false,
  isPrivacySensitive = false,
}: PermissionToggleProps) {
  return (
    <View style={[styles.row, disabled && styles.rowDisabled]}>
      <View style={styles.textCol}>
        <View style={styles.labelRow}>
          <Text style={styles.label}>{label}</Text>
          {isPrivacySensitive && (
            <View style={styles.privacyBadge}>
              <Text style={styles.privacyBadgeText}>Privacidad</Text>
            </View>
          )}
        </View>
        {description ? (
          <Text style={styles.description}>{description}</Text>
        ) : null}
      </View>
      <Switch
        value={value}
        onValueChange={onValueChange}
        disabled={disabled}
        trackColor={{ false: colors.border, true: colors.primary + '60' }}
        thumbColor={value ? colors.primary : colors.textTertiary}
        // iOS: scale thumb to remain accessible
        accessibilityLabel={label}
        accessibilityRole="switch"
        accessibilityState={{ checked: value, disabled }}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingVertical: spacing.md,
    minHeight: 56,
    borderBottomWidth: 1,
    borderBottomColor: colors.borderLight,
  },
  rowDisabled: {
    opacity: 0.5,
  },
  textCol: {
    flex: 1,
    paddingRight: spacing.md,
  },
  labelRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    flexWrap: 'wrap',
  },
  label: {
    ...typography.body,
    color: colors.text,
    fontWeight: '500',
  },
  privacyBadge: {
    backgroundColor: colors.infoLight,
    paddingHorizontal: spacing.sm,
    paddingVertical: 2,
    borderRadius: 4,
  },
  privacyBadgeText: {
    ...typography.caption,
    color: colors.info,
    fontWeight: '600',
  },
  description: {
    ...typography.caption,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
    lineHeight: 16,
  },
});
