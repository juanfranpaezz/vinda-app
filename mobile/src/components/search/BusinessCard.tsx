import React from 'react';
import {
  View,
  Text,
  StyleSheet,
  Image,
  Pressable,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { colors, spacing, typography, borderRadius } from '../../theme';
import type { SearchResultDTO } from '../../types/api';

interface BusinessCardProps {
  item: SearchResultDTO;
  onPress: (item: SearchResultDTO) => void;
  variant?: 'horizontal' | 'vertical';
  testID?: string;
}

const typeLabel: Record<string, string> = {
  COMPANY: 'Empresa',
  BRANCH: 'Sucursal',
  PROFESSIONAL: 'Profesional',
};

const typeIcon: Record<string, 'business-outline' | 'location-outline' | 'person-outline'> = {
  COMPANY: 'business-outline',
  BRANCH: 'location-outline',
  PROFESSIONAL: 'person-outline',
};

/** Category icon mapping based on tags or type */
function getCategoryIcon(item: SearchResultDTO): { icon: keyof typeof Ionicons.glyphMap; color: string } {
  const firstTag = item.tags?.[0]?.toLowerCase() ?? '';
  if (firstTag.includes('gym') || firstTag.includes('fitness') || firstTag.includes('deporte')) {
    return { icon: 'fitness-outline', color: '#EF4444' };
  }
  if (firstTag.includes('pilates') || firstTag.includes('yoga')) {
    return { icon: 'body-outline', color: '#8B5CF6' };
  }
  if (firstTag.includes('peluq') || firstTag.includes('barber') || firstTag.includes('estetic')) {
    return { icon: 'cut-outline', color: '#EC4899' };
  }
  if (firstTag.includes('nutri') || firstTag.includes('salud')) {
    return { icon: 'nutrition-outline', color: '#10B981' };
  }
  if (firstTag.includes('medic') || firstTag.includes('psico') || firstTag.includes('dental')) {
    return { icon: 'medical-outline', color: '#3B82F6' };
  }
  if (firstTag.includes('educac') || firstTag.includes('clases')) {
    return { icon: 'school-outline', color: '#F59E0B' };
  }
  // fallback to type icon
  return { icon: typeIcon[item.type] ?? 'business-outline', color: colors.primary };
}

/**
 * Vertical card for the initial discovery grid — shows image banner + info.
 * Width is set by the parent (e.g. a horizontal FlatList).
 */
export function BusinessCard({ item, onPress, variant = 'vertical', testID }: BusinessCardProps) {
  const { icon: catIcon, color: catColor } = getCategoryIcon(item);

  if (variant === 'horizontal') {
    // Compact horizontal row for search result lists
    return (
      <Pressable
        onPress={() => onPress(item)}
        style={({ pressed }) => [styles.hCard, pressed && styles.pressed]}
        testID={testID ?? 'business-card-horizontal'}
        accessible
        accessibilityRole="button"
        accessibilityLabel={`${item.name}, ${typeLabel[item.type] ?? item.type}`}
      >
        {/* Icon or thumbnail */}
        <View style={[styles.hIcon, { backgroundColor: catColor + '18' }]}>
          {item.imageUrl ? (
            <Image source={{ uri: item.imageUrl }} style={styles.hImage} />
          ) : (
            <Ionicons name={catIcon} size={22} color={catColor} />
          )}
        </View>

        {/* Text block */}
        <View style={styles.hContent}>
          <Text style={styles.hName} numberOfLines={1}>{item.name}</Text>
          {item.subtitle ? (
            <Text style={styles.hSubtitle} numberOfLines={1}>{item.subtitle}</Text>
          ) : null}
          <View style={styles.hMeta}>
            <View style={[styles.typeChip, { backgroundColor: catColor + '14' }]}>
              <Text style={[styles.typeChipText, { color: catColor }]}>
                {typeLabel[item.type] ?? item.type}
              </Text>
            </View>
            {item.rating != null && (
              <View style={styles.ratingRow}>
                <Ionicons name="star" size={11} color="#F59E0B" />
                <Text style={styles.ratingText}>{item.rating.toFixed(1)}</Text>
                {item.reviewCount != null && (
                  <Text style={styles.reviewCount}>({item.reviewCount})</Text>
                )}
              </View>
            )}
          </View>
          {item.address ? (
            <View style={styles.addressRow}>
              <Ionicons name="location-outline" size={11} color={colors.textTertiary} />
              <Text style={styles.addressText} numberOfLines={1}>{item.address}</Text>
            </View>
          ) : null}
        </View>

        <Ionicons name="chevron-forward" size={18} color={colors.textTertiary} style={styles.chevron} />
      </Pressable>
    );
  }

  // Default: vertical card (discovery / empty state)
  return (
    <Pressable
      onPress={() => onPress(item)}
      style={({ pressed }) => [styles.vCard, pressed && styles.pressed]}
      testID={testID ?? 'business-card-vertical'}
      accessible
      accessibilityRole="button"
      accessibilityLabel={`${item.name}, ${typeLabel[item.type] ?? item.type}`}
    >
      {/* Banner image or gradient placeholder */}
      <View style={styles.vBanner}>
        {item.imageUrl ? (
          <Image source={{ uri: item.imageUrl }} style={styles.vImage} />
        ) : (
          <View style={[styles.vPlaceholder, { backgroundColor: catColor + '14' }]}>
            <Ionicons name={catIcon} size={36} color={catColor} />
          </View>
        )}

        {/* Rating badge overlay */}
        {item.rating != null && (
          <View style={styles.ratingBadge}>
            <Ionicons name="star" size={11} color="#F59E0B" />
            <Text style={styles.ratingBadgeText}>{item.rating.toFixed(1)}</Text>
          </View>
        )}

        {/* Availability badge */}
        {item.availability === 'AVAILABLE' && (
          <View style={styles.availBadge}>
            <Text style={styles.availText}>Disponible</Text>
          </View>
        )}
      </View>

      {/* Content */}
      <View style={styles.vContent}>
        <Text style={styles.vName} numberOfLines={1}>{item.name}</Text>

        {item.subtitle ? (
          <Text style={styles.vSubtitle} numberOfLines={1}>{item.subtitle}</Text>
        ) : null}

        {item.address ? (
          <View style={styles.addressRow}>
            <Ionicons name="location-outline" size={11} color={colors.textTertiary} />
            <Text style={styles.addressText} numberOfLines={1}>{item.address}</Text>
          </View>
        ) : null}

        {/* Tags row */}
        <View style={styles.tagsRow}>
          {item.tags && item.tags.length > 0 ? (
            item.tags.slice(0, 2).map((tag) => (
              <View key={tag} style={[styles.typeChip, { backgroundColor: catColor + '14' }]}>
                <Text style={[styles.typeChipText, { color: catColor }]}>{tag}</Text>
              </View>
            ))
          ) : (
            <View style={[styles.typeChip, { backgroundColor: catColor + '14' }]}>
              <Text style={[styles.typeChipText, { color: catColor }]}>
                {typeLabel[item.type] ?? item.type}
              </Text>
            </View>
          )}
          {item.professionalsCount != null && item.professionalsCount > 0 && (
            <View style={styles.profCountChip}>
              <Ionicons name="people-outline" size={10} color={colors.textSecondary} />
              <Text style={styles.profCountText}>{item.professionalsCount} prof.</Text>
            </View>
          )}
        </View>
      </View>
    </Pressable>
  );
}

const CARD_WIDTH = 200;
const BANNER_HEIGHT = 110;

const styles = StyleSheet.create({
  pressed: {
    opacity: 0.88,
    transform: [{ scale: 0.985 }],
  },

  // ── Vertical card ──────────────────────────────────────────────────
  vCard: {
    width: CARD_WIDTH,
    backgroundColor: colors.surface,
    borderRadius: borderRadius.xl,
    overflow: 'hidden',
    borderWidth: 1,
    borderColor: colors.borderLight,
    shadowColor: colors.shadow,
    shadowOffset: { width: 0, height: 2 },
    shadowOpacity: 1,
    shadowRadius: 6,
    elevation: 2,
  },
  vBanner: {
    height: BANNER_HEIGHT,
    backgroundColor: colors.backgroundSecondary,
    position: 'relative',
  },
  vImage: {
    width: '100%',
    height: '100%',
    resizeMode: 'cover',
  },
  vPlaceholder: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
  },
  ratingBadge: {
    position: 'absolute',
    top: spacing.sm,
    right: spacing.sm,
    flexDirection: 'row',
    alignItems: 'center',
    backgroundColor: 'rgba(0,0,0,0.65)',
    borderRadius: borderRadius.sm,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xxs,
    gap: spacing.xxs,
  },
  ratingBadgeText: {
    ...typography.caption,
    color: '#FFFFFF',
    fontWeight: '600',
  },
  availBadge: {
    position: 'absolute',
    top: spacing.sm,
    left: spacing.sm,
    backgroundColor: colors.success,
    borderRadius: borderRadius.sm,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xxs,
  },
  availText: {
    ...typography.caption,
    color: '#FFFFFF',
    fontWeight: '600',
  },
  vContent: {
    padding: spacing.md,
    gap: spacing.xs,
  },
  vName: {
    ...typography.label,
    color: colors.text,
    fontWeight: '700',
  },
  vSubtitle: {
    ...typography.caption,
    color: colors.textSecondary,
  },

  // ── Horizontal card ────────────────────────────────────────────────
  hCard: {
    flexDirection: 'row',
    alignItems: 'center',
    backgroundColor: colors.surface,
    borderRadius: borderRadius.lg,
    padding: spacing.md,
    borderWidth: 1,
    borderColor: colors.borderLight,
    marginBottom: spacing.md,
  },
  hIcon: {
    width: 48,
    height: 48,
    borderRadius: borderRadius.lg,
    alignItems: 'center',
    justifyContent: 'center',
    marginRight: spacing.md,
    overflow: 'hidden',
  },
  hImage: {
    width: '100%',
    height: '100%',
    resizeMode: 'cover',
  },
  hContent: {
    flex: 1,
    gap: spacing.xxs,
  },
  hName: {
    ...typography.label,
    color: colors.text,
    fontWeight: '700',
  },
  hSubtitle: {
    ...typography.caption,
    color: colors.textSecondary,
  },
  hMeta: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    marginTop: spacing.xxs,
  },
  chevron: {
    marginLeft: spacing.sm,
  },

  // ── Shared ─────────────────────────────────────────────────────────
  typeChip: {
    borderRadius: borderRadius.full,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xxs,
  },
  typeChipText: {
    ...typography.caption,
    fontWeight: '600',
  },
  ratingRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 3,
  },
  ratingText: {
    ...typography.caption,
    color: colors.textSecondary,
    fontWeight: '600',
  },
  reviewCount: {
    ...typography.caption,
    color: colors.textTertiary,
  },
  addressRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 3,
  },
  addressText: {
    ...typography.caption,
    color: colors.textTertiary,
    flex: 1,
  },
  tagsRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.xs,
    marginTop: spacing.xxs,
  },
  profCountChip: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 3,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xxs,
    backgroundColor: colors.backgroundSecondary,
    borderRadius: borderRadius.full,
  },
  profCountText: {
    ...typography.caption,
    color: colors.textSecondary,
  },
});
