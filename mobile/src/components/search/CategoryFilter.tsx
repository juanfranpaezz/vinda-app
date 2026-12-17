import React from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  Pressable,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { colors, spacing, typography, borderRadius } from '../../theme';

export interface CategoryOption {
  id: string;
  label: string;
  icon: keyof typeof Ionicons.glyphMap;
  color: string;
}

export const SEARCH_CATEGORIES: CategoryOption[] = [
  { id: 'all',       label: 'Todos',      icon: 'grid-outline',      color: colors.primary },
  { id: 'fitness',   label: 'Fitness',    icon: 'fitness-outline',   color: '#EF4444' },
  { id: 'pilates',   label: 'Pilates',    icon: 'body-outline',      color: '#8B5CF6' },
  { id: 'belleza',   label: 'Belleza',    icon: 'cut-outline',       color: '#EC4899' },
  { id: 'nutricion', label: 'Nutrición',  icon: 'nutrition-outline', color: '#10B981' },
  { id: 'salud',     label: 'Salud',      icon: 'medical-outline',   color: '#3B82F6' },
  { id: 'clases',    label: 'Clases',     icon: 'school-outline',    color: '#F59E0B' },
];

interface CategoryFilterProps {
  selected: string;
  onSelect: (id: string) => void;
}

export function CategoryFilter({ selected, onSelect }: CategoryFilterProps) {
  return (
    <ScrollView
      horizontal
      showsHorizontalScrollIndicator={false}
      contentContainerStyle={styles.container}
      keyboardShouldPersistTaps="handled"
    >
      {SEARCH_CATEGORIES.map((cat) => {
        const isActive = selected === cat.id;
        return (
          <Pressable
            key={cat.id}
            onPress={() => onSelect(cat.id)}
            style={({ pressed }) => [
              styles.chip,
              isActive && { backgroundColor: cat.color, borderColor: cat.color },
              !isActive && styles.chipInactive,
              pressed && styles.chipPressed,
            ]}
            accessible
            accessibilityRole="button"
            accessibilityState={{ selected: isActive }}
            accessibilityLabel={cat.label}
          >
            <Ionicons
              name={cat.icon}
              size={15}
              color={isActive ? '#FFFFFF' : cat.color}
            />
            <Text
              style={[
                styles.chipLabel,
                isActive ? styles.chipLabelActive : { color: cat.color },
              ]}
            >
              {cat.label}
            </Text>
          </Pressable>
        );
      })}
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  container: {
    paddingHorizontal: spacing.xl,
    paddingVertical: spacing.sm,
    gap: spacing.sm,
  },
  chip: {
    flexDirection: 'row',
    alignItems: 'center',
    borderRadius: borderRadius.full,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    borderWidth: 1.5,
    gap: spacing.xs,
    minHeight: 36,
  },
  chipInactive: {
    backgroundColor: colors.surface,
    borderColor: colors.border,
  },
  chipPressed: {
    opacity: 0.82,
    transform: [{ scale: 0.96 }],
  },
  chipLabel: {
    ...typography.caption,
    fontWeight: '600',
  },
  chipLabelActive: {
    color: '#FFFFFF',
  },
});
