import React, { useState, useCallback, useEffect, useRef } from 'react';
import {
  View,
  Text,
  StyleSheet,
  TextInput,
  FlatList,
  Pressable,
  Keyboard,
  ScrollView,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { searchAPI } from '../../../src/services/api/searchAPI';
import { LoadingSpinner } from '../../../src/components/ui';
import { BusinessCard } from '../../../src/components/search/BusinessCard';
import { CategoryFilter, SEARCH_CATEGORIES } from '../../../src/components/search/CategoryFilter';
import { colors, typography, spacing, borderRadius } from '../../../src/theme';
import { useAIScreenContext } from '../../../src/hooks/useAIScreenContext';
import type { SearchResultDTO } from '../../../src/types/api';

// ─────────────────────────────────────────────────────────────
// Helpers
// ─────────────────────────────────────────────────────────────

/** Map a category filter id to a search query term */
function categoryToQuery(id: string): string {
  const map: Record<string, string> = {
    fitness:   'fitness',
    pilates:   'pilates',
    belleza:   'peluqueria',
    nutricion: 'nutricion',
    salud:     'salud',
    clases:    'clases',
  };
  return map[id] ?? '';
}

// ─────────────────────────────────────────────────────────────
// Screen
// ─────────────────────────────────────────────────────────────

export default function ClientSearchScreen() {
  const router = useRouter();

  // ── Search query state ──────────────────────────────────────
  const [query, setQuery]               = useState('');
  useAIScreenContext({ screen: 'search', query });
  const [results, setResults]           = useState<SearchResultDTO[]>([]);
  const [searchLoading, setSearchLoading] = useState(false);
  const [searched, setSearched]         = useState(false);

  // ── Discovery (empty state) ─────────────────────────────────
  const [initialResults, setInitialResults]   = useState<SearchResultDTO[]>([]);
  const [initialLoading, setInitialLoading]   = useState(true);
  const [initialError, setInitialError]       = useState(false);
  const [activeCategory, setActiveCategory]   = useState<string>('all');

  // ── Refs ────────────────────────────────────────────────────
  const inputRef = useRef<TextInput>(null);

  // ─── Load discovery results ───────────────────────────────
  const loadDiscovery = useCallback(async (categoryId: string) => {
    setInitialLoading(true);
    setInitialError(false);
    try {
      const q = categoryId === 'all' ? undefined : categoryToQuery(categoryId);
      const res = await searchAPI.search({
        q,
        type: 'ALL',
        page: 0,
        pageSize: 12,
        sortBy: 'rating',
      });
      setInitialResults(res.results ?? []);
    } catch {
      setInitialError(true);
      setInitialResults([]);
    } finally {
      setInitialLoading(false);
    }
  }, []);

  useEffect(() => {
    loadDiscovery('all');
  }, [loadDiscovery]);

  // ─── Category filter press ────────────────────────────────
  const handleCategorySelect = useCallback((id: string) => {
    setActiveCategory(id);
    loadDiscovery(id);
  }, [loadDiscovery]);

  // ─── Execute search ───────────────────────────────────────
  const doSearch = useCallback(async () => {
    const q = query.trim();
    if (!q) {
      setResults([]);
      setSearched(false);
      return;
    }
    Keyboard.dismiss();
    setSearchLoading(true);
    setSearched(true);
    try {
      const res = await searchAPI.search({
        q,
        type: 'ALL',
        page: 0,
        pageSize: 20,
      });
      setResults(res.results ?? []);
    } catch {
      setResults([]);
    } finally {
      setSearchLoading(false);
    }
  }, [query]);

  // ─── Clear search ─────────────────────────────────────────
  const handleClear = useCallback(() => {
    setQuery('');
    setResults([]);
    setSearched(false);
    inputRef.current?.focus();
  }, []);

  // ─── Navigate to result ───────────────────────────────────
  const handleResultPress = useCallback(
    (item: SearchResultDTO) => {
      Keyboard.dismiss();
      if (item.type === 'BRANCH') {
        router.push({
          pathname: '/(client)/(search)/branch/[branchId]',
          params: { branchId: String(item.id) },
        });
      } else if (item.type === 'COMPANY') {
        router.push({
          pathname: '/(client)/(search)/company/[companyId]',
          params: { companyId: String(item.id) },
        });
      } else if (item.type === 'PROFESSIONAL' && item.companyId) {
        router.push({
          pathname: '/(client)/(search)/company/[companyId]',
          params: { companyId: String(item.companyId) },
        });
      }
    },
    [router]
  );

  // ─────────────────────────────────────────────────────────────────
  // Render helpers
  // ─────────────────────────────────────────────────────────────────

  /** Row item for active search results */
  const renderResultItem = useCallback(
    ({ item }: { item: SearchResultDTO }) => (
      <BusinessCard
        item={item}
        onPress={handleResultPress}
        variant="horizontal"
        testID="search-result-card"
      />
    ),
    [handleResultPress]
  );

  /** Horizontal discovery card (inside ScrollView) */
  const renderDiscoveryItem = useCallback(
    (item: SearchResultDTO, index: number) => (
      <BusinessCard
        key={`discovery-${item.type}-${item.id}-${index}`}
        item={item}
        onPress={handleResultPress}
        variant="vertical"
        testID="discovery-card"
      />
    ),
    [handleResultPress]
  );

  /** Active category label for section heading */
  const activeCategoryLabel =
    SEARCH_CATEGORIES.find((c) => c.id === activeCategory)?.label ?? 'Todos';

  // ─────────────────────────────────────────────────────────────────
  // Main render
  // ─────────────────────────────────────────────────────────────────

  return (
    <SafeAreaView style={styles.safe} testID="search-screen">
      {/* ── Header ─────────────────────────────────────────────── */}
      <View style={styles.header}>
        <Text style={styles.title}>Buscar</Text>

        {/* Search bar */}
        <View style={styles.searchRow}>
          <Ionicons
            name="search"
            size={20}
            color={colors.textTertiary}
            style={styles.searchIcon}
          />
          <TextInput
            ref={inputRef}
            style={styles.input}
            placeholder="Empresa, profesional, especialidad..."
            placeholderTextColor={colors.textTertiary}
            value={query}
            onChangeText={setQuery}
            onSubmitEditing={doSearch}
            returnKeyType="search"
            autoCapitalize="none"
            autoCorrect={false}
            testID="search-input"
          />
          {query.length > 0 ? (
            <Pressable
              onPress={handleClear}
              style={styles.clearButton}
              hitSlop={8}
              accessibilityLabel="Limpiar búsqueda"
            >
              <Ionicons name="close-circle" size={20} color={colors.textTertiary} />
            </Pressable>
          ) : (
            <Pressable
              onPress={doSearch}
              style={styles.clearButton}
              hitSlop={8}
              accessibilityLabel="Buscar"
            >
              {searchLoading ? (
                <LoadingSpinner size="small" />
              ) : null}
            </Pressable>
          )}
        </View>
      </View>

      {/* ── Content area ───────────────────────────────────────── */}
      {searched ? (
        // ── Active search results ────────────────────────────
        <FlatList
          data={results}
          renderItem={renderResultItem}
          keyExtractor={(item) => `${item.type}-${item.id}`}
          contentContainerStyle={styles.resultList}
          keyboardShouldPersistTaps="handled"
          showsVerticalScrollIndicator={false}
          ListHeaderComponent={
            results.length > 0 ? (
              <Text style={styles.resultCount}>{results.length} resultado{results.length !== 1 ? 's' : ''} para "{query}"</Text>
            ) : null
          }
          ListEmptyComponent={
            searchLoading ? (
              <View style={styles.centerState}>
                <LoadingSpinner size="large" />
              </View>
            ) : (
              <View style={styles.centerState}>
                <Ionicons name="search-outline" size={56} color={colors.textTertiary} />
                <Text style={styles.emptyTitle}>Sin resultados</Text>
                <Text style={styles.emptySubtitle}>
                  No encontramos negocios para "{query}".{'\n'}Probá con otro término.
                </Text>
                <Pressable onPress={handleClear} style={styles.retryButton}>
                  <Text style={styles.retryText}>Limpiar búsqueda</Text>
                </Pressable>
              </View>
            )
          }
        />
      ) : (
        // ── Discovery / empty state ──────────────────────────
        <ScrollView
          style={styles.discoveryScroll}
          showsVerticalScrollIndicator={false}
          keyboardShouldPersistTaps="handled"
        >
          {/* Category filter pills */}
          <CategoryFilter
            selected={activeCategory}
            onSelect={handleCategorySelect}
          />

          {/* Section heading */}
          <View style={styles.sectionHeader}>
            <Text style={styles.sectionTitle}>
              {activeCategory === 'all' ? 'Destacados' : activeCategoryLabel}
            </Text>
            {!initialLoading && initialResults.length > 0 && (
              <Text style={styles.sectionCount}>{initialResults.length} negocios</Text>
            )}
          </View>

          {/* Cards */}
          {initialLoading ? (
            <View style={styles.centerState}>
              <LoadingSpinner size="large" />
              <Text style={styles.loadingText}>Cargando negocios...</Text>
            </View>
          ) : initialError ? (
            // ── Error state (fixes QA-05 ISSUE-003) ────────────
            <View style={styles.centerState}>
              <Ionicons name="wifi-outline" size={52} color={colors.textTertiary} />
              <Text style={styles.emptyTitle}>No se pudo cargar</Text>
              <Text style={styles.emptySubtitle}>
                Verificá tu conexión e intentá de nuevo.
              </Text>
              <Pressable
                onPress={() => loadDiscovery(activeCategory)}
                style={styles.retryButton}
                accessibilityLabel="Reintentar carga"
              >
                <Ionicons name="refresh-outline" size={16} color={colors.primary} />
                <Text style={styles.retryText}>Reintentar</Text>
              </Pressable>
            </View>
          ) : initialResults.length === 0 ? (
            <View style={styles.centerState}>
              <Ionicons name="storefront-outline" size={56} color={colors.textTertiary} />
              <Text style={styles.emptyTitle}>No hay negocios</Text>
              <Text style={styles.emptySubtitle}>
                Todavía no hay negocios en esta categoría.
              </Text>
            </View>
          ) : (
            // ── Horizontal scroll of discovery cards ────────────
            <ScrollView
              horizontal
              showsHorizontalScrollIndicator={false}
              contentContainerStyle={styles.horizontalList}
              decelerationRate="fast"
              snapToInterval={212}  // card width 200 + gap 12
              snapToAlignment="start"
            >
              {initialResults.map((item, i) => renderDiscoveryItem(item, i))}
            </ScrollView>
          )}

          {/* ── Quick tip ─────────────────────────────────────── */}
          {!initialLoading && !initialError && (
            <View style={styles.tipBox}>
              <Ionicons name="information-circle-outline" size={16} color={colors.primary} />
              <Text style={styles.tipText}>
                Escribí en el buscador para encontrar empresas, sucursales o profesionales por nombre.
              </Text>
            </View>
          )}

          {/* Bottom padding for tab bar */}
          <View style={{ height: spacing.xxxl }} />
        </ScrollView>
      )}
    </SafeAreaView>
  );
}

// ─────────────────────────────────────────────────────────────
// Styles
// ─────────────────────────────────────────────────────────────

const styles = StyleSheet.create({
  safe: {
    flex: 1,
    backgroundColor: colors.background,
  },

  // ── Header ──────────────────────────────────────────────────
  header: {
    paddingHorizontal: spacing.xl,
    paddingTop: spacing.xl,
    paddingBottom: spacing.lg,
    borderBottomWidth: 1,
    borderBottomColor: colors.borderLight,
  },
  title: {
    ...typography.h2,
    color: colors.text,
    marginBottom: spacing.md,
  },
  searchRow: {
    flexDirection: 'row',
    alignItems: 'center',
    borderWidth: 1.5,
    borderColor: colors.border,
    borderRadius: borderRadius.xl,
    backgroundColor: colors.backgroundSecondary,
    paddingHorizontal: spacing.md,
    minHeight: 48,
  },
  searchIcon: {
    marginRight: spacing.sm,
  },
  input: {
    flex: 1,
    ...typography.body,
    color: colors.text,
    paddingVertical: spacing.sm,
  },
  clearButton: {
    padding: spacing.xs,
    minWidth: 32,
    minHeight: 32,
    alignItems: 'center',
    justifyContent: 'center',
  },

  // ── Discovery scroll ─────────────────────────────────────────
  discoveryScroll: {
    flex: 1,
  },

  // ── Section header ───────────────────────────────────────────
  sectionHeader: {
    flexDirection: 'row',
    alignItems: 'baseline',
    justifyContent: 'space-between',
    paddingHorizontal: spacing.xl,
    marginTop: spacing.md,
    marginBottom: spacing.sm,
  },
  sectionTitle: {
    ...typography.h3,
    color: colors.text,
  },
  sectionCount: {
    ...typography.caption,
    color: colors.textTertiary,
  },

  // ── Horizontal discovery list ────────────────────────────────
  horizontalList: {
    paddingLeft: spacing.xl,
    paddingRight: spacing.lg,
    paddingBottom: spacing.sm,
    gap: 12,
  },

  // ── Active search results ────────────────────────────────────
  resultList: {
    paddingHorizontal: spacing.xl,
    paddingTop: spacing.md,
    paddingBottom: spacing.xxxl,
  },
  resultCount: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginBottom: spacing.md,
  },

  // ── Center states (loading / error / empty) ──────────────────
  centerState: {
    alignItems: 'center',
    justifyContent: 'center',
    paddingVertical: spacing.xxxl,
    paddingHorizontal: spacing.xxxl,
    gap: spacing.sm,
  },
  loadingText: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: spacing.sm,
  },
  emptyTitle: {
    ...typography.subtitle,
    color: colors.text,
    marginTop: spacing.md,
  },
  emptySubtitle: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    textAlign: 'center',
    marginTop: spacing.xs,
  },
  retryButton: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    marginTop: spacing.lg,
    paddingHorizontal: spacing.xl,
    paddingVertical: spacing.md,
    borderRadius: borderRadius.full,
    borderWidth: 1.5,
    borderColor: colors.primary,
    minHeight: 44,
  },
  retryText: {
    ...typography.label,
    color: colors.primary,
    fontWeight: '600',
  },

  // ── Tip box ───────────────────────────────────────────────────
  tipBox: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    gap: spacing.sm,
    marginHorizontal: spacing.xl,
    marginTop: spacing.xl,
    padding: spacing.md,
    backgroundColor: colors.primary + '0D',
    borderRadius: borderRadius.lg,
    borderLeftWidth: 3,
    borderLeftColor: colors.primary,
  },
  tipText: {
    ...typography.caption,
    color: colors.textSecondary,
    flex: 1,
    lineHeight: 18,
  },
});
