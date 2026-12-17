import React, { useState, useCallback, useEffect, useMemo } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  Pressable,
  Image,
  Alert,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { publicAPI } from '../../../../src/services/api/publicAPI';
import { clientAPI } from '../../../../src/services/api/clientAPI';
import { Card, Button, LoadingSpinner } from '../../../../src/components/ui';
import { colors, typography, spacing } from '../../../../src/theme';
import { useAuth } from '../../../../src/state/AuthContext';
import { useAIScreenContext } from '../../../../src/hooks/useAIScreenContext';
import type {
  CompanyPublicDTO,
  BranchPublicDTO,
  BranchRatingSummaryDTO,
  CompanyFAQPublicDTO,
  PresetFAQPublicDTO,
} from '../../../../src/types/api';

type TabKey = 'info' | 'team' | 'services' | 'faq' | 'opinions';

const TABS: { key: TabKey; label: string }[] = [
  { key: 'info', label: 'Info' },
  { key: 'team', label: 'Equipo' },
  { key: 'services', label: 'Servicios' },
  { key: 'faq', label: 'FAQ' },
  { key: 'opinions', label: 'Opiniones' },
];

function mergePublicFaqs(
  customFaqs?: CompanyFAQPublicDTO[],
  presetFaqs?: PresetFAQPublicDTO[]
): Array<{
  key: string;
  question?: string;
  answer?: string;
}> {
  const custom = (customFaqs ?? []).map((f) => ({
    key: `c-${f.id}`,
    question: f.question,
    answer: f.answer,
  }));
  const presets = (presetFaqs ?? []).map((p) => ({
    key: `p-${p.presetKey ?? ''}`,
    question: p.question,
    answer: p.answer,
  }));
  return [...custom, ...presets];
}

export default function CompanyPublicProfileScreen() {
  const { companyId } = useLocalSearchParams<{ companyId: string }>();
  const router = useRouter();
  const { isAuthenticated } = useAuth();

  const [company, setCompany] = useState<CompanyPublicDTO | null>(null);
  useAIScreenContext({ screen: 'company', companyId, companyName: company?.name });
  const [branchRatings, setBranchRatings] = useState<Record<string, BranchRatingSummaryDTO>>({});
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [tab, setTab] = useState<TabKey>('info');
  const [favorite, setFavorite] = useState(false);
  const [favoriteBusy, setFavoriteBusy] = useState(false);

  const idNum = companyId ? Number(companyId) : NaN;

  const load = useCallback(async () => {
    if (!companyId || Number.isNaN(idNum)) return;
    setLoading(true);
    setError(null);
    try {
      const data = await publicAPI.getPublicCompanyById(idNum);
      setCompany(data);
      const branches = data.branches ?? [];
      if (branches.length > 0) {
        const ids = branches.map((b) => b.id);
        publicAPI.getBranchesRatingSummaryBatch(ids).then(setBranchRatings).catch(() => setBranchRatings({}));
      } else {
        setBranchRatings({});
      }
      if (isAuthenticated) {
        try {
          const fav = await clientAPI.checkFavorite('COMPANY', idNum);
          setFavorite(fav);
        } catch {
          setFavorite(false);
        }
      } else {
        setFavorite(false);
      }
    } catch {
      setError('No se pudo cargar la empresa');
      setCompany(null);
    } finally {
      setLoading(false);
    }
  }, [companyId, idNum, isAuthenticated]);

  useEffect(() => {
    load();
  }, [load]);

  const mergedFaqs = useMemo(
    () => mergePublicFaqs(company?.faqs, company?.presetFaqs),
    [company?.faqs, company?.presetFaqs]
  );

  const branches: BranchPublicDTO[] = company?.branches ?? [];

  const onReserve = useCallback(() => {
    if (!company || branches.length === 0) {
      Alert.alert('Sin sucursales', 'Esta empresa no tiene sucursales disponibles.');
      return;
    }
    if (branches.length === 1) {
      router.push({
        pathname: '/(client)/(search)/branch/[branchId]',
        params: { branchId: String(branches[0].id) },
      });
      return;
    }
    router.push({
      pathname: '/(client)/(search)/pick-branch/[companyId]' as never,
      params: { companyId: String(company.id) },
    });
  }, [company, branches, router]);

  const toggleFavorite = useCallback(async () => {
    if (!company || Number.isNaN(idNum)) return;
    if (!isAuthenticated) {
      Alert.alert('Iniciá sesión', 'Para guardar favoritos necesitás una cuenta.', [
        { text: 'OK' },
        { text: 'Ir a login', onPress: () => router.push('/(auth)/login') },
      ]);
      return;
    }
    setFavoriteBusy(true);
    try {
      if (favorite) {
        await clientAPI.removeFavorite('COMPANY', idNum);
        setFavorite(false);
      } else {
        await clientAPI.addFavorite('COMPANY', idNum);
        setFavorite(true);
      }
    } catch {
      Alert.alert('Error', 'No se pudo actualizar favoritos.');
    } finally {
      setFavoriteBusy(false);
    }
  }, [company, idNum, isAuthenticated, favorite, router]);

  if (loading) {
    return (
      <SafeAreaView style={styles.safe}>
        <View style={styles.centered}>
          <LoadingSpinner />
          <Text style={styles.loadingText}>Cargando empresa…</Text>
        </View>
      </SafeAreaView>
    );
  }

  if (error || !company) {
    return (
      <SafeAreaView style={styles.safe}>
        <View style={styles.centered}>
          <Text style={styles.errorText}>{error ?? 'Empresa no encontrada'}</Text>
          <Pressable onPress={() => router.back()} style={styles.backLinkWrapper}>
            <Text style={styles.backLink}>Volver</Text>
          </Pressable>
        </View>
      </SafeAreaView>
    );
  }

  const initials = company.name?.charAt(0)?.toUpperCase() ?? '?';
  const logoUri = company.profilePictureUrl || company.logoUrl;

  return (
    <SafeAreaView style={styles.safe} edges={['top']}>
      <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
        <View style={styles.headerRow}>
          <Pressable onPress={() => router.back()} style={styles.backRow} hitSlop={8}>
            <Ionicons name="arrow-back" size={24} color={colors.text} />
            <Text style={styles.backText}>Volver</Text>
          </Pressable>
          <Pressable
            onPress={toggleFavorite}
            disabled={favoriteBusy}
            style={styles.favBtn}
            hitSlop={8}
          >
            <Ionicons
              name={favorite ? 'heart' : 'heart-outline'}
              size={26}
              color={favorite ? colors.error : colors.text}
            />
          </Pressable>
        </View>

        <View style={styles.hero}>
          {logoUri ? (
            <Image source={{ uri: logoUri }} style={styles.logo} />
          ) : (
            <View style={styles.logoPlaceholder}>
              <Text style={styles.logoInitial}>{initials}</Text>
            </View>
          )}
          <Text style={styles.title}>{company.name}</Text>
          {company.category ? (
            <Text style={styles.category}>{company.category}</Text>
          ) : null}
          {company.isTemporarilyClosed ? (
            <View style={styles.closureBanner}>
              <Text style={styles.closureText}>
                {company.closureMessage ?? 'Cerrado temporalmente'}
                {company.reopensAt ? ` · Reabre ${company.reopensAt}` : ''}
              </Text>
            </View>
          ) : null}
          {company.followerCount != null && company.followerCount > 0 ? (
            <Text style={styles.followers}>
              {company.followerCount} seguidor{company.followerCount !== 1 ? 'es' : ''}
            </Text>
          ) : null}
        </View>

        <Button title="Reservar turno" onPress={onReserve} style={styles.reserveBtn} fullWidth />

        <ScrollView
          horizontal
          showsHorizontalScrollIndicator={false}
          style={styles.tabScroll}
          contentContainerStyle={styles.tabRow}
        >
          {TABS.map((t) => (
            <Pressable
              key={t.key}
              onPress={() => setTab(t.key)}
              style={[styles.tabChip, tab === t.key && styles.tabChipActive]}
            >
              <Text style={[styles.tabLabel, tab === t.key && styles.tabLabelActive]}>{t.label}</Text>
            </Pressable>
          ))}
        </ScrollView>

        {tab === 'info' && (
          <View style={styles.section}>
            {company.description ? (
              <Text style={styles.bodyText}>{company.description}</Text>
            ) : (
              <Text style={styles.muted}>Sin descripción.</Text>
            )}
            {company.phone ? (
              <Text style={styles.infoLine}>{company.phone}</Text>
            ) : null}
            {company.contactEmail ? (
              <Text style={styles.infoLine}>{company.contactEmail}</Text>
            ) : null}
            {company.websiteUrl ? (
              <Text style={styles.infoLine}>{company.websiteUrl}</Text>
            ) : null}
            <Text style={styles.sectionTitle}>Sucursales</Text>
            {branches.length === 0 ? (
              <Text style={styles.muted}>No hay sucursales.</Text>
            ) : (
              branches.map((b) => (
                <Card
                  key={b.id}
                  onPress={() =>
                    router.push({
                      pathname: '/(client)/(search)/branch/[branchId]',
                      params: { branchId: String(b.id) },
                    })
                  }
                  style={styles.branchCard}
                >
                  <Text style={styles.branchName}>{b.name}</Text>
                  {b.address ? (
                    <Text style={styles.branchAddr} numberOfLines={2}>
                      {b.address}
                    </Text>
                  ) : null}
                </Card>
              ))
            )}
          </View>
        )}

        {tab === 'team' && (
          <View style={styles.section}>
            {(company.team ?? []).length === 0 ? (
              <Text style={styles.muted}>No hay equipo publicado.</Text>
            ) : (
              (company.team ?? []).map((p) => (
                <Card key={p.id} style={styles.teamCard}>
                  <View style={styles.teamRow}>
                    {p.avatarUrl ? (
                      <Image source={{ uri: p.avatarUrl }} style={styles.avatar} />
                    ) : (
                      <View style={styles.avatarPh}>
                        <Text style={styles.avatarTxt}>
                          {(p.displayName ?? '?').charAt(0).toUpperCase()}
                        </Text>
                      </View>
                    )}
                    <View style={{ flex: 1 }}>
                      <Text style={styles.teamName}>{p.displayName ?? 'Profesional'}</Text>
                      {p.bioSnippet ? (
                        <Text style={styles.teamBio} numberOfLines={3}>
                          {p.bioSnippet}
                        </Text>
                      ) : null}
                      {p.serviceNames?.length ? (
                        <Text style={styles.teamSvcs} numberOfLines={2}>
                          {p.serviceNames.join(' · ')}
                        </Text>
                      ) : null}
                    </View>
                  </View>
                </Card>
              ))
            )}
          </View>
        )}

        {tab === 'services' && (
          <View style={styles.section}>
            {(company.services ?? []).length === 0 ? (
              <Text style={styles.muted}>No hay servicios listados.</Text>
            ) : (
              (company.services ?? []).map((s) => (
                <Card key={s.id} style={styles.svcCard}>
                  <Text style={styles.svcName}>{s.name}</Text>
                  {s.description ? (
                    <Text style={styles.svcDesc} numberOfLines={4}>
                      {s.description}
                    </Text>
                  ) : null}
                  <Text style={styles.svcMeta}>
                    {s.durationMinutes} min
                    {s.price != null ? ` · ${s.currency ?? ''} ${s.price}`.trim() : ''}
                  </Text>
                </Card>
              ))
            )}
          </View>
        )}

        {tab === 'faq' && (
          <View style={styles.section}>
            {mergedFaqs.length === 0 ? (
              <Text style={styles.muted}>No hay preguntas frecuentes.</Text>
            ) : (
              mergedFaqs.map((f) => (
                <Card key={f.key} style={styles.faqCard}>
                  <Text style={styles.faqQ}>{f.question}</Text>
                  <Text style={styles.faqA}>{f.answer}</Text>
                </Card>
              ))
            )}
          </View>
        )}

        {tab === 'opinions' && (
          <View style={styles.section}>
            {branches.length === 0 ? (
              <Text style={styles.muted}>Sin sucursales para mostrar opiniones.</Text>
            ) : (
              branches.map((b) => {
                const sum = branchRatings[String(b.id)] ?? branchRatings[b.id as unknown as string];
                const avg = sum?.branchAverage;
                const cnt = sum?.totalCount ?? 0;
                return (
                  <Card
                    key={b.id}
                    onPress={() =>
                      router.push({
                        pathname: '/(client)/(search)/branch/[branchId]',
                        params: { branchId: String(b.id) },
                      })
                    }
                    style={styles.opCard}
                  >
                    <Text style={styles.opBranch}>{b.name}</Text>
                    {cnt > 0 && avg != null ? (
                      <Text style={styles.opStars}>
                        ★ {avg.toFixed(1)} ({cnt} opiniones)
                      </Text>
                    ) : (
                      <Text style={styles.muted}>Sin opiniones aún</Text>
                    )}
                  </Card>
                );
              })
            )}
          </View>
        )}
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1, backgroundColor: colors.background },
  scroll: { paddingBottom: spacing.xxl },
  centered: {
    flex: 1,
    justifyContent: 'center',
    alignItems: 'center',
    padding: spacing.xl,
  },
  loadingText: { ...typography.body, color: colors.textSecondary, marginTop: spacing.md },
  errorText: { ...typography.body, color: colors.error, marginBottom: spacing.lg },
  backLink: { ...typography.body, color: colors.primary },
  backLinkWrapper: {
    paddingVertical: spacing.sm,
    paddingHorizontal: spacing.md,
    minHeight: 44,
    justifyContent: 'center',
    alignSelf: 'flex-start',
  },
  headerRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: spacing.lg,
    marginBottom: spacing.sm,
  },
  backRow: { flexDirection: 'row', alignItems: 'center', gap: spacing.sm, minHeight: 44, paddingVertical: spacing.sm },
  backText: { ...typography.body, color: colors.text },
  favBtn: { padding: spacing.sm, minWidth: 44, minHeight: 44, alignItems: 'center', justifyContent: 'center' },
  hero: { alignItems: 'center', paddingHorizontal: spacing.xl, marginBottom: spacing.md },
  logo: { width: 88, height: 88, borderRadius: 44, marginBottom: spacing.md },
  logoPlaceholder: {
    width: 88,
    height: 88,
    borderRadius: 44,
    backgroundColor: colors.text,
    alignItems: 'center',
    justifyContent: 'center',
    marginBottom: spacing.md,
  },
  logoInitial: { color: '#fff', fontSize: 32, fontWeight: '700' },
  title: { ...typography.h1, color: colors.text, textAlign: 'center' },
  category: { ...typography.bodySmall, color: colors.textSecondary, marginTop: spacing.xxs },
  closureBanner: {
    marginTop: spacing.md,
    padding: spacing.md,
    backgroundColor: colors.warningLight,
    borderRadius: 8,
    width: '100%',
  },
  closureText: { ...typography.bodySmall, color: colors.text },
  followers: { ...typography.caption, color: colors.textTertiary, marginTop: spacing.sm },
  reserveBtn: { marginHorizontal: spacing.xl, marginBottom: spacing.lg },
  tabScroll: { marginBottom: spacing.md, height: 44 },
  tabRow: { paddingHorizontal: spacing.lg, gap: spacing.sm, flexDirection: 'row' },
  tabChip: {
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    borderRadius: 20,
    backgroundColor: colors.backgroundSecondary,
    borderWidth: 1,
    borderColor: colors.border ?? '#e5e5e5',
    minHeight: 44,
    justifyContent: 'center',
  },
  tabChipActive: { backgroundColor: colors.primary, borderColor: colors.primary },
  tabLabel: { ...typography.bodySmall, color: colors.text },
  tabLabelActive: { color: '#fff', fontWeight: '600' },
  section: { paddingHorizontal: spacing.xl },
  sectionTitle: { ...typography.subtitle, marginTop: spacing.lg, marginBottom: spacing.sm },
  bodyText: { ...typography.body, color: colors.text, lineHeight: 22 },
  muted: { ...typography.body, color: colors.textTertiary },
  infoLine: { ...typography.body, marginTop: spacing.sm, color: colors.text },
  branchCard: { marginBottom: spacing.sm },
  branchName: { ...typography.subtitle, color: colors.text },
  branchAddr: { ...typography.bodySmall, color: colors.textSecondary, marginTop: spacing.xxs },
  teamCard: { marginBottom: spacing.sm },
  teamRow: { flexDirection: 'row', gap: spacing.md },
  avatar: { width: 48, height: 48, borderRadius: 24 },
  avatarPh: {
    width: 48,
    height: 48,
    borderRadius: 24,
    backgroundColor: colors.primary,
    alignItems: 'center',
    justifyContent: 'center',
  },
  avatarTxt: { color: '#fff', fontWeight: '700' },
  teamName: { ...typography.subtitle, color: colors.text },
  teamBio: { ...typography.bodySmall, color: colors.textSecondary, marginTop: spacing.xxs },
  teamSvcs: { ...typography.caption, color: colors.textTertiary, marginTop: spacing.xxs },
  svcCard: { marginBottom: spacing.sm },
  svcName: { ...typography.subtitle, color: colors.text },
  svcDesc: { ...typography.bodySmall, color: colors.textSecondary, marginTop: spacing.xs },
  svcMeta: { ...typography.caption, color: colors.textTertiary, marginTop: spacing.sm },
  faqCard: { marginBottom: spacing.sm },
  faqQ: { ...typography.subtitle, color: colors.text, marginBottom: spacing.xs },
  faqA: { ...typography.bodySmall, color: colors.textSecondary, lineHeight: 20 },
  opCard: { marginBottom: spacing.sm },
  opBranch: { ...typography.subtitle, color: colors.text },
  opStars: { ...typography.bodySmall, color: colors.textSecondary, marginTop: spacing.xxs },
});
